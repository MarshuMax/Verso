//! Books read where they are through an app's document provider, which gives
//! descriptors instead of paths (Android's chosen folders).
//!
//! A linked book has a display path below [`ROOT`] (`/verso-linked/<root>/
//! Novels/Dune.epub`). It names the book for folders, formats, titles and
//! filename sync keys, and no file is ever there. The app's [`Opener`] turns
//! it into a descriptor. Everything that reads a book goes through [`open`],
//! [`descriptor`] and [`stamp`]; an ordinary path costs one prefix check.
//!
//! An open book is [`hold`]: its one descriptor serves every reader until it
//! closes, so laying it out again asks the provider nothing and losing access
//! doesn't break the page. Its readers read by position, since duplicated
//! descriptors share one offset. A provider that only streams is copied once
//! to a file with no name ([`Staging`]), which the system frees on close or
//! when the process dies.

use std::fs::File;
use std::io::{self, Read, Seek, SeekFrom, Write};
use std::os::fd::{AsRawFd, OwnedFd};
use std::os::unix::fs::FileExt;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex, RwLock, mpsc};
use std::time::Duration;

use super::Stamp;
use super::intake::{Space, StrideReservation};
use crate::lock::MutexExt;

/// Where linked books' display paths start.
pub const ROOT: &str = "/verso-linked";
/// How often a wait on a slow provider looks at its stop flag.
const PATIENCE: Duration = Duration::from_millis(50);

/// The app's provider. Calls may block; both come from worker threads.
pub trait Opener: Send + Sync {
    /// A new read-only descriptor with an offset of its own.
    fn open(&self, path: &Path) -> io::Result<File>;
    fn stamp(&self, path: &Path) -> io::Result<Stamp>;
}

/// Where and how much a streaming provider's book may be copied.
pub struct Staging<'a> {
    pub dir: &'a Path,
    pub space: &'a Space,
    pub limit: u64,
}

struct HeldFile {
    id: u64,
    path: PathBuf,
    file: Arc<File>,
}

struct Sources {
    openers: RwLock<Vec<(PathBuf, Arc<dyn Opener>)>>,
    held: Mutex<Vec<HeldFile>>,
    next: AtomicU64,
}

static SOURCES: Sources =
    Sources { openers: RwLock::new(Vec::new()), held: Mutex::new(Vec::new()), next: AtomicU64::new(0) };

/// Each store registers its own display prefix. A live reader keeps the
/// registration alive through its library, including during app teardown.
pub struct Registration(PathBuf);

pub fn register(prefix: PathBuf, opener: Arc<dyn Opener>) -> io::Result<Registration> {
    let mut openers = SOURCES.openers.write().unwrap_or_else(|e| e.into_inner());
    if !is_linked(&prefix) || openers.iter().any(|(p, _)| prefix.starts_with(p) || p.starts_with(&prefix)) {
        return Err(io::ErrorKind::AlreadyExists.into());
    }
    openers.push((prefix.clone(), opener));
    Ok(Registration(prefix))
}

impl Drop for Registration {
    fn drop(&mut self) {
        SOURCES.openers.write().unwrap_or_else(|e| e.into_inner()).retain(|(p, _)| p != &self.0);
    }
}

pub fn is_linked(path: &Path) -> bool {
    path.starts_with(ROOT)
}

/// A book open for reading: a file with its own offset, or a held one read by
/// position.
pub enum Reader {
    File(File),
    Held { file: Arc<File>, at: u64 },
}

impl Reader {
    pub fn size(&self) -> io::Result<u64> {
        match self {
            Self::File(file) => Ok(file.metadata()?.len()),
            Self::Held { file, .. } => Ok(file.metadata()?.len()),
        }
    }
}

impl Read for Reader {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        match self {
            Self::File(file) => file.read(buf),
            Self::Held { file, at } => {
                let n = file.read_at(buf, *at)?;
                *at += n as u64;
                Ok(n)
            }
        }
    }
}

impl Seek for Reader {
    fn seek(&mut self, to: SeekFrom) -> io::Result<u64> {
        match self {
            Self::File(file) => file.seek(to),
            Self::Held { file, at } => {
                let next = match to {
                    SeekFrom::Start(n) => Some(n),
                    SeekFrom::Current(n) => at.checked_add_signed(n),
                    SeekFrom::End(n) => file.metadata()?.len().checked_add_signed(n),
                };
                *at = next.ok_or_else(|| io::Error::from(io::ErrorKind::InvalidInput))?;
                Ok(*at)
            }
        }
    }
}

/// Keeps a linked book's descriptor open; the readers it gave out may outlive it.
pub struct Held {
    sources: &'static Sources,
    id: u64,
}

impl Drop for Held {
    fn drop(&mut self) {
        self.sources.held.lock_unpoisoned().retain(|held| held.id != self.id);
    }
}

/// Opens the book at `path`.
pub fn open(path: &Path) -> io::Result<Reader> {
    if is_linked(path) { SOURCES.open(path) } else { File::open(path).map(Reader::File) }
}

/// A descriptor an engine may own, read by position only. None for an
/// ordinary path, which engines open themselves.
pub fn descriptor(path: &Path) -> io::Result<Option<OwnedFd>> {
    if is_linked(path) { SOURCES.descriptor(path).map(Some) } else { Ok(None) }
}

/// The book's size and modified time.
pub fn stamp(path: &Path) -> io::Result<Stamp> {
    if is_linked(path) {
        return SOURCES.opener(path)?.stamp(path);
    }
    let meta = std::fs::metadata(path)?;
    if !meta.is_file() {
        return Err(io::Error::other("not a regular file"));
    }
    super::worker::stamp(&meta).map_err(io::Error::other)
}

/// Opens the linked book at `path` for as long as the result lives. Ends
/// early with `Interrupted` once `stop` is set, however slow the provider is.
pub fn hold(path: &Path, staging: &Staging, stop: &AtomicBool) -> io::Result<Held> {
    SOURCES.hold(path, staging, stop)
}

impl Sources {
    fn opener(&self, path: &Path) -> io::Result<Arc<dyn Opener>> {
        self.openers
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .iter()
            .find(|(prefix, _)| path.starts_with(prefix))
            .map(|(_, o)| o.clone())
            .ok_or_else(|| io::Error::new(io::ErrorKind::NotFound, "no document provider"))
    }

    fn held(&self, path: &Path) -> Option<Arc<File>> {
        self.held.lock_unpoisoned().iter().find(|held| held.path == path).map(|held| held.file.clone())
    }

    fn open(&self, path: &Path) -> io::Result<Reader> {
        if let Some(file) = self.held(path) {
            return Ok(Reader::Held { file, at: 0 });
        }
        seekable(self.opener(path)?.open(path)?).map(Reader::File)
    }

    fn descriptor(&self, path: &Path) -> io::Result<OwnedFd> {
        match self.held(path) {
            Some(file) => Ok(file.try_clone()?.into()),
            None => Ok(seekable(self.opener(path)?.open(path)?)?.into()),
        }
    }

    fn hold(&'static self, path: &Path, staging: &Staging, stop: &AtomicBool) -> io::Result<Held> {
        let file = open_within(self.opener(path)?, path, stop)?;
        let file = if is_seekable(&file) { file } else { stage(file, staging, stop)? };
        let id = self.next.fetch_add(1, Ordering::Relaxed);
        self.held.lock_unpoisoned().push(HeldFile { id, path: path.to_owned(), file: Arc::new(file) });
        Ok(Held { sources: self, id })
    }
}

/// Opens on a thread of its own: a provider that hangs can't be interrupted,
/// only left behind. A descriptor that comes too late is closed with its reply.
fn open_within(opener: Arc<dyn Opener>, path: &Path, stop: &AtomicBool) -> io::Result<File> {
    let (tx, rx) = mpsc::channel();
    let path = path.to_owned();
    std::thread::Builder::new().name("verso-source".into()).spawn(move || {
        let _ = tx.send(opener.open(&path));
    })?;
    loop {
        if stop.load(Ordering::Relaxed) {
            return Err(io::ErrorKind::Interrupted.into());
        }
        match rx.recv_timeout(PATIENCE) {
            Ok(opened) => return opened,
            Err(mpsc::RecvTimeoutError::Timeout) => {}
            Err(mpsc::RecvTimeoutError::Disconnected) => return Err(io::Error::other("the provider failed")),
        }
    }
}

fn is_seekable(file: &File) -> bool {
    file.metadata().is_ok_and(|meta| meta.is_file()) && (&*file).stream_position().is_ok()
}

fn seekable(file: File) -> io::Result<File> {
    if is_seekable(&file) { Ok(file) } else { Err(io::ErrorKind::NotSeekable.into()) }
}

fn stage(mut from: File, staging: &Staging, stop: &AtomicBool) -> io::Result<File> {
    let full = |_| io::Error::from(io::ErrorKind::StorageFull);
    let mut room = StrideReservation::new(staging.space, staging.dir, 0).map_err(full)?;
    std::fs::create_dir_all(staging.dir)?;
    let name = staging.dir.join(format!("{}-{}", std::process::id(), SOURCES.next.fetch_add(1, Ordering::Relaxed)));
    let mut to = File::options().read(true).write(true).create_new(true).open(&name)?;
    std::fs::remove_file(&name)?;
    let mut buf = vec![0; 64 * 1024];
    let mut total = 0u64;
    loop {
        // Waits here rather than in read, so `stop` ends a stalled stream.
        while !readable(&from)? {
            if stop.load(Ordering::Relaxed) {
                return Err(io::ErrorKind::Interrupted.into());
            }
        }
        if stop.load(Ordering::Relaxed) {
            return Err(io::ErrorKind::Interrupted.into());
        }
        let n = from.read(&mut buf)?;
        if n == 0 {
            return Ok(to);
        }
        total += n as u64;
        if total > staging.limit {
            return Err(io::ErrorKind::FileTooLarge.into());
        }
        room.cover(n as u64).map_err(full)?;
        to.write_all(&buf[..n])?;
        room.wrote(n as u64);
    }
}

fn readable(file: &File) -> io::Result<bool> {
    let mut poll = libc::pollfd { fd: file.as_raw_fd(), events: libc::POLLIN, revents: 0 };
    // SAFETY: one valid pollfd for a descriptor that stays open.
    match unsafe { libc::poll(&mut poll, 1, PATIENCE.as_millis() as libc::c_int) } {
        n if n >= 0 => Ok(n > 0),
        _ => match io::Error::last_os_error() {
            e if e.kind() == io::ErrorKind::Interrupted => Ok(false),
            e => Err(e),
        },
    }
}

#[cfg(test)]
mod tests;
