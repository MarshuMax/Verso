//! The Android side of linked books: Kotlin's document provider calls behind
//! the core's `library::source::Opener`.

use std::fs::File;
use std::io;
use std::os::fd::FromRawFd;
use std::path::Path;
use std::sync::Arc;

use verso_core::library::Stamp;
use verso_core::library::source::Opener;

/// A linked book's size and modified time as its provider lists them.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct SourceStamp {
    pub size: u64,
    pub modified_ms: u64,
}

/// Kotlin's access to the chosen folders, by display path. Called from worker
/// threads, and may block.
#[uniffi::export(rust, foreign)]
pub trait BookSource: Send + Sync {
    /// A detached read-only descriptor that Rust owns and closes, or a
    /// negative errno (`-13` when access was withdrawn).
    fn open_book(&self, path: String) -> i32;
    fn stamp_book(&self, path: String) -> Option<SourceStamp>;
}

pub(crate) struct PhoneOpener(pub(crate) Arc<dyn BookSource>);

impl Opener for PhoneOpener {
    fn open(&self, path: &Path) -> io::Result<File> {
        match self.0.open_book(path.to_string_lossy().into_owned()) {
            // SAFETY: Kotlin detached the descriptor for us.
            fd if fd >= 0 => Ok(unsafe { File::from_raw_fd(fd) }),
            errno => Err(io::Error::from_raw_os_error(errno.saturating_neg())),
        }
    }

    fn stamp(&self, path: &Path) -> io::Result<Stamp> {
        let stamp = self.0.stamp_book(path.to_string_lossy().into_owned()).ok_or(io::ErrorKind::NotFound)?;
        Ok(Stamp {
            size: stamp.size,
            modified_secs: stamp.modified_ms / 1000,
            modified_nanos: (stamp.modified_ms % 1000) as u32 * 1_000_000,
        })
    }
}
