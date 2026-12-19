//! Persisted phone document locations. Only the import worker writes linked.json.
//! A display path names a version of a document. Publish its route before
//! publishing that path to the library, never reusing a path for new bytes.
//! If the process dies between the writes, the next listing can retry missing
//! additions and retire orphan paths without ever opening a replacement as the
//! old book. Only library.json assigns reading and annotation identities.

use std::collections::{BTreeMap, HashMap, HashSet};
use std::fs::File;
use std::io;
use std::os::fd::FromRawFd;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, OnceLock};

use serde::{Deserialize, Serialize};
use verso_core::library::format::BookFormat;
use verso_core::library::intake::Hasher;
use verso_core::library::source::{self, Opener};
use verso_core::library::worker::Worker;
use verso_core::library::{Book, PathChange, Stamp};
use verso_core::lock::MutexExt;
use verso_core::store::{atomic, read_checked};

use crate::{ImportError, import};

/// The only provider calls. The tree URI and document ID are opaque to Rust.
/// Both may block and come from threads that may be left behind.
#[uniffi::export(rust, foreign)]
pub trait BookSource: Send + Sync {
    /// A detached read-only descriptor that Rust owns and closes, or a negative errno.
    fn open_book(&self, tree_uri: String, document_id: String) -> i32;
    /// The document's modification time now, read as for a listing. None when
    /// the provider doesn't know it or doesn't say.
    fn modified_ms(&self, tree_uri: String, document_id: String) -> Option<u64>;
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LinkedDocument {
    pub id: String,
    pub folders: Vec<String>,
    pub name: String,
    pub size: Option<u64>,
    pub modified_ms: Option<u64>,
    /// The provider's MIME type. It only names the format of a file whose
    /// name doesn't, and is dropped for every other: providers get it wrong.
    #[serde(default, skip_serializing_if = "Option::is_none")]
    #[uniffi(default = None)]
    pub mime_type: Option<String>,
}

impl LinkedDocument {
    /// The file name in the display path: the document's own, with the
    /// extension of its type when it has none, as an import names it.
    fn file_name(&self) -> String {
        match self.mime_type.as_deref().and_then(import::mime_extension) {
            Some(extension) => format!("{}.{extension}", self.name),
            None => self.name.clone(),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LinkedFolder {
    pub uri: String,
    pub authority: String,
    pub label: String,
}

/// Only a complete successful listing can retire a route. Submit overlapping
/// folders together so a move is independent of enumeration order.
#[derive(Clone, Debug, uniffi::Record)]
pub struct LinkedListing {
    pub folder: LinkedFolder,
    pub complete: bool,
    pub documents: Vec<LinkedDocument>,
}

#[derive(Clone, Serialize, Deserialize)]
struct Route {
    authority: String,
    document: LinkedDocument,
    grants: Vec<String>,
    size: u64,
    // During recovery a duplicate fingerprint alone cannot identify a rename.
    previous: Option<PathBuf>,
}

#[derive(Clone, Serialize, Deserialize)]
struct Directory {
    version: u32,
    next: u64,
    folders: Vec<LinkedFolder>,
    routes: BTreeMap<PathBuf, Route>,
}

pub(crate) struct Links {
    file: PathBuf,
    prefix: PathBuf,
    directory: OnceLock<Result<Mutex<Arc<Directory>>, String>>,
    pending: Mutex<Option<(PathBuf, Route)>>,
    /// Paths whose document was found changed: the next listing reads them
    /// again, even one with the old size and date.
    stale: Mutex<HashSet<PathBuf>>,
    registration: Mutex<Option<source::Registration>>,
}

struct PhoneOpener(std::sync::Weak<Links>, Arc<dyn BookSource>);
impl PhoneOpener {
    fn links(&self) -> io::Result<Arc<Links>> {
        self.0.upgrade().ok_or(io::ErrorKind::NotConnected.into())
    }

    fn route(&self, path: &Path) -> io::Result<Route> {
        let links = self.links()?;
        if let Some(route) = links.pending(path) {
            return Ok(route);
        }
        links
            .directory()
            .map_err(io::Error::other)?
            .lock_unpoisoned()
            .routes
            .get(path)
            .cloned()
            // The library names it, so a newer listing replaced the route.
            .ok_or_else(|| source::stale("the document was listed again"))
    }
}

impl Opener for PhoneOpener {
    fn open(&self, path: &Path) -> io::Result<File> {
        let route = self.route(path)?;
        let mut error: Option<io::Error> = None;
        for uri in route.grants {
            match self.1.open_book(uri, route.document.id.clone()) {
                // SAFETY: Kotlin detached the descriptor for us.
                fd if fd >= 0 => return Ok(unsafe { File::from_raw_fd(fd) }),
                errno => {
                    let failed = io::Error::from_raw_os_error(errno.saturating_neg());
                    // A grant that still works and finds nothing says the most.
                    if error.is_none() || failed.kind() == io::ErrorKind::NotFound {
                        error = Some(failed);
                    }
                }
            }
        }
        Err(error.unwrap_or_else(|| io::ErrorKind::PermissionDenied.into()))
    }

    fn check(&self, path: &Path, size: u64) -> io::Result<()> {
        let links = self.links()?;
        // Being added: what is read now becomes what is expected.
        if links.pending(path).is_some() {
            return Ok(());
        }
        let route = self.route(path)?;
        let moved_on = || {
            let listed = route.document.modified_ms?;
            let now = route.grants.iter().find_map(|uri| self.1.modified_ms(uri.clone(), route.document.id.clone()))?;
            Some(now != listed)
        };
        if size != route.size || moved_on() == Some(true) {
            links.stale.lock_unpoisoned().insert(path.to_owned());
            return Err(source::stale("the document changed since it was listed"));
        }
        Ok(())
    }

    fn stamp(&self, path: &Path) -> io::Result<Stamp> {
        let route = self.route(path)?;
        let modified_ms = route.document.modified_ms.unwrap_or_default();
        Ok(Stamp {
            size: route.size,
            modified_secs: modified_ms / 1000,
            modified_nanos: (modified_ms % 1000) as u32 * 1_000_000,
        })
    }
}

fn invalid(detail: impl ToString) -> ImportError {
    ImportError::Io { detail: detail.to_string() }
}

impl Links {
    pub(crate) fn load(data: &Path) -> Arc<Self> {
        let file = data.join("linked.json");
        let mut hash = Hasher::new();
        hash.update(data.as_os_str().as_encoded_bytes());
        let prefix = Path::new(source::ROOT).join(&hash.finish()[..16]);
        Arc::new(Self {
            file,
            prefix,
            pending: Mutex::default(),
            stale: Mutex::default(),
            directory: OnceLock::new(),
            registration: Mutex::new(None),
        })
    }

    fn pending(&self, path: &Path) -> Option<Route> {
        self.pending.lock_unpoisoned().as_ref().filter(|(p, _)| p == path).map(|(_, route)| route.clone())
    }

    /// Called only on workers. A reader racing initial restoration can also
    /// load the directory, without a round trip to the bridge dispatcher.
    fn directory(&self) -> Result<&Mutex<Arc<Directory>>, String> {
        self.directory
            .get_or_init(|| {
                // Corrupt or newer mappings must neither be overwritten nor block
                // opening the user's ordinary managed library.
                let directory = read_checked::<Directory>(&self.file)
                    .map_err(|e| e.to_string())?
                    .unwrap_or_else(|| Directory { version: 1, next: 0, folders: Vec::new(), routes: BTreeMap::new() });
                if directory.version != 1 || !directory.routes.keys().all(|p| p.starts_with(&self.prefix)) {
                    return Err("invalid or incompatible linked.json".into());
                }
                Ok(Mutex::new(Arc::new(directory)))
            })
            .as_ref()
            .map_err(Clone::clone)
    }

    pub(crate) fn restore(&self) {
        if let Err(error) = self.directory() {
            log::warn!("restoring linked folders: {error}");
        }
    }

    pub(crate) fn install(self: &Arc<Self>, source: Option<Arc<dyn BookSource>>) -> io::Result<()> {
        let mut slot = self.registration.lock_unpoisoned();
        *slot = None;
        if let Some(source) = source {
            *slot = Some(source::register(self.prefix.clone(), Arc::new(PhoneOpener(Arc::downgrade(self), source)))?);
        }
        Ok(())
    }

    pub(crate) fn folders(&self) -> Result<Vec<LinkedFolder>, crate::MobileError> {
        let directory = self
            .directory
            .get()
            .ok_or(crate::MobileError::NotReady)?
            .as_ref()
            .map_err(|message| crate::MobileError::Io { message: message.clone() })?;
        Ok(directory.lock_unpoisoned().folders.clone())
    }

    pub(crate) fn reconcile(&self, worker: &Worker, listings: Vec<LinkedListing>) -> Result<Vec<Book>, ImportError> {
        let live = self.directory().map_err(invalid)?;
        let snapshot = live.lock_unpoisoned().clone();
        let mut directory = (*snapshot).clone();
        let index = worker.current_for_edit().map_err(invalid)?;
        let previous: HashMap<_, _> =
            index.books.iter().filter(|b| b.path.starts_with(&self.prefix)).map(|b| (b.path.clone(), b)).collect();
        let mut complete = HashSet::new();
        let mut found = BTreeMap::new();
        for listing in listings {
            let folder = listing.folder;
            if folder.authority.is_empty() || !folder.uri.starts_with(&format!("content://{}/tree/", folder.authority))
            {
                return Err(ImportError::InvalidName);
            }
            if listing.complete {
                complete.insert(folder.uri.clone());
            }
            if let Some(saved) = directory.folders.iter_mut().find(|f| f.uri == folder.uri) {
                *saved = folder.clone();
            } else {
                directory.folders.push(folder.clone());
            }
            for mut document in listing.documents {
                if BookFormat::is_book(Path::new(&document.name)) {
                    document.mime_type = None;
                }
                let valid = |name: &str| !matches!(name, "" | "." | "..") && !name.contains(['/', '\\', '\0']);
                if document.id.is_empty() || !valid(&document.name) || !document.folders.iter().all(|f| valid(f)) {
                    return Err(ImportError::InvalidName);
                }
                let key = (folder.authority.clone(), document.id.clone());
                let route = found.entry(key).or_insert_with(|| Route {
                    authority: folder.authority.clone(),
                    size: document.size.unwrap_or_default(),
                    document,
                    grants: vec![],
                    previous: None,
                });
                if !route.grants.contains(&folder.uri) {
                    route.grants.push(folder.uri.clone());
                }
            }
        }
        let mut old = HashMap::new();
        directory.routes.retain(|path, route| {
            let key = (route.authority.clone(), route.document.id.clone());
            if found.contains_key(&key) {
                old.insert(key, (path.clone(), route.clone()));
                return false;
            }
            route.grants.retain(|uri| !complete.contains(uri));
            !route.grants.is_empty()
        });
        let mut incoming = Vec::new();
        let mut paths = Vec::new();
        for (key, mut route) in found {
            let prior = old.remove(&key);
            if let Some((path, last)) = &prior {
                for uri in &last.grants {
                    if !complete.contains(uri) && !route.grants.contains(uri) {
                        route.grants.push(uri.clone());
                    }
                }
                route.previous = if previous.contains_key(path) { Some(path.clone()) } else { last.previous.clone() };
                let doc = &route.document;
                if doc.size.is_some()
                    && doc.modified_ms.is_some()
                    && *doc == last.document
                    && !self.stale.lock_unpoisoned().contains(path)
                    && previous.get(path).is_some_and(|b| b.available)
                {
                    route.previous = None;
                    paths.push(path.clone());
                    directory.routes.insert(path.clone(), route);
                    continue;
                }
            }
            // A unique parent disambiguates duplicate names without changing
            // the basename used by the engine, title fallback and sync key.
            let path = loop {
                directory.next = directory.next.checked_add(1).ok_or_else(|| invalid("linked path limit"))?;
                let mut path = self.prefix.join(directory.next.to_string());
                path.extend(&route.document.folders);
                path.push(route.document.file_name());
                if !previous.contains_key(&path) && !directory.routes.contains_key(&path) {
                    break path;
                }
            };
            *self.pending.lock_unpoisoned() = Some((path.clone(), route.clone()));
            let result = import::linked_book(&path);
            *self.pending.lock_unpoisoned() = None;
            let book = result?;
            route.size = book.stamp.size;
            paths.push(path.clone());
            incoming.push((route.previous.clone(), book));
            directory.routes.insert(path, route);
        }
        let missing = previous
            .iter()
            .filter(|(path, b)| b.available && !directory.routes.contains_key(*path))
            .map(|(path, _)| path.clone())
            .collect::<Vec<_>>();
        atomic(&self.file, &directory).map_err(invalid)?;
        self.stale.lock_unpoisoned().retain(|path| directory.routes.contains_key(path));
        *live.lock_unpoisoned() = Arc::new(directory);
        let saved = Arc::new(std::sync::atomic::AtomicBool::new(false));
        worker.apply_sync(vec![PathChange::Linked { incoming, missing, saved: saved.clone() }]);
        if !saved.load(std::sync::atomic::Ordering::Acquire) {
            return Err(invalid("library index was not saved"));
        }
        let current = worker.current();
        let books: HashMap<_, _> = current.books.iter().filter(|b| b.available).map(|b| (&b.path, b)).collect();
        paths.into_iter().map(|p| books.get(&p).copied().cloned().ok_or(ImportError::WorkerGone)).collect()
    }
}

#[cfg(test)]
mod tests;
