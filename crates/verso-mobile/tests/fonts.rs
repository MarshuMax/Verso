//! Font discovery without opening a book.

use std::sync::Arc;
use std::time::{Duration, Instant};

use verso_mobile::{App, AppConfig, Waker};

struct NoopWaker;

impl Waker for NoopWaker {
    fn wake(&self) {}
}

#[test]
fn available_fonts_loads_the_configured_fonts_before_any_book_opens() {
    let dir = tempfile::tempdir().unwrap();
    let files = dir.path().join("files");
    let config =
        AppConfig { files_dir: files.display().to_string(), cache_dir: dir.path().join("cache").display().to_string() };
    let app = App::new(config, Arc::new(NoopWaker)).unwrap();
    // Android extracts the bundled CSS and fonts before opening the host; do
    // the same here for the two faces this test expects.
    let repo = std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../..");
    let fonts = files.join("verso/fonts");
    std::fs::create_dir_all(&fonts).unwrap();
    std::fs::copy(repo.join("assets/fonts/Literata-Regular.ttf"), fonts.join("Literata-Regular.ttf")).unwrap();
    std::fs::copy(
        repo.join("mobile/androidApp/src/main/assets/engine/fonts/Lora-Regular.ttf"),
        fonts.join("Lora-Regular.ttf"),
    )
    .unwrap();
    std::fs::create_dir_all(files.join("verso/cre/hyph")).unwrap();

    let deadline = Instant::now() + Duration::from_secs(20);
    let names = loop {
        let names = app.available_fonts().unwrap();
        if !names.is_empty() {
            break names;
        }
        assert!(Instant::now() < deadline, "fonts did not register before timeout");
        std::thread::sleep(Duration::from_millis(5));
    };
    assert!(names.iter().any(|name| name == "Lora"), "{names:?}");
    assert!(names.iter().any(|name| name == "Literata"), "{names:?}");
    assert!(names.windows(2).all(|pair| pair[0] <= pair[1]), "sorted: {names:?}");
}
