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
    let link = |name: &str| {
        let request = library
            .reconcile_links(vec![LinkedListing {
                folder: LinkedFolder {
                    uri: "content://test/tree/root".into(),
                    authority: "test".into(),
                    label: "Shelf".into(),
                },
                complete: false,
                documents: vec![LinkedDocument {
                    id: name.into(),
                    folders: vec!["Novels".into()],
                    name: name.into(),
                    size: None,
                    modified_ms: None,
                }],
            }])
            .unwrap();
        let events = wait_event(
            &library,
            |event| matches!(event, LibraryEvent::Linked { request_id, .. } if *request_id == request),
        );
        events.into_iter().find_map(|event| match event {
            LibraryEvent::Linked { books, .. } => books.first().map(|book| book.id.clone()),
            _ => None,
        })
    };
    for name in ["reader.epub", "text.pdf"] {
        let id = link(name).unwrap();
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
        wait(&session, |event| matches!(event, ReaderEvent::OpenFailed { reason: ReaderFailure::Missing, .. }));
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
