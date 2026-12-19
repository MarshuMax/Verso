//! Persisted grants and identity across app and library worker lifetimes.
use super::*;
use crate::library::tests::{TestWaker, test_app, wait_event};
use crate::{App, AppConfig, Library, LibraryEvent, MobileError};
use std::os::fd::IntoRawFd;
use std::sync::atomic::{AtomicUsize, Ordering};

#[derive(Default)]
struct Provider {
    revoked: Mutex<HashSet<String>>,
    opens: AtomicUsize,
    replacement: std::sync::atomic::AtomicBool,
}

fn fixture(name: &str) -> PathBuf {
    Path::new(env!("CARGO_MANIFEST_DIR")).join("../verso/tests/fixtures").join(name)
}
impl BookSource for Provider {
    fn open_book(&self, tree: String, id: String) -> i32 {
        self.opens.fetch_add(1, Ordering::SeqCst);
        if self.revoked.lock_unpoisoned().contains(&tree) {
            return -libc::EACCES;
        }
        let name = if id == "moved" && self.replacement.load(Ordering::SeqCst) { "images.epub" } else { "reader.epub" };
        File::open(fixture(name)).unwrap().into_raw_fd()
    }
}

fn doc(id: &str, name: &str) -> LinkedDocument {
    LinkedDocument {
        id: id.into(),
        folders: vec!["現代".into()],
        name: name.into(),
        size: Some(fixture("reader.epub").metadata().unwrap().len()),
        modified_ms: Some(500),
    }
}
fn listing(root: &str, documents: Vec<LinkedDocument>) -> LinkedListing {
    LinkedListing {
        folder: LinkedFolder {
            uri: format!("content://books/tree/{root}"),
            authority: "books".into(),
            label: root.into(),
        },
        complete: true,
        documents,
    }
}
fn update(library: &Library, listings: Vec<LinkedListing>) -> Vec<Book> {
    let request = library.reconcile_links(listings).unwrap();
    let events = wait_event(
        library,
        |event| matches!(event, LibraryEvent::Linked { request_id, .. } | LibraryEvent::ImportFailed { request_id, .. } if *request_id == request),
    );
    let index = library.worker().current();
    events
        .into_iter()
        .find_map(|event| match event {
            LibraryEvent::Linked { request_id, books } if request_id == request => Some(
                books.into_iter().map(|item| index.books.iter().find(|b| b.id == item.id).unwrap().clone()).collect(),
            ),
            LibraryEvent::ImportFailed { error, .. } => panic!("{error}"),
            _ => None,
        })
        .unwrap()
}

#[test]
fn overlapping_grants_reconnect_and_legacy_deletes_leave_managed_and_linked_books_intact() {
    let (dir, app) = test_app(TestWaker::new());
    let managed = dir.path().join("files/books/reader.epub");
    std::fs::copy(fixture("reader.epub"), &managed).unwrap();
    let provider = Arc::new(Provider::default());
    let library = app.library().unwrap();
    wait_event(&library, |e| matches!(e,LibraryEvent::Snapshot{snapshot} if snapshot.books.len()==1));
    let original = library.worker().current().books[0].id.clone();
    app.set_book_source(Some(provider.clone())).unwrap();
    let document = doc("opaque/42", "reader.epub");
    let roots = vec![listing("parent", vec![document.clone()]), listing("child", vec![document.clone()])];
    let added = update(&library, roots.clone());
    assert_eq!(added.len(), 1);
    let linked = &added[0];
    assert_ne!(linked.id, original);
    assert!(matches!(library.delete(vec![original.clone(), linked.id.clone()]), Err(MobileError::InvalidInput { .. })));
    assert!(matches!(
        library.delete_folder(linked.path.parent().unwrap().display().to_string()),
        Err(MobileError::InvalidInput { .. })
    ));
    assert!(managed.is_file());
    provider.revoked.lock_unpoisoned().insert(roots[0].folder.uri.clone());
    assert!(source::open(&linked.path).is_ok());
    provider.revoked.lock_unpoisoned().insert(roots[1].folder.uri.clone());
    let partial = roots
        .iter()
        .cloned()
        .map(|mut listing| {
            listing.documents.clear();
            listing.complete = false;
            listing
        })
        .collect();
    update(&library, partial);
    assert_eq!(source::open(&linked.path).err().unwrap().kind(), io::ErrorKind::PermissionDenied);
    drop(library);
    drop(app);
    assert!(source::open(&linked.path).is_err());
    let app = App::new(
        AppConfig {
            files_dir: dir.path().join("files").display().to_string(),
            cache_dir: dir.path().join("cache").display().to_string(),
        },
        TestWaker::new(),
    )
    .unwrap();
    provider.revoked.lock_unpoisoned().clear();
    app.set_book_source(Some(provider.clone())).unwrap();
    let library = app.library().unwrap();
    wait_event(
        &library,
        |e| matches!(e, LibraryEvent::Snapshot { snapshot } if !snapshot.partial && snapshot.books.len()==2),
    );
    assert!(source::open(&linked.path).is_ok());
    assert_eq!(library.linked_folders().unwrap().len(), 2);
    let current = library.worker().current();
    for id in [&original, &linked.id] {
        assert!(current.books.iter().any(|b| b.available && &b.id == id));
    }
    let before = provider.opens.load(Ordering::SeqCst);
    assert_eq!(update(&library, roots)[0].id, linked.id);
    assert_eq!(provider.opens.load(Ordering::SeqCst), before);
}

#[test]
fn same_name_and_content_stay_distinct_while_moves_keep_both_ids_and_replacements_get_new_ones() {
    let (_dir, app) = test_app(TestWaker::new());
    let provider = Arc::new(Provider::default());
    app.set_book_source(Some(provider.clone())).unwrap();
    let library = app.library().unwrap();
    let first = update(&library, vec![listing("a", vec![doc("first", "before.epub")])]).remove(0);
    let moved = update(&library, vec![listing("b", vec![doc("moved", "after.epub")]), listing("a", vec![])]).remove(0);
    assert_eq!((&first.id, &first.annotation_id), (&moved.id, &moved.annotation_id));
    let mut duplicate = listing("b", vec![doc("moved", "after.epub"), doc("second", "after.epub")]);
    let copies = update(&library, vec![duplicate.clone()]);
    assert_eq!(copies[0].path.file_name(), copies[1].path.file_name());
    assert_ne!(copies[0].path, copies[1].path);
    assert_ne!(copies[0].id, copies[1].id);
    assert_ne!(copies[0].annotation_id, copies[1].annotation_id);
    assert_eq!(copies[0].fingerprint, copies[1].fingerprint);
    duplicate.documents[0].name = "renamed.epub".into();
    let renamed = update(&library, vec![duplicate.clone()]);
    assert_eq!(renamed[0].id, first.id);
    provider.replacement.store(true, Ordering::SeqCst);
    duplicate.documents[0].modified_ms = None;
    duplicate.documents[0].size = None;
    let replaced = update(&library, vec![duplicate]);
    assert_ne!(replaced[0].id, first.id);
    assert_ne!(replaced[0].annotation_id, first.annotation_id);
    assert_eq!(replaced[1].id, copies[1].id);
    assert_eq!(replaced[0].stamp.size, fixture("images.epub").metadata().unwrap().len());
    assert!(!library.worker().current().books.iter().find(|b| b.id == first.id).unwrap().available);
}

#[test]
fn interrupted_rename_with_a_duplicate_recovers_from_the_older_library_index() {
    let (dir, app) = test_app(TestWaker::new());
    let provider = Arc::new(Provider::default());
    app.set_book_source(Some(provider.clone())).unwrap();
    let library = app.library().unwrap();
    let mut root = listing("a", vec![doc("1", "one.epub"), doc("2", "two.epub")]);
    let before = update(&library, vec![root.clone()]);
    let data = app.paths.data.clone();
    let old_index = std::fs::read(data.join("library.json")).unwrap();
    root.documents[0].name = "new.epub".into();
    update(&library, vec![root.clone()]);
    drop(library);
    drop(app);

    // Simulate process death immediately after linked.json reached disk.
    verso_core::store::atomic_bytes(&data.join("library.json"), &old_index).unwrap();
    let app = App::new(
        AppConfig {
            files_dir: dir.path().join("files").display().to_string(),
            cache_dir: dir.path().join("cache").display().to_string(),
        },
        TestWaker::new(),
    )
    .unwrap();
    app.set_book_source(Some(provider)).unwrap();
    let library = app.library().unwrap();
    let after = update(&library, vec![root]);
    for (old, new) in before.iter().zip(&after) {
        assert_eq!((&old.id, &old.annotation_id), (&new.id, &new.annotation_id));
    }
    assert_eq!(library.worker().current().books.len(), 2);
}
