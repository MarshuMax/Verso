//! Original folder and file operations below chosen Android folders.
//!
//! The provider is the authority: every operation lists the actual folders
//! before changing anything, refuses roots, collisions (case- and
//! Unicode-insensitive), nesting and unsupported provider capabilities, and
//! never overwrites. After provider calls it lists the affected folders again
//! and reconciles the identities it really finds with linked.json and the
//! library index, so a partial failure or a provider that changes document IDs
//! keeps each book's reading data. The last rename or move is kept in memory
//! for one safe Undo; a restart starts with none.

use std::collections::{HashMap, HashSet};
use std::fs::File;
use std::io::Read;
use std::os::fd::FromRawFd;
use std::path::{Component, Path, PathBuf};
use std::sync::Arc;

use verso_core::library::files::{folder_name, name_key};
use verso_core::library::intake::Hasher;
use verso_core::library::source as core_source;
use verso_core::library::{Book, LibraryIndex};
use verso_core::lock::MutexExt;

use super::Discovery;
use super::discovery::{Unfinished, tree_key};
use super::{
    BookSource, Directory, DocumentCapabilities, LinkedDocument, LinkedFileChange, LinkedFileEdit, LinkedFileError,
    LinkedFileFailure, LinkedFileTarget, LinkedFolder, Links, ProviderDocument, ProviderProblem, Route,
};

mod deletion;
pub(super) use deletion::DeletePlan;

type OpResult<T> = Result<T, LinkedFileError>;

/// Bounds for paths and provider replies read during an operation.
const MAX_DEPTH: usize = 64;
const MAX_LIST_ENTRIES: usize = 10_000;
const MAX_TREE_ENTRIES: usize = 10_000;

pub(crate) enum FileAction {
    CreateFolder { parent: String, name: String },
    RenameFolder { folder: String, name: String },
    MoveItems { items: Vec<LinkedFileTarget>, destination: String },
    PreviewDelete { items: Vec<LinkedFileTarget> },
    ConfirmDelete { confirmation: u64 },
    Undo { action_request_id: u64 },
}

pub(crate) struct FileOutcome {
    pub change: Option<LinkedFileChange>,
    pub error: Option<LinkedFileError>,
}

impl FileOutcome {
    fn error(error: LinkedFileError) -> Self {
        Self { change: None, error: Some(error) }
    }
    fn changed(change: LinkedFileChange) -> Self {
        Self { change: Some(change), error: None }
    }
}

pub(super) enum UndoRecipe {
    Rename { tree_uri: String, current_rel: Vec<String>, expect: ProviderDocument, old_name: String },
    Moves { tree_uri: String, items: Vec<UndoMove> },
}

pub(super) struct UndoMove {
    kind: UndoMoveKind,
    current_name: String,
    expect: ProviderDocument,
    orig_parent_rel: Vec<String>,
    orig_name: String,
}

pub(super) enum UndoMoveKind {
    Folder { current_rel: Vec<String> },
    Book { book_id: String, current_parent_rel: Vec<String> },
}

fn failure(target: LinkedFileTarget, error: LinkedFileError) -> LinkedFileFailure {
    LinkedFileFailure { target, error }
}

fn provider_error(problem: ProviderProblem) -> LinkedFileError {
    match problem {
        ProviderProblem::Access => LinkedFileError::Access,
        ProviderProblem::Missing => LinkedFileError::NotFound,
        ProviderProblem::Unavailable => LinkedFileError::Failed { message: "the provider is unavailable".into() },
        ProviderProblem::Loading | ProviderProblem::Partial => LinkedFileError::Unverifiable,
        ProviderProblem::Unsupported => LinkedFileError::Unsupported,
    }
}

fn failed(error: impl ToString) -> LinkedFileError {
    LinkedFileError::Failed { message: error.to_string() }
}

fn safe_segment(name: &str) -> bool {
    !name.is_empty()
        && name != "."
        && name != ".."
        && !name.contains('/')
        && !name.contains('\\')
        && !name.chars().any(char::is_control)
}

fn safe_folder_segment(name: &str) -> bool {
    safe_segment(name)
        && !name.starts_with('.')
        && !name.to_ascii_lowercase().ends_with(".sdr")
        && !name.trim().is_empty()
}

fn normalized_size(size: Option<u64>) -> Option<u64> {
    size.filter(|size| *size > 0)
}

fn normalized_modified(modified: Option<u64>) -> Option<u64> {
    modified.filter(|modified| *modified > 0)
}

fn normalized_mime(mime: Option<&str>) -> Option<String> {
    mime.map(|mime| mime.trim().to_ascii_lowercase()).filter(|mime| !mime.is_empty())
}

fn same_document_metadata(a: &ProviderDocument, b: &ProviderDocument) -> bool {
    a.folder == b.folder
        && normalized_size(a.size) == normalized_size(b.size)
        && normalized_modified(a.modified_ms) == normalized_modified(b.modified_ms)
        && normalized_mime(a.mime_type.as_deref()) == normalized_mime(b.mime_type.as_deref())
}

fn same_linked_metadata(a: &LinkedDocument, b: &LinkedDocument) -> bool {
    a.size == b.size && a.modified_ms == b.modified_ms && a.mime_type == b.mime_type
}

fn valid_entry(entry: &ProviderDocument) -> bool {
    !entry.id.is_empty() && safe_segment(&entry.name)
}

fn validate_children(documents: Vec<ProviderDocument>) -> OpResult<Vec<ProviderDocument>> {
    if documents.len() > MAX_LIST_ENTRIES {
        return Err(LinkedFileError::Unverifiable);
    }
    let mut ids = HashSet::with_capacity(documents.len());
    for entry in &documents {
        if !valid_entry(entry) || !ids.insert(entry.id.as_str()) {
            return Err(LinkedFileError::Unverifiable);
        }
    }
    Ok(documents)
}

fn source_of(links: &Links) -> OpResult<Arc<dyn BookSource>> {
    links.book_source().ok_or(LinkedFileError::NotLinked)
}

fn directory_of(links: &Links) -> OpResult<Arc<Directory>> {
    let live = links.directory().map_err(|_| failed("linked folders could not be read"))?;
    let directory = live.lock_unpoisoned().clone();
    Ok(directory)
}

fn list_children(source: &dyn BookSource, tree_uri: &str, id: &str) -> OpResult<Vec<ProviderDocument>> {
    let reply = source.document_children(tree_uri.to_owned(), id.to_owned());
    if let Some(problem) = reply.problem {
        return Err(provider_error(problem));
    }
    validate_children(reply.documents)
}

fn root_document(source: &dyn BookSource, folder: &LinkedFolder) -> OpResult<ProviderDocument> {
    let reply = source.root_document(folder.uri.clone());
    if let Some(problem) = reply.problem {
        return Err(provider_error(problem));
    }
    let doc = reply.document.ok_or(LinkedFileError::NotFound)?;
    if !doc.folder || doc.id.is_empty() {
        return Err(LinkedFileError::NotFound);
    }
    if !safe_segment(&doc.name) {
        return Err(LinkedFileError::Unverifiable);
    }
    Ok(doc)
}

fn display_folder(links: &Links, tree_uri: &str, rel: &[String]) -> PathBuf {
    let mut path = links.prefix.join(tree_key(tree_uri));
    for segment in rel {
        path.push(segment);
    }
    path
}

fn split_folder(links: &Links, directory: &Directory, path: &str) -> OpResult<(LinkedFolder, Vec<String>)> {
    let raw = Path::new(path);
    if !raw.is_absolute() {
        return Err(LinkedFileError::NotLinked);
    }
    if path.split('/').any(|segment| segment == "." || segment == "..") {
        return Err(LinkedFileError::InvalidName);
    }
    for component in raw.components() {
        match component {
            Component::RootDir => {}
            Component::Normal(name) => {
                let Some(name) = name.to_str() else { return Err(LinkedFileError::InvalidName) };
                if !safe_segment(name) {
                    return Err(LinkedFileError::InvalidName);
                }
            }
            Component::CurDir | Component::ParentDir | Component::Prefix(_) => {
                return Err(LinkedFileError::InvalidName);
            }
        }
    }
    let normalized = verso_core::library::collections::normalize(raw);
    for folder in &directory.folders {
        let root = links.prefix.join(tree_key(&folder.uri));
        if normalized == root {
            return Ok((folder.clone(), Vec::new()));
        }
        if let Ok(rest) = normalized.strip_prefix(&root) {
            let mut rel = Vec::new();
            for component in rest.components() {
                let Component::Normal(name) = component else {
                    return Err(LinkedFileError::Unverifiable);
                };
                let Some(name) = name.to_str() else { return Err(LinkedFileError::InvalidName) };
                if !safe_folder_segment(name) {
                    return Err(LinkedFileError::InvalidName);
                }
                rel.push(name.to_owned());
            }
            if rel.len() > MAX_DEPTH {
                return Err(LinkedFileError::InvalidName);
            }
            return Ok((folder.clone(), rel));
        }
    }
    Err(LinkedFileError::NotLinked)
}

struct ResolvedFolder {
    rel: Vec<String>,
    id: String,
    caps: DocumentCapabilities,
}

fn resolve_folder(
    source: &dyn BookSource,
    folder: &LinkedFolder,
    root: &ProviderDocument,
    rel: &[String],
) -> OpResult<ResolvedFolder> {
    if rel.len() > MAX_DEPTH {
        return Err(LinkedFileError::Unverifiable);
    }
    let mut current = ResolvedFolder { rel: Vec::new(), id: root.id.clone(), caps: root.capabilities };
    let mut seen = HashSet::from([root.id.clone()]);
    for wanted in rel {
        if !safe_folder_segment(wanted) {
            return Err(LinkedFileError::Unverifiable);
        }
        let entries = list_children(source, &folder.uri, &current.id)?;
        let found: Vec<&ProviderDocument> =
            entries.iter().filter(|entry| entry.folder && entry.name == *wanted).collect();
        let [entry] = found.as_slice() else {
            return Err(if found.is_empty() { LinkedFileError::NotFound } else { LinkedFileError::Unverifiable });
        };
        if entry.id == current.id || !seen.insert(entry.id.clone()) {
            return Err(LinkedFileError::Unverifiable);
        }
        current = ResolvedFolder {
            rel: current.rel.iter().cloned().chain([(*wanted).clone()]).collect(),
            id: entry.id.clone(),
            caps: entry.capabilities,
        };
    }
    Ok(current)
}

struct Located {
    parent_rel: Vec<String>,
    parent_id: String,
    entry: ProviderDocument,
    siblings: Vec<ProviderDocument>,
}

fn locate_folder(
    source: &dyn BookSource,
    folder: &LinkedFolder,
    root: &ProviderDocument,
    rel: &[String],
) -> OpResult<Located> {
    let Some(name) = rel.last() else { return Err(LinkedFileError::RootProtected) };
    let parent_rel = rel[..rel.len() - 1].to_vec();
    let parent = resolve_folder(source, folder, root, &parent_rel)?;
    let siblings = list_children(source, &folder.uri, &parent.id)?;
    let found: Vec<ProviderDocument> =
        siblings.iter().filter(|entry| entry.folder && entry.name == *name).cloned().collect();
    match found.as_slice() {
        [entry] => Ok(Located { parent_rel, parent_id: parent.id, entry: entry.clone(), siblings }),
        [] => Err(LinkedFileError::NotFound),
        _ => Err(LinkedFileError::Unverifiable),
    }
}

struct TreeFile {
    inner: Vec<String>,
    doc: ProviderDocument,
}

fn walk_tree(source: &dyn BookSource, tree_uri: &str, folder_id: &str) -> OpResult<Vec<TreeFile>> {
    fn walk(
        source: &dyn BookSource,
        tree_uri: &str,
        folder_id: &str,
        inner: &mut Vec<String>,
        depth: usize,
        seen: &mut HashSet<String>,
        out: &mut Vec<TreeFile>,
    ) -> OpResult<()> {
        if depth > MAX_DEPTH || seen.len() >= MAX_TREE_ENTRIES {
            return Err(LinkedFileError::Unverifiable);
        }
        for entry in list_children(source, tree_uri, folder_id)? {
            if !seen.insert(entry.id.clone()) {
                return Err(LinkedFileError::Unverifiable);
            }
            if seen.len() > MAX_TREE_ENTRIES {
                return Err(LinkedFileError::Unverifiable);
            }
            if entry.folder {
                let skip = entry.name.starts_with('.') || entry.name.to_ascii_lowercase().ends_with(".sdr");
                if skip {
                    continue;
                }
                inner.push(entry.name.clone());
                let result = walk(source, tree_uri, &entry.id, inner, depth + 1, seen, out);
                inner.pop();
                result?;
            } else {
                out.push(TreeFile { inner: inner.clone(), doc: entry });
            }
        }
        Ok(())
    }
    let mut inner = Vec::new();
    let mut seen = HashSet::from([folder_id.to_owned()]);
    let mut files = Vec::new();
    walk(source, tree_uri, folder_id, &mut inner, 0, &mut seen, &mut files)?;
    Ok(files)
}

fn slot_of(links: &Links, old_path: &Path) -> OpResult<String> {
    let rest = old_path.strip_prefix(&links.prefix).map_err(|_| LinkedFileError::NotLinked)?;
    let component = rest.components().next().ok_or(LinkedFileError::NotLinked)?;
    match component {
        Component::Normal(slot) => slot.to_str().map(ToOwned::to_owned).ok_or(LinkedFileError::NotLinked),
        _ => Err(LinkedFileError::NotLinked),
    }
}

fn path_for(links: &Links, slot: &str, doc: &LinkedDocument) -> PathBuf {
    let mut path = links.prefix.join(slot);
    for segment in &doc.folders {
        path.push(segment);
    }
    path.push(doc.file_name());
    path
}

fn linked_doc(folders: Vec<String>, entry: &ProviderDocument) -> LinkedDocument {
    LinkedDocument {
        id: entry.id.clone(),
        folders,
        name: entry.name.clone(),
        size: entry.size,
        modified_ms: entry.modified_ms,
        mime_type: entry.mime_type.clone(),
    }
    .normalized()
}

fn new_route_size(entry: &ProviderDocument, fallback: u64) -> u64 {
    entry.size.filter(|&size| size > 0).unwrap_or(fallback)
}

fn commit(
    discovery: &Discovery,
    directory: &Arc<Directory>,
    incoming: Vec<(Option<PathBuf>, Book)>,
    missing: Vec<PathBuf>,
    mut empty_remove: Vec<PathBuf>,
    mut empty_add: Vec<PathBuf>,
    directory_changed: bool,
) -> OpResult<()> {
    empty_remove.sort();
    empty_remove.dedup();
    empty_add.sort();
    empty_add.dedup();
    if directory_changed {
        Discovery::persist(&discovery.links, directory).map_err(failed)?;
    }
    if !incoming.is_empty() || !missing.is_empty() || !empty_remove.is_empty() || !empty_add.is_empty() {
        Discovery::save_books_folders(&discovery.worker, incoming, missing, empty_remove, empty_add).map_err(failed)?;
    }
    Ok(())
}

fn repath_queue(queue: &mut std::collections::VecDeque<Unfinished>, moves: &HashMap<PathBuf, PathBuf>) {
    for item in queue.iter_mut() {
        if let Some(next) = moves.get(&item.path) {
            item.path = next.clone();
        }
    }
}

fn book_after_move(index: &LibraryIndex, old_path: &Path, new_path: &Path) -> Option<Book> {
    let mut book = index.books.iter().find(|b| b.path == old_path && b.available)?.clone();
    book.path = new_path.to_owned();
    // A moved entry is incoming state, not a reader's write to an entered id.
    book.id.clear();
    book.annotation_id.clear();
    Some(book)
}

fn add_removed_for_new_folder(index: &LibraryIndex, folder: &Path, empty_remove: &mut HashSet<PathBuf>) {
    for marker in &index.empty_folders {
        if core_source::is_linked(marker) && (folder == marker || folder.starts_with(marker)) {
            empty_remove.insert(marker.clone());
        }
    }
}

fn chosen_root_ids(source: &dyn BookSource, directory: &Directory, chosen_uri: &str) -> OpResult<HashSet<String>> {
    let chosen = directory.folders.iter().find(|f| f.uri == chosen_uri).ok_or(LinkedFileError::NotLinked)?;
    // Document IDs are local to an authority. An unreadable sibling grant
    // could be a nested root, so do not assume it is safe to move.
    directory
        .folders
        .iter()
        .filter(|f| f.authority == chosen.authority)
        .map(|f| root_document(source, f).map(|root| root.id))
        .collect()
}

fn subtree_has_root(
    source: &dyn BookSource,
    tree_uri: &str,
    folder_id: &str,
    roots: &HashSet<String>,
    depth: usize,
    seen: &mut HashSet<String>,
    entries: &mut usize,
) -> OpResult<bool> {
    if depth > MAX_DEPTH {
        return Err(LinkedFileError::Unverifiable);
    }
    for entry in list_children(source, tree_uri, folder_id)? {
        *entries += 1;
        if *entries > MAX_TREE_ENTRIES || !seen.insert(entry.id.clone()) {
            return Err(LinkedFileError::Unverifiable);
        }
        if roots.contains(&entry.id) {
            return Ok(true);
        }
        if entry.folder && subtree_has_root(source, tree_uri, &entry.id, roots, depth + 1, seen, entries)? {
            return Ok(true);
        }
    }
    Ok(false)
}

fn ensure_not_protected_root(
    source: &dyn BookSource,
    tree_uri: &str,
    entry: &ProviderDocument,
    roots: &HashSet<String>,
) -> OpResult<()> {
    if roots.contains(&entry.id) {
        return Err(LinkedFileError::RootProtected);
    }
    if !entry.folder {
        return Ok(());
    }
    let mut seen = HashSet::from([entry.id.clone()]);
    let mut entries = 0;
    if subtree_has_root(source, tree_uri, &entry.id, roots, 0, &mut seen, &mut entries)? {
        return Err(LinkedFileError::RootProtected);
    }
    Ok(())
}

fn provider_fingerprint(source: &dyn BookSource, tree_uri: &str, id: &str) -> Option<String> {
    let fd = source.open_book(tree_uri.to_owned(), id.to_owned());
    if fd < 0 {
        return None;
    }
    // SAFETY: Kotlin detached the descriptor for Rust to own and close.
    let mut file = unsafe { File::from_raw_fd(fd) }.take(verso_core::library::intake::MAX_BOOK_BYTES + 1);
    let mut hasher = Hasher::new();
    let mut buffer = [0u8; 64 * 1024];
    loop {
        match file.read(&mut buffer) {
            Ok(0) => break,
            Ok(n) => hasher.update(&buffer[..n]),
            Err(_) => return None,
        }
    }
    (file.limit() != 0).then(|| hasher.finish())
}

fn match_moved_file<'a>(
    source: &dyn BookSource,
    tree_uri: &str,
    route: &Route,
    tail_folders: &[String],
    subtree: &'a [TreeFile],
    old_fingerprint: Option<&str>,
) -> Option<&'a TreeFile> {
    if let Some(file) = subtree.iter().find(|file| file.doc.id == route.document.id) {
        let candidate = linked_doc(file.inner.clone(), &file.doc);
        if file.inner == tail_folders
            && candidate.name == route.document.name
            && same_linked_metadata(&candidate, &route.document)
        {
            return Some(file);
        }
        return None;
    }
    let old_fingerprint = old_fingerprint.filter(|fingerprint| !fingerprint.is_empty())?;
    let candidates: Vec<&TreeFile> = subtree
        .iter()
        .filter(|file| {
            file.inner == tail_folders && {
                let candidate = linked_doc(file.inner.clone(), &file.doc);
                candidate.name == route.document.name && same_linked_metadata(&candidate, &route.document)
            }
        })
        .collect();
    let mut matched = None;
    for file in candidates {
        let Some(fingerprint) = provider_fingerprint(source, tree_uri, &file.doc.id) else { continue };
        if fingerprint != old_fingerprint {
            continue;
        }
        if matched.is_some() {
            return None;
        }
        matched = Some(file);
    }
    matched
}

struct RouteMove {
    old_path: PathBuf,
    new_path: PathBuf,
}

#[allow(clippy::too_many_arguments)]
fn reconcile_moved_folder(
    source: &dyn BookSource,
    links: &Links,
    directory: &mut Arc<Directory>,
    index: &LibraryIndex,
    chosen_uri: &str,
    old_rel: &[String],
    new_rel: &[String],
    subtree: &[TreeFile],
    empty_remove: &mut HashSet<PathBuf>,
    empty_add: &mut HashSet<PathBuf>,
) -> (Vec<RouteMove>, Vec<PathBuf>) {
    let old_display = display_folder(links, chosen_uri, old_rel);
    for marker in &index.empty_folders {
        if marker == &old_display || marker.starts_with(&old_display) {
            let suffix = marker.strip_prefix(&old_display).unwrap_or_else(|_| Path::new(""));
            let mut moved_marker = display_folder(links, chosen_uri, new_rel);
            if !suffix.as_os_str().is_empty() {
                moved_marker.push(suffix);
            }
            empty_remove.insert(marker.clone());
            empty_add.insert(moved_marker);
        }
    }
    if subtree.is_empty() {
        empty_add.insert(display_folder(links, chosen_uri, new_rel));
    }

    let affected: Vec<(PathBuf, Route)> = directory
        .routes
        .iter()
        .filter(|(_, route)| {
            route.grants.first().map(String::as_str) == Some(chosen_uri)
                && route.document.folders.len() >= old_rel.len()
                && route.document.folders[..old_rel.len()] == *old_rel
        })
        .map(|(path, route)| (path.clone(), route.clone()))
        .collect();
    let mut moves = Vec::new();
    let mut missing = Vec::new();
    for (old_path, route) in affected {
        let tail_folders = route.document.folders[old_rel.len()..].to_vec();
        let old_fingerprint =
            index.books.iter().find(|b| b.path == old_path && b.available).map(|b| b.fingerprint.clone());
        let matched = match_moved_file(source, chosen_uri, &route, &tail_folders, subtree, old_fingerprint.as_deref());
        let Some(file) = matched else {
            log::warn!("linked move: no verified document for {}", old_path.display());
            Arc::make_mut(directory).routes.remove(&old_path);
            missing.push(old_path);
            continue;
        };
        let mut folders = new_rel.to_vec();
        folders.extend(file.inner.iter().cloned());
        let document = linked_doc(folders, &file.doc);
        let Ok(slot) = slot_of(links, &old_path) else {
            Arc::make_mut(directory).routes.remove(&old_path);
            missing.push(old_path);
            continue;
        };
        let new_path = path_for(links, &slot, &document);
        let new_route = Route {
            authority: route.authority.clone(),
            size: new_route_size(&file.doc, route.size),
            document,
            grants: route.grants.clone(),
            previous: (new_path != old_path).then(|| old_path.clone()).or(route.previous),
        };
        let routes = &mut Arc::make_mut(directory).routes;
        routes.remove(&old_path);
        routes.insert(new_path.clone(), new_route);
        let folder = display_folder(links, chosen_uri, &routes[&new_path].document.folders);
        add_removed_for_new_folder(index, &folder, empty_remove);
        moves.push(RouteMove { old_path, new_path });
    }
    (moves, missing)
}

fn apply_route_moves(
    index: &LibraryIndex,
    moves: &[RouteMove],
    incoming: &mut Vec<(Option<PathBuf>, Book)>,
    queue_moves: &mut HashMap<PathBuf, PathBuf>,
) {
    for RouteMove { old_path, new_path } in moves {
        queue_moves.insert(old_path.clone(), new_path.clone());
        if let Some(book) = book_after_move(index, old_path, new_path) {
            incoming.push((Some(old_path.clone()), book));
        }
    }
}

struct FolderUpdate {
    incoming: Vec<(Option<PathBuf>, Book)>,
    missing: Vec<PathBuf>,
}

#[allow(clippy::too_many_arguments)]
fn reconcile_folder_update(
    source: &dyn BookSource,
    discovery: &mut Discovery,
    directory: &mut Arc<Directory>,
    index: &LibraryIndex,
    chosen_uri: &str,
    old_rel: &[String],
    new_rel: &[String],
    subtree: &[TreeFile],
    empty_remove: &mut HashSet<PathBuf>,
    empty_add: &mut HashSet<PathBuf>,
) -> FolderUpdate {
    let (route_moves, missing) = reconcile_moved_folder(
        source,
        &discovery.links,
        directory,
        index,
        chosen_uri,
        old_rel,
        new_rel,
        subtree,
        empty_remove,
        empty_add,
    );
    let mut incoming = Vec::new();
    let mut queue_moves = HashMap::new();
    apply_route_moves(index, &route_moves, &mut incoming, &mut queue_moves);
    repath_queue(&mut discovery.queue, &queue_moves);
    FolderUpdate { incoming, missing }
}

fn check_children_name_collision(children: &[ProviderDocument], key: &str) -> bool {
    children.iter().any(|entry| name_key(&entry.name) == key)
}

fn create_folder(discovery: &mut Discovery, parent_path: &str, raw_name: &str) -> FileOutcome {
    let name = match folder_name(raw_name) {
        Ok(name) if safe_folder_segment(name) => name.to_owned(),
        _ => return FileOutcome::error(LinkedFileError::InvalidName),
    };
    let links = discovery.links.clone();
    let directory = match directory_of(&links) {
        Ok(directory) => directory,
        Err(error) => return FileOutcome::error(error),
    };
    let (folder, parent_rel) = match split_folder(&links, &directory, parent_path) {
        Ok((_, rel)) if rel.len() >= MAX_DEPTH => return FileOutcome::error(LinkedFileError::InvalidName),
        Ok(value) => value,
        Err(error) => return FileOutcome::error(error),
    };
    let source = match source_of(&links) {
        Ok(source) => source,
        Err(error) => return FileOutcome::error(error),
    };
    let root = match root_document(&*source, &folder) {
        Ok(root) => root,
        Err(error) => return FileOutcome::error(error),
    };
    let parent = match resolve_folder(&*source, &folder, &root, &parent_rel) {
        Ok(parent) => parent,
        Err(error) => return FileOutcome::error(error),
    };
    if !parent.caps.can_create_folder {
        return FileOutcome::error(LinkedFileError::Unsupported);
    }
    let before = match list_children(&*source, &folder.uri, &parent.id) {
        Ok(children) => children,
        Err(error) => return FileOutcome::error(error),
    };
    let key = name_key(&name);
    if check_children_name_collision(&before, &key) {
        return FileOutcome::error(LinkedFileError::AlreadyExists);
    }
    let mutation = source.create_folder(folder.uri.clone(), parent.id.clone(), name.clone());
    let after = match list_children(&*source, &folder.uri, &parent.id) {
        Ok(children) => children,
        Err(error) => {
            return FileOutcome::error(mutation.problem.map_or(error, provider_error));
        }
    };
    let created = mutation
        .document_id
        .as_deref()
        .and_then(|id| after.iter().find(|entry| entry.id == id && entry.folder && name_key(&entry.name) == key));
    let Some(created) = created else {
        let error =
            mutation.problem.map(provider_error).unwrap_or_else(|| failed("the provider did not create the folder"));
        return FileOutcome::error(error);
    };
    let mut rel = parent_rel;
    rel.push(created.name.clone());
    let new_path = display_folder(&links, &folder.uri, &rel);
    let new_path_string = new_path.to_string_lossy().into_owned();
    let target = LinkedFileTarget::Folder { path: new_path_string };
    if let Err(error) = commit(discovery, &directory, Vec::new(), Vec::new(), Vec::new(), vec![new_path], false) {
        return FileOutcome::error(error);
    }
    FileOutcome::changed(LinkedFileChange {
        preview: None,
        deleted_ids: Vec::new(),
        edits: vec![LinkedFileEdit { target: target.clone(), result: target }],
        failures: Vec::new(),
        undo: None,
    })
}

struct RenameDone {
    new_rel: Vec<String>,
    entry: ProviderDocument,
}

fn find_renamed_entry(
    list: &[ProviderDocument],
    original: &ProviderDocument,
    returned: Option<&str>,
    expected_key: &str,
) -> Option<ProviderDocument> {
    let matches = |entry: &ProviderDocument| {
        entry.folder
            && name_key(&entry.name) == expected_key
            && entry.name != original.name
            && same_document_metadata(entry, original)
    };
    if let Some(id) = returned {
        return list.iter().find(|entry| entry.id == id && matches(entry)).cloned();
    }
    list.iter().find(|entry| entry.id == original.id && matches(entry)).cloned()
}

#[allow(clippy::too_many_arguments)]
fn apply_rename(
    discovery: &mut Discovery,
    directory: &mut Arc<Directory>,
    index: &LibraryIndex,
    source: &dyn BookSource,
    folder: &LinkedFolder,
    parent_rel: &[String],
    parent_id: &str,
    entry: &ProviderDocument,
    old_rel: &[String],
    requested_name: &str,
) -> OpResult<(RenameDone, FolderUpdate, HashSet<PathBuf>, HashSet<PathBuf>)> {
    let mutation = source.rename_document(folder.uri.clone(), entry.id.clone(), requested_name.to_owned());
    let problem = mutation.problem;
    let after = list_children(source, &folder.uri, parent_id)?;
    let expected = name_key(requested_name);
    let Some(renamed) = find_renamed_entry(&after, entry, mutation.document_id.as_deref(), &expected) else {
        if let Some(problem) = problem {
            return Err(provider_error(problem));
        }
        return Err(failed("the provider did not rename the folder"));
    };
    let new_rel: Vec<String> = parent_rel.iter().cloned().chain([renamed.name.clone()]).collect();
    let subtree = walk_tree(source, &folder.uri, &renamed.id)?;
    let mut empty_remove = HashSet::new();
    let mut empty_add = HashSet::new();
    let update = reconcile_folder_update(
        source,
        discovery,
        directory,
        index,
        &folder.uri,
        old_rel,
        &new_rel,
        &subtree,
        &mut empty_remove,
        &mut empty_add,
    );
    Ok((RenameDone { new_rel, entry: renamed }, update, empty_remove, empty_add))
}

fn rename_folder(discovery: &mut Discovery, request_id: u64, folder_path: &str, raw_name: &str) -> FileOutcome {
    let name = match folder_name(raw_name) {
        Ok(name) if safe_folder_segment(name) => name.to_owned(),
        _ => return FileOutcome::error(LinkedFileError::InvalidName),
    };
    let links = discovery.links.clone();
    let mut directory = match directory_of(&links) {
        Ok(directory) => directory,
        Err(error) => return FileOutcome::error(error),
    };
    let (folder, rel) = match split_folder(&links, &directory, folder_path) {
        Ok(value) => value,
        Err(error) => return FileOutcome::error(error),
    };
    if rel.is_empty() {
        return FileOutcome::error(LinkedFileError::RootProtected);
    }
    let source = match source_of(&links) {
        Ok(source) => source,
        Err(error) => return FileOutcome::error(error),
    };
    let root = match root_document(&*source, &folder) {
        Ok(root) => root,
        Err(error) => return FileOutcome::error(error),
    };
    let located = match locate_folder(&*source, &folder, &root, &rel) {
        Ok(located) => located,
        Err(error) => return FileOutcome::error(error),
    };
    let protected = match chosen_root_ids(&*source, &directory, &folder.uri) {
        Ok(ids) => ids,
        Err(error) => return FileOutcome::error(error),
    };
    if let Err(error) = ensure_not_protected_root(&*source, &folder.uri, &located.entry, &protected) {
        return FileOutcome::error(error);
    }
    let old_rel: Vec<String> = located.parent_rel.iter().cloned().chain([located.entry.name.clone()]).collect();
    let old_display = display_folder(&links, &folder.uri, &old_rel);
    if name == located.entry.name {
        let target = LinkedFileTarget::Folder { path: old_display.to_string_lossy().into_owned() };
        return FileOutcome::changed(LinkedFileChange {
            preview: None,
            deleted_ids: Vec::new(),
            edits: vec![LinkedFileEdit { target: target.clone(), result: target }],
            failures: Vec::new(),
            undo: None,
        });
    }
    if !located.entry.capabilities.can_rename {
        return FileOutcome::error(LinkedFileError::Unsupported);
    }
    let key = name_key(&name);
    if located.siblings.iter().any(|entry| entry.id != located.entry.id && name_key(&entry.name) == key) {
        return FileOutcome::error(LinkedFileError::AlreadyExists);
    }
    let index = match discovery.worker.current_for_edit() {
        Ok(index) => index,
        Err(error) => return FileOutcome::error(failed(error)),
    };
    let (done, update, empty_remove, empty_add) = match apply_rename(
        discovery,
        &mut directory,
        &index,
        &*source,
        &folder,
        &located.parent_rel,
        &located.parent_id,
        &located.entry,
        &old_rel,
        &name,
    ) {
        Ok(value) => value,
        Err(error) => return FileOutcome::error(error),
    };
    if let Err(error) = commit(
        discovery,
        &directory,
        update.incoming,
        update.missing,
        empty_remove.into_iter().collect(),
        empty_add.into_iter().collect(),
        true,
    ) {
        return FileOutcome::error(error);
    }
    let new_display = display_folder(&links, &folder.uri, &done.new_rel);
    discovery.last_file_undo = Some((
        request_id,
        UndoRecipe::Rename {
            tree_uri: folder.uri.clone(),
            current_rel: done.new_rel.clone(),
            expect: done.entry.clone(),
            old_name: located.entry.name.clone(),
        },
    ));
    FileOutcome::changed(LinkedFileChange {
        preview: None,
        deleted_ids: Vec::new(),
        edits: vec![LinkedFileEdit {
            target: LinkedFileTarget::Folder { path: old_display.to_string_lossy().into_owned() },
            result: LinkedFileTarget::Folder { path: new_display.to_string_lossy().into_owned() },
        }],
        failures: Vec::new(),
        undo: Some(request_id),
    })
}

enum MovePlanKind {
    Folder,
    Book { book_id: String, route_path: PathBuf },
}

struct MovePlan {
    chosen: LinkedFolder,
    doc_id: String,
    parent_rel: Vec<String>,
    parent_id: String,
    entry: ProviderDocument,
    dest_rel: Vec<String>,
    dest_id: String,
    kind: MovePlanKind,
    target: LinkedFileTarget,
    restored_folder: Option<String>,
}

impl MovePlan {
    fn is_folder(&self) -> bool {
        matches!(self.kind, MovePlanKind::Folder)
    }
}

struct MovePreflight {
    directory: Arc<Directory>,
    index: Arc<LibraryIndex>,
    plans: Vec<MovePlan>,
    chosen: LinkedFolder,
}

#[allow(clippy::too_many_arguments)]
fn find_book_target(
    links: &Links,
    directory: &Directory,
    index: &LibraryIndex,
    source: &dyn BookSource,
    chosen: &LinkedFolder,
    root: &ProviderDocument,
    id: &str,
) -> OpResult<(Book, Route, ResolvedFolder, ProviderDocument)> {
    let book = index.books.iter().find(|book| book.id == id).ok_or(LinkedFileError::NotFound)?;
    if !core_source::is_linked(&book.path) {
        return Err(LinkedFileError::NotLinked);
    }
    if !book.available {
        return Err(LinkedFileError::NotFound);
    }
    let route = directory.routes.get(&book.path).ok_or(LinkedFileError::NotLinked)?;
    if route.grants.first().map(String::as_str) != Some(chosen.uri.as_str()) {
        return Err(LinkedFileError::Unsupported);
    }
    let parent_rel = route.document.folders.clone();
    let parent = resolve_folder(source, chosen, root, &parent_rel)?;
    let children = list_children(source, &chosen.uri, &parent.id)?;
    let entry = children
        .iter()
        .find(|entry| !entry.folder && entry.id == route.document.id)
        .cloned()
        .ok_or(LinkedFileError::NotFound)?;
    let candidate = linked_doc(route.document.folders.clone(), &entry);
    if candidate.name != route.document.name || !same_linked_metadata(&candidate, &route.document) {
        return Err(LinkedFileError::Stale);
    }
    let _ = links;
    Ok((book.clone(), route.clone(), parent, entry))
}

fn check_overlapping_plans(plans: &[MovePlan]) -> OpResult<()> {
    let mut ids = HashSet::new();
    for plan in plans {
        if !ids.insert(plan.doc_id.as_str()) {
            return Err(failed("the selection repeats an item"));
        }
    }
    for (i, first) in plans.iter().enumerate() {
        if !first.is_folder() {
            continue;
        }
        let folder_rel: Vec<String> = first.parent_rel.iter().cloned().chain([first.entry.name.clone()]).collect();
        for (j, other) in plans.iter().enumerate() {
            if i != j
                && other.parent_rel.len() >= folder_rel.len()
                && other.parent_rel[..folder_rel.len()] == *folder_rel
            {
                return Err(failed("selected items overlap"));
            }
        }
    }
    Ok(())
}

fn preflight_move(discovery: &mut Discovery, items: &[LinkedFileTarget], destination: &str) -> OpResult<MovePreflight> {
    if items.is_empty() {
        return Err(failed("no items to move"));
    }
    let links = discovery.links.clone();
    let directory = directory_of(&links)?;
    let (chosen, dest_rel) = split_folder(&links, &directory, destination)?;
    let source = source_of(&links)?;
    let root = root_document(&*source, &chosen)?;
    let dest = resolve_folder(&*source, &chosen, &root, &dest_rel)?;
    if !dest.caps.can_create_folder {
        return Err(LinkedFileError::Unsupported);
    }
    let dest_children = list_children(&*source, &chosen.uri, &dest.id)?;
    let index = discovery.worker.current_for_edit().map_err(failed)?;
    let protected = chosen_root_ids(&*source, &directory, &chosen.uri)?;
    let mut plans = Vec::new();
    for item in items {
        match item {
            LinkedFileTarget::Folder { path } => {
                let (folder, rel) = split_folder(&links, &directory, path)?;
                if rel.is_empty() {
                    return Err(LinkedFileError::RootProtected);
                }
                if folder.uri != chosen.uri {
                    return Err(LinkedFileError::Unsupported);
                }
                let located = locate_folder(&*source, &chosen, &root, &rel)?;
                ensure_not_protected_root(&*source, &chosen.uri, &located.entry, &protected)?;
                if !located.entry.capabilities.can_move {
                    return Err(LinkedFileError::Unsupported);
                }
                let old_rel: Vec<String> =
                    located.parent_rel.iter().cloned().chain([located.entry.name.clone()]).collect();
                if dest_rel == located.parent_rel {
                    return Err(LinkedFileError::AlreadyHere);
                }
                if dest_rel.starts_with(&old_rel) {
                    return Err(LinkedFileError::InsideItself);
                }
                let target = LinkedFileTarget::Folder {
                    path: display_folder(&links, &chosen.uri, &old_rel).to_string_lossy().into_owned(),
                };
                plans.push(MovePlan {
                    chosen: chosen.clone(),
                    doc_id: located.entry.id.clone(),
                    parent_rel: located.parent_rel.clone(),
                    parent_id: located.parent_id,
                    entry: located.entry,
                    dest_rel: dest_rel.clone(),
                    dest_id: dest.id.clone(),
                    kind: MovePlanKind::Folder,
                    target,
                    restored_folder: None,
                });
            }
            LinkedFileTarget::Book { id } => {
                let (book, route, parent, entry) =
                    find_book_target(&links, &directory, &index, &*source, &chosen, &root, id)?;
                if !entry.capabilities.can_move {
                    return Err(LinkedFileError::Unsupported);
                }
                if dest_rel == route.document.folders {
                    return Err(LinkedFileError::AlreadyHere);
                }
                plans.push(MovePlan {
                    chosen: chosen.clone(),
                    doc_id: entry.id.clone(),
                    parent_rel: parent.rel,
                    parent_id: parent.id,
                    entry,
                    dest_rel: dest_rel.clone(),
                    dest_id: dest.id.clone(),
                    kind: MovePlanKind::Book { book_id: book.id.clone(), route_path: book.path.clone() },
                    target: LinkedFileTarget::Book { id: book.id },
                    restored_folder: None,
                });
            }
        }
    }
    check_overlapping_plans(&plans)?;
    let mut names = HashSet::new();
    for plan in &plans {
        let key = name_key(&plan.entry.name);
        if check_children_name_collision(&dest_children, &key) {
            return Err(LinkedFileError::AlreadyExists);
        }
        if !names.insert(key) {
            return Err(LinkedFileError::AlreadyExists);
        }
    }
    Ok(MovePreflight { directory, index, plans, chosen })
}

fn find_moved_entry(
    list: &[ProviderDocument],
    original: &ProviderDocument,
    mutation_id: Option<&str>,
) -> Option<ProviderDocument> {
    let key = name_key(&original.name);
    let matches = |entry: &ProviderDocument| {
        entry.folder == original.folder && name_key(&entry.name) == key && same_document_metadata(entry, original)
    };
    if let Some(id) = mutation_id {
        return list.iter().find(|entry| entry.id == id && matches(entry)).cloned();
    }
    list.iter().find(|entry| entry.id == original.id && matches(entry)).cloned()
}

struct Executed {
    outcome: FileOutcome,
    undo: Option<UndoRecipe>,
}

fn execute_move_plans(
    discovery: &mut Discovery,
    preflight: MovePreflight,
    is_undo: bool,
    undo_token: Option<u64>,
) -> Executed {
    let MovePreflight { mut directory, index, plans, chosen } = preflight;
    let links = discovery.links.clone();
    let source = match source_of(&links) {
        Ok(source) => source,
        Err(error) => return Executed { outcome: FileOutcome::error(error), undo: None },
    };
    for plan in &plans {
        if plan.chosen.uri != chosen.uri {
            return Executed {
                outcome: FileOutcome::error(failed("items are not in the same chosen folder")),
                undo: None,
            };
        }
    }
    let mutations: Vec<_> = plans
        .iter()
        .map(|plan| {
            source.move_document(chosen.uri.clone(), plan.doc_id.clone(), plan.parent_id.clone(), plan.dest_id.clone())
        })
        .collect();
    let mut dest_lists: HashMap<String, Vec<ProviderDocument>> = HashMap::new();
    let mut source_lists: HashMap<String, Vec<ProviderDocument>> = HashMap::new();
    let mut edits = Vec::new();
    let mut failures = Vec::new();
    let mut incoming: Vec<(Option<PathBuf>, Book)> = Vec::new();
    let mut missing: Vec<PathBuf> = Vec::new();
    let mut empty_remove: HashSet<PathBuf> = HashSet::new();
    let mut empty_add: HashSet<PathBuf> = HashSet::new();
    let mut undo_items: Vec<UndoMove> = Vec::new();
    let mut emptied_parents: HashSet<Vec<String>> = HashSet::new();

    for (plan, mutation) in plans.iter().zip(&mutations) {
        if !dest_lists.contains_key(&plan.dest_id) {
            match list_children(&*source, &chosen.uri, &plan.dest_id) {
                Ok(list) => {
                    dest_lists.insert(plan.dest_id.clone(), list);
                }
                Err(error) => {
                    return Executed { outcome: FileOutcome::error(error), undo: None };
                }
            }
        }
        let is_folder = plan.is_folder();
        let actual = find_moved_entry(
            dest_lists.get(&plan.dest_id).expect("listed"),
            &plan.entry,
            mutation.document_id.as_deref(),
        );
        let actual = match actual {
            Some(entry) => entry,
            None => {
                if !source_lists.contains_key(&plan.parent_id) {
                    match list_children(&*source, &chosen.uri, &plan.parent_id) {
                        Ok(list) => {
                            source_lists.insert(plan.parent_id.clone(), list);
                        }
                        Err(error) => {
                            return Executed { outcome: FileOutcome::error(error), undo: None };
                        }
                    }
                }
                let still_there = source_lists.get(&plan.parent_id).is_some_and(|list| {
                    list.iter().any(|entry| {
                        entry.id == plan.doc_id
                            && entry.folder == is_folder
                            && entry.name == plan.entry.name
                            && same_document_metadata(entry, &plan.entry)
                    })
                });
                // The provider can throw after moving and assigning a new ID.
                // Only recover a unique byte match once the original is gone.
                let recovered = (|| {
                    if still_there || is_folder || mutation.document_id.is_some() {
                        return None;
                    }
                    let MovePlanKind::Book { book_id, .. } = &plan.kind else { return None };
                    let book = index.books.iter().find(|b| &b.id == book_id && !b.fingerprint.is_empty())?;
                    let mut candidates = dest_lists
                        .get(&plan.dest_id)?
                        .iter()
                        .filter(|entry| entry.name == plan.entry.name && same_document_metadata(entry, &plan.entry));
                    let candidate = candidates.next()?;
                    if candidates.next().is_some()
                        || provider_fingerprint(&*source, &chosen.uri, &candidate.id)? != book.fingerprint
                    {
                        return None;
                    }
                    Some(candidate.clone())
                })();
                let Some(entry) = recovered else {
                    let error = mutation.problem.map(provider_error).unwrap_or(LinkedFileError::Unverifiable);
                    failures.push(failure(plan.target.clone(), error));
                    continue;
                };
                entry
            }
        };

        if is_folder {
            let old_rel: Vec<String> = plan.parent_rel.iter().cloned().chain([plan.entry.name.clone()]).collect();
            let new_rel: Vec<String> = plan.dest_rel.iter().cloned().chain([actual.name.clone()]).collect();
            let subtree = match walk_tree(&*source, &chosen.uri, &actual.id) {
                Ok(subtree) => subtree,
                Err(error) => {
                    failures.push(failure(plan.target.clone(), error));
                    continue;
                }
            };
            let update = reconcile_folder_update(
                &*source,
                discovery,
                &mut directory,
                &index,
                &chosen.uri,
                &old_rel,
                &new_rel,
                &subtree,
                &mut empty_remove,
                &mut empty_add,
            );
            incoming.extend(update.incoming);
            missing.extend(update.missing);
            let result_folder = plan
                .restored_folder
                .clone()
                .unwrap_or_else(|| display_folder(&links, &chosen.uri, &new_rel).to_string_lossy().into_owned());
            edits.push(LinkedFileEdit {
                target: plan.target.clone(),
                result: LinkedFileTarget::Folder { path: result_folder },
            });
            if !plan.parent_rel.is_empty() {
                emptied_parents.insert(plan.parent_rel.clone());
            }
            if !is_undo {
                undo_items.push(UndoMove {
                    kind: UndoMoveKind::Folder { current_rel: new_rel },
                    current_name: actual.name.clone(),
                    expect: actual.clone(),
                    orig_parent_rel: plan.parent_rel.clone(),
                    orig_name: plan.entry.name.clone(),
                });
            }
        } else {
            let MovePlanKind::Book { book_id, route_path } = &plan.kind else { unreachable!() };
            let Some(old_route) = directory.routes.get(route_path).cloned() else {
                failures.push(failure(plan.target.clone(), LinkedFileError::Stale));
                continue;
            };
            let document = linked_doc(plan.dest_rel.clone(), &actual);
            let Ok(slot) = slot_of(&links, route_path) else {
                failures.push(failure(plan.target.clone(), LinkedFileError::Stale));
                continue;
            };
            let new_path = path_for(&links, &slot, &document);
            let new_route = Route {
                authority: old_route.authority.clone(),
                size: new_route_size(&actual, old_route.size),
                document,
                grants: old_route.grants.clone(),
                previous: (new_path != *route_path).then(|| route_path.clone()).or(old_route.previous),
            };
            let routes = &mut Arc::make_mut(&mut directory).routes;
            routes.remove(route_path);
            routes.insert(new_path.clone(), new_route);
            let folder_path = display_folder(&links, &chosen.uri, &routes[&new_path].document.folders);
            add_removed_for_new_folder(&index, &folder_path, &mut empty_remove);
            let moves = [RouteMove { old_path: route_path.clone(), new_path: new_path.clone() }];
            let mut queue_moves = HashMap::new();
            apply_route_moves(&index, &moves, &mut incoming, &mut queue_moves);
            repath_queue(&mut discovery.queue, &queue_moves);
            edits.push(LinkedFileEdit {
                target: plan.target.clone(),
                result: LinkedFileTarget::Book { id: book_id.clone() },
            });
            if !plan.parent_rel.is_empty() {
                emptied_parents.insert(plan.parent_rel.clone());
            }
            if !is_undo {
                undo_items.push(UndoMove {
                    kind: UndoMoveKind::Book { book_id: book_id.clone(), current_parent_rel: plan.dest_rel.clone() },
                    current_name: actual.name.clone(),
                    expect: actual.clone(),
                    orig_parent_rel: plan.parent_rel.clone(),
                    orig_name: plan.entry.name.clone(),
                });
            }
        }
    }

    let rules = &mut Arc::make_mut(&mut directory);
    for parent_rel in &emptied_parents {
        let parent_display = display_folder(&links, &chosen.uri, parent_rel);
        let has_routes = rules.routes.values().any(|route| {
            route.grants.first().map(String::as_str) == Some(chosen.uri.as_str())
                && route.document.folders.len() >= parent_rel.len()
                && route.document.folders[..parent_rel.len()] == **parent_rel
        });
        let has_marker = empty_add
            .iter()
            .chain(index.empty_folders.iter().filter(|marker| !empty_remove.contains(*marker)))
            .any(|marker| marker == &parent_display || marker.starts_with(&parent_display));
        if !has_routes && !has_marker {
            empty_add.insert(parent_display);
        }
    }

    if let Err(error) = commit(
        discovery,
        &directory,
        incoming,
        missing,
        empty_remove.into_iter().collect(),
        empty_add.into_iter().collect(),
        true,
    ) {
        return Executed { outcome: FileOutcome::error(error), undo: None };
    }
    if edits.is_empty() {
        let error = failures.first().map(|item| item.error.clone()).unwrap_or_else(|| failed("nothing moved"));
        return Executed { outcome: FileOutcome::error(error), undo: None };
    }
    let can_undo = !is_undo && !undo_items.is_empty();
    let undo_recipe =
        if can_undo { Some(UndoRecipe::Moves { tree_uri: chosen.uri.clone(), items: undo_items }) } else { None };
    let undo = if can_undo { undo_token } else { None };
    Executed {
        outcome: FileOutcome::changed(LinkedFileChange {
            preview: None,
            deleted_ids: Vec::new(),
            edits,
            failures,
            undo,
        }),
        undo: undo_recipe,
    }
}

fn move_items(
    discovery: &mut Discovery,
    request_id: u64,
    items: &[LinkedFileTarget],
    destination: &str,
) -> FileOutcome {
    let preflight = match preflight_move(discovery, items, destination) {
        Ok(preflight) => preflight,
        Err(error) => return FileOutcome::error(error),
    };
    let executed = execute_move_plans(discovery, preflight, false, Some(request_id));
    if let Some(undo) = executed.undo {
        discovery.last_file_undo = Some((request_id, undo));
    }
    executed.outcome
}

fn preflight_undo_moves(discovery: &mut Discovery, tree_uri: &str, items: &[UndoMove]) -> OpResult<MovePreflight> {
    let links = discovery.links.clone();
    let directory = directory_of(&links)?;
    let chosen =
        directory.folders.iter().find(|folder| folder.uri == tree_uri).cloned().ok_or(LinkedFileError::NotLinked)?;
    let source = source_of(&links)?;
    let root = root_document(&*source, &chosen).map_err(stale_if_gone)?;
    let index = discovery.worker.current_for_edit().map_err(failed)?;
    let protected = chosen_root_ids(&*source, &directory, &chosen.uri).map_err(stale_if_gone)?;
    let mut plans = Vec::new();
    for item in items {
        let (current_parent_rel, parent_id, entry, parent, kind, target, restored) = match &item.kind {
            UndoMoveKind::Folder { current_rel } => {
                if current_rel.is_empty() {
                    return Err(LinkedFileError::RootProtected);
                }
                let located = locate_folder(&*source, &chosen, &root, current_rel).map_err(stale_if_gone)?;
                if located.entry.id != item.expect.id
                    || located.entry.name != item.expect.name
                    || located.entry.name != item.current_name
                    || located.entry.name != item.orig_name
                    || !same_document_metadata(&located.entry, &item.expect)
                {
                    return Err(LinkedFileError::Stale);
                }
                ensure_not_protected_root(&*source, &chosen.uri, &located.entry, &protected)?;
                if !located.entry.capabilities.can_move {
                    return Err(LinkedFileError::Unsupported);
                }
                if item.orig_parent_rel == located.parent_rel {
                    return Err(LinkedFileError::AlreadyHere);
                }
                if item.orig_parent_rel.starts_with(current_rel) {
                    return Err(LinkedFileError::InsideItself);
                }
                let target = LinkedFileTarget::Folder {
                    path: display_folder(&links, &chosen.uri, current_rel).to_string_lossy().into_owned(),
                };
                let restored = display_folder(&links, &chosen.uri, &item.orig_parent_rel)
                    .join(&item.orig_name)
                    .to_string_lossy()
                    .into_owned();
                (
                    located.parent_rel,
                    located.parent_id,
                    located.entry,
                    resolve_folder(&*source, &chosen, &root, &item.orig_parent_rel).map_err(stale_if_gone)?,
                    MovePlanKind::Folder,
                    target,
                    Some(restored),
                )
            }
            UndoMoveKind::Book { book_id, current_parent_rel } => {
                let book = index.books.iter().find(|book| book.id == *book_id).ok_or(LinkedFileError::Stale)?;
                if !book.available || !core_source::is_linked(&book.path) {
                    return Err(LinkedFileError::Stale);
                }
                let route = directory.routes.get(&book.path).ok_or(LinkedFileError::Stale)?;
                if route.document.id != item.expect.id
                    || route.document.folders != *current_parent_rel
                    || route.grants.first().map(String::as_str) != Some(chosen.uri.as_str())
                {
                    return Err(LinkedFileError::Stale);
                }
                let expected_document = linked_doc(route.document.folders.clone(), &item.expect);
                if expected_document.name != route.document.name
                    || !same_linked_metadata(&expected_document, &route.document)
                {
                    return Err(LinkedFileError::Stale);
                }
                let parent = resolve_folder(&*source, &chosen, &root, current_parent_rel).map_err(stale_if_gone)?;
                let children = list_children(&*source, &chosen.uri, &parent.id).map_err(stale_if_gone)?;
                let entry = children
                    .iter()
                    .find(|entry| !entry.folder && entry.id == item.expect.id)
                    .cloned()
                    .ok_or(LinkedFileError::Stale)?;
                if entry.name != item.expect.name
                    || entry.name != item.current_name
                    || entry.name != item.orig_name
                    || !same_document_metadata(&entry, &item.expect)
                {
                    return Err(LinkedFileError::Stale);
                }
                if !entry.capabilities.can_move {
                    return Err(LinkedFileError::Unsupported);
                }
                (
                    current_parent_rel.clone(),
                    parent.id.clone(),
                    entry,
                    resolve_folder(&*source, &chosen, &root, &item.orig_parent_rel).map_err(stale_if_gone)?,
                    MovePlanKind::Book { book_id: book.id.clone(), route_path: book.path.clone() },
                    LinkedFileTarget::Book { id: book.id.clone() },
                    None,
                )
            }
        };
        if item.orig_parent_rel == current_parent_rel {
            return Err(LinkedFileError::AlreadyHere);
        }
        if !parent.caps.can_create_folder {
            return Err(LinkedFileError::Unsupported);
        }
        plans.push(MovePlan {
            chosen: chosen.clone(),
            doc_id: entry.id.clone(),
            parent_rel: current_parent_rel,
            parent_id,
            entry,
            dest_rel: item.orig_parent_rel.clone(),
            dest_id: parent.id,
            kind,
            target,
            restored_folder: restored,
        });
    }
    let mut by_dest: HashMap<String, Vec<&MovePlan>> = HashMap::new();
    for plan in &plans {
        by_dest.entry(plan.dest_id.clone()).or_default().push(plan);
    }
    for (dest_id, group) in &by_dest {
        let list = list_children(&*source, &chosen.uri, dest_id).map_err(stale_if_gone)?;
        let mut names = HashSet::new();
        for plan in group {
            let key = name_key(&plan.entry.name);
            if check_children_name_collision(&list, &key) || !names.insert(key) {
                return Err(LinkedFileError::AlreadyExists);
            }
        }
    }
    check_overlapping_plans(&plans).map_err(|_| LinkedFileError::Stale)?;
    Ok(MovePreflight { directory, index, plans, chosen })
}

/// An Undo that cannot find what it left no longer matches it.
fn stale_if_gone(error: LinkedFileError) -> LinkedFileError {
    if error == LinkedFileError::NotFound { LinkedFileError::Stale } else { error }
}

fn undo_rename(
    discovery: &mut Discovery,
    tree_uri: &str,
    current_rel: Vec<String>,
    expect: &ProviderDocument,
    old_name: &str,
) -> FileOutcome {
    let links = discovery.links.clone();
    let mut directory = match directory_of(&links) {
        Ok(directory) => directory,
        Err(error) => return FileOutcome::error(error),
    };
    let folder = match directory.folders.iter().find(|folder| folder.uri == tree_uri).cloned() {
        Some(folder) => folder,
        None => return FileOutcome::error(LinkedFileError::NotLinked),
    };
    let source = match source_of(&links) {
        Ok(source) => source,
        Err(error) => return FileOutcome::error(error),
    };
    let root = match root_document(&*source, &folder) {
        Ok(root) => root,
        Err(error) => return FileOutcome::error(stale_if_gone(error)),
    };
    let located = match locate_folder(&*source, &folder, &root, &current_rel) {
        Ok(located) => located,
        Err(error) => return FileOutcome::error(stale_if_gone(error)),
    };
    if located.entry.id != expect.id
        || located.entry.name != expect.name
        || current_rel.last().is_none_or(|name| located.entry.name != *name)
        || !same_document_metadata(&located.entry, expect)
    {
        return FileOutcome::error(LinkedFileError::Stale);
    }
    let protected = match chosen_root_ids(&*source, &directory, &folder.uri) {
        Ok(ids) => ids,
        Err(error) => return FileOutcome::error(stale_if_gone(error)),
    };
    if let Err(error) = ensure_not_protected_root(&*source, &folder.uri, &located.entry, &protected) {
        return FileOutcome::error(error);
    }
    if !located.entry.capabilities.can_rename {
        return FileOutcome::error(LinkedFileError::Unsupported);
    }
    let key = name_key(old_name);
    if located.siblings.iter().any(|entry| entry.id != located.entry.id && name_key(&entry.name) == key) {
        return FileOutcome::error(LinkedFileError::AlreadyExists);
    }
    let index = match discovery.worker.current_for_edit() {
        Ok(index) => index,
        Err(error) => return FileOutcome::error(failed(error)),
    };
    let old_rel = current_rel;
    let (done, update, empty_remove, empty_add) = match apply_rename(
        discovery,
        &mut directory,
        &index,
        &*source,
        &folder,
        &located.parent_rel,
        &located.parent_id,
        &located.entry,
        &old_rel,
        old_name,
    ) {
        Ok(value) => value,
        Err(error) => return FileOutcome::error(error),
    };
    if let Err(error) = commit(
        discovery,
        &directory,
        update.incoming,
        update.missing,
        empty_remove.into_iter().collect(),
        empty_add.into_iter().collect(),
        true,
    ) {
        return FileOutcome::error(error);
    }
    let old_display = display_folder(&links, &folder.uri, &old_rel);
    let new_display = display_folder(&links, &folder.uri, &done.new_rel);
    FileOutcome::changed(LinkedFileChange {
        preview: None,
        deleted_ids: Vec::new(),
        edits: vec![LinkedFileEdit {
            target: LinkedFileTarget::Folder { path: old_display.to_string_lossy().into_owned() },
            result: LinkedFileTarget::Folder { path: new_display.to_string_lossy().into_owned() },
        }],
        failures: Vec::new(),
        undo: None,
    })
}

fn undo(discovery: &mut Discovery, recipe: UndoRecipe) -> FileOutcome {
    match recipe {
        UndoRecipe::Rename { tree_uri, current_rel, expect, old_name } => {
            undo_rename(discovery, &tree_uri, current_rel, &expect, &old_name)
        }
        UndoRecipe::Moves { tree_uri, items } => {
            let preflight = match preflight_undo_moves(discovery, &tree_uri, &items) {
                Ok(preflight) => preflight,
                Err(error) => return FileOutcome::error(error),
            };
            execute_move_plans(discovery, preflight, true, None).outcome
        }
    }
}

impl Discovery {
    pub(crate) fn file_action(&mut self, request_id: u64, action: FileAction) -> FileOutcome {
        self.save_read();
        let pending = self.pending_delete.take();
        if let FileAction::PreviewDelete { items } = action {
            return deletion::preview(self, request_id, items).unwrap_or_else(FileOutcome::error);
        }
        if let FileAction::ConfirmDelete { confirmation } = action {
            let Some((_, plan)) = pending.filter(|(id, _)| *id == confirmation) else {
                return FileOutcome::error(LinkedFileError::Stale);
            };
            self.last_file_undo = None;
            return deletion::confirm(self, plan).unwrap_or_else(FileOutcome::error);
        }
        if let FileAction::Undo { action_request_id } = action {
            let matches = self.last_file_undo.as_ref().is_some_and(|(id, _)| *id == action_request_id);
            if !matches {
                return FileOutcome { change: None, error: None };
            }
            let (_, recipe) = self.last_file_undo.take().expect("matched above");
            return undo(self, recipe);
        }
        self.last_file_undo = None;
        match action {
            FileAction::CreateFolder { parent, name } => create_folder(self, &parent, &name),
            FileAction::RenameFolder { folder, name } => rename_folder(self, request_id, &folder, &name),
            FileAction::MoveItems { items, destination } => move_items(self, request_id, &items, &destination),
            FileAction::Undo { .. } | FileAction::PreviewDelete { .. } | FileAction::ConfirmDelete { .. } => {
                unreachable!()
            }
        }
    }
}
