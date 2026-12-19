//! Reading linked books: the originals stay where they are, and a descriptor
//! is all the reader has.

use std::fs::File;
use std::os::fd::IntoRawFd;
use std::path::PathBuf;

use super::tests::{Shelf, closed, flushed, laid_out, present, wait};
use super::*;
use crate::library::LibraryEvent;
use crate::library::tests::wait_event;
use crate::source::{BookSource, LinkedDocument, LinkedFolder, LinkedListing};

#[derive(Default)]
struct Folder {
    dir: PathBuf,
    asked: AtomicU64,
    revoked: AtomicBool,
    /// Hangs opens until it is cleared.
    slow: AtomicBool,
}

impl Folder {
    fn original(&self, path: &str) -> PathBuf {
        self.dir.join(path.rsplit('/').next().unwrap())
    }
}

impl BookSource for Folder {
    fn open_book(&self, _uri: String, path: String) -> i32 {
        self.asked.fetch_add(1, Ordering::SeqCst);
        while self.slow.load(Ordering::SeqCst) {
            std::thread::sleep(std::time::Duration::from_millis(5));
        }
        if self.revoked.load(Ordering::SeqCst) {
            return -libc::EACCES;
        }
        File::open(self.original(&path)).map_or(-libc::ENOENT, IntoRawFd::into_raw_fd)
    }

    fn modified_ms(&self, _uri: String, _path: String) -> Option<u64> {
        None
    }
}

/// Lists the file `id` under `name`, and returns its book's id.
fn link(library: &crate::Library, id: &str, name: &str, mime: Option<&str>) -> String {
    let request = library
        .reconcile_links(
            vec![LinkedListing {
                folder: LinkedFolder {
                    uri: "content://test/tree/root".into(),
                    authority: "test".into(),
                    label: "Shelf".into(),
                },
                complete: false,
                documents: vec![LinkedDocument {
                    id: id.into(),
                    folders: vec!["Novels".into()],
                    name: name.into(),
                    size: None,
                    modified_ms: None,
                    mime_type: mime.map(str::to_owned),
                }],
            }],
            false,
        )
        .unwrap();
    let events = wait_event(library, |event| match event {
        LibraryEvent::Linked { request_id, .. } | LibraryEvent::ImportFailed { request_id, .. } => {
            *request_id == request
        }
        _ => false,
    });
    let book = events.into_iter().find_map(|event| match event {
        LibraryEvent::Linked { books, .. } => books.first().map(|book| book.id.clone()),
        LibraryEvent::ImportFailed { error, .. } => panic!("{name}: {error}"),
        _ => None,
    });
    book.unwrap()
}

#[test]
fn a_linked_book_is_read_marked_and_reopened_through_its_provider() {
    let shelf = Shelf::new(&[]);
    let dir = tempfile::tempdir().unwrap();
    let fixtures = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../verso/tests/fixtures");
    for name in ["reader.epub", "text.pdf"] {
        std::fs::copy(fixtures.join(name), dir.path().join(name)).unwrap();
    }
    let folder = Arc::new(Folder { dir: dir.path().to_owned(), ..Default::default() });
    shelf.app.set_book_source(Some(folder.clone())).unwrap();
    let library = shelf.app.library().unwrap();
    for name in ["reader.epub", "text.pdf"] {
        let id = link(&library, name, name, None);
        let open = || shelf.app.open_reader(id.clone(), tests::SCREEN).unwrap();
        folder.asked.store(0, Ordering::SeqCst);
        let session = open();
        let (_, first) = laid_out(&session);
        assert!(present(&session, &first));
        // Access goes while the book is open: turning and laying it out
        // again still work, on the one descriptor.
        folder.revoked.store(true, Ordering::SeqCst);
        assert!(session.go_to_page(2).unwrap());
        let events = wait(&session, |event| matches!(event, ReaderEvent::Page { page } if page.page == 2));
        let page = events.iter().rev().find_map(|event| match event {
            ReaderEvent::Page { page } if page.page == 2 => Some(page.clone()),
            _ => None,
        });
        assert!(present(&session, &page.unwrap()));
        session.resize(ReaderScreen { width: 500, ..tests::SCREEN }).unwrap();
        let (_, page) = laid_out(&session);
        assert!(present(&session, &page));
        wait_ready(&session);
        assert!(matches!(session.toggle_bookmark(None, false).unwrap(), BookmarkToggle::Requested));
        wait(
            &session,
            |event| matches!(event, ReaderEvent::Annotations { annotations } if annotations.items.len() == 1),
        );
        assert!(flushed(&session));
        session.close_book().unwrap();
        assert!(closed(&session).contains(&ReaderEvent::Closed { saved: true }));
        assert_eq!(folder.asked.load(Ordering::SeqCst), 1, "{name}");

        // Withdrawn access says so and leaves the saved state alone.
        let session = open();
        wait(&session, |event| matches!(event, ReaderEvent::OpenFailed { reason: ReaderFailure::LinkedAccess, .. }));
        closed(&session);
        // A provider that hangs doesn't hold the next book up.
        folder.revoked.store(false, Ordering::SeqCst);
        folder.slow.store(true, Ordering::SeqCst);
        let session = open();
        session.close_book().unwrap();
        closed(&session);
        folder.slow.store(false, Ordering::SeqCst);

        let session = open();
        let (_, page) = laid_out(&session);
        assert!(page.page > 0, "{name}: at the saved place");
        wait_ready(&session);
        assert_eq!(session.annotations().unwrap().items.len(), 1);
        session.close_book().unwrap();
        closed(&session);
        assert!(std::fs::read(dir.path().join(name)).unwrap() == std::fs::read(fixtures.join(name)).unwrap());
    }
    assert!(std::fs::read_dir(shelf.dir.path().join("files/books")).unwrap().next().is_none(), "nothing copied");
    shelf.app.set_book_source(None).unwrap();
}

fn wait_ready(session: &ReaderSession) {
    for _ in 0..4000 {
        session.drain().unwrap();
        let annotations = session.annotations().unwrap();
        if annotations.ready && !annotations.resolving {
            return;
        }
        std::thread::sleep(std::time::Duration::from_millis(5));
    }
    panic!("annotations never loaded");
}

#[test]
fn every_linked_format_reopens_at_its_place_after_a_restart_without_a_listing() {
    let mut shelf = Shelf::new(&[]);
    let dir = tempfile::tempdir().unwrap();
    let fixtures = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../verso/tests/fixtures");
    let folder = Arc::new(Folder { dir: dir.path().canonicalize().unwrap(), ..Default::default() });
    let files = [
        ("russian.txt", "russian.txt", None),
        ("prose.markdown", "prose.markdown", None),
        ("tale.fb2", "tale.fb2", None),
        ("tale.fbz", "tale.fbz", None),
        ("comic.cbz", "comic.cbz", None),
        ("comic.cbt", "comic.cbt", None),
        // No extension: the provider's type names the format.
        ("reader.epub", "Vol. 2", Some("application/epub+zip")),
        ("text.pdf", "Paper", Some("application/pdf")),
    ];
    shelf.app.set_book_source(Some(folder.clone())).unwrap();
    let library = shelf.app.library().unwrap();
    let mut read = Vec::new();
    for (id, name, mime) in files {
        std::fs::copy(fixtures.join(id), dir.path().join(id)).unwrap();
        let book = link(&library, id, name, mime);
        let session = shelf.app.open_reader(book.clone(), tests::SCREEN).unwrap();
        let (layout, mut page) = laid_out(&session);
        assert!(present(&session, &page));
        if layout.pages > 1 {
            assert!(session.go_to_page(1).unwrap());
            let events = wait(&session, |event| matches!(event, ReaderEvent::Page { page } if page.page == 1));
            page = events
                .into_iter()
                .rev()
                .find_map(|event| match event {
                    ReaderEvent::Page { page } if page.page == 1 => Some(page),
                    _ => None,
                })
                .unwrap();
            assert!(present(&session, &page));
        }
        wait_ready(&session);
        assert!(matches!(session.toggle_bookmark(None, false).unwrap(), BookmarkToggle::Requested), "{name}");
        wait(
            &session,
            |event| matches!(event, ReaderEvent::Annotations { annotations } if annotations.items.len() == 1),
        );
        session.close_book().unwrap();
        closed(&session);
        read.push((id, book, page.page));
    }
    assert!(read.iter().filter(|(.., page)| *page == 1).count() > 3, "places worth keeping");
    released(&folder.dir);

    drop(library);
    let config = crate::AppConfig {
        files_dir: shelf.dir.path().join("files").display().to_string(),
        cache_dir: shelf.dir.path().join("cache").display().to_string(),
    };
    let engine = shelf.app.book_thread.lock_unpoisoned().clone();
    shelf.app.set_book_source(None).unwrap();
    shelf.app = crate::App::new(config, crate::library::tests::TestWaker::new()).unwrap();
    *shelf.app.book_thread.lock_unpoisoned() = engine;
    shelf.app.set_book_source(Some(folder.clone())).unwrap();
    let library = shelf.app.library().unwrap();
    wait_event(
        &library,
        |event| matches!(event, LibraryEvent::Snapshot { snapshot } if snapshot.books.len() == files.len()),
    );
    for (id, book, at) in &read {
        let session = shelf.app.open_reader(book.clone(), tests::SCREEN).unwrap();
        let (_, page) = laid_out(&session);
        assert_eq!(page.page, *at, "{id}");
        wait_ready(&session);
        assert_eq!(session.annotations().unwrap().items.len(), 1, "{id}");
        session.close_book().unwrap();
        closed(&session);
    }
    released(&folder.dir);

    // Other bytes than the ones added, then none: neither is the book's end.
    let (id, book, _) = &read[0];
    let fails = |reason| {
        let session = shelf.app.open_reader(book.clone(), tests::SCREEN).unwrap();
        wait(&session, |event| matches!(event, ReaderEvent::OpenFailed { reason: r, .. } if *r == reason));
        closed(&session);
    };
    let original = dir.path().join(id);
    std::fs::write(&original, "Another text").unwrap();
    fails(ReaderFailure::LinkedChanged);
    std::fs::remove_file(&original).unwrap();
    fails(ReaderFailure::LinkedMissing);
    shelf.app.set_book_source(None).unwrap();
    assert!(shelf.app.store.book_state_to_edit(book).unwrap().is_some(), "its saved state is left alone");
}

/// Waits for the last descriptor below `dir` to close: the book thread lets
/// go of its own just after the session does.
fn released(dir: &std::path::Path) {
    for _ in 0..4000 {
        let open = std::fs::read_dir("/proc/self/fd").unwrap().flatten();
        if !open.into_iter().any(|fd| std::fs::read_link(fd.path()).is_ok_and(|to| to.starts_with(dir))) {
            return;
        }
        std::thread::sleep(std::time::Duration::from_millis(5));
    }
    panic!("a descriptor stayed open");
}
