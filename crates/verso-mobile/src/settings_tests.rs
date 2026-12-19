use std::sync::Arc;

use verso_core::paths::CorePaths;

use crate::settings::{SavedSettings, Theme};

fn phone_test_paths(root: &std::path::Path) -> Arc<CorePaths> {
    let config = crate::app::AppConfig {
        files_dir: root.join("files").display().to_string(),
        cache_dir: root.join("cache").display().to_string(),
    };
    crate::app::phone_paths(&config).unwrap()
}

#[test]
fn phone_settings_round_trip_and_unknown_key_survives() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    for path in [&paths.data, &paths.cache] {
        std::fs::create_dir_all(path).unwrap();
    }
    assert_eq!(SavedSettings::load(paths.clone()).get().typography.font, "Lora");
    let path = paths.data.join("settings.json");
    std::fs::write(
        &path,
        r#"{
            "typography": {"font": "Literata", "size_pt": 13.0, "line_spacing": 140},
            "page_layout": {"margins": {"sides": 4, "top": 3, "bottom": 3}},
            "tap_zones": "mirrored",
            "theme": "sepia",
            "language": "en",
            "progress_sync": {"on": true, "send_every": 15, "username": "alice", "address": "https://example.test"},
            "future_key": {"nested": [1, 2, 3]}
        }"#,
    )
    .unwrap();
    let saved = SavedSettings::load(paths.clone());
    let loaded = saved.get();
    assert_eq!(loaded.theme, Theme::Sepia);
    assert_eq!(loaded.typography.font, "Literata");
    assert_eq!(loaded.tap_zones, verso_core::reader::TapZones::Mirrored);
    assert_eq!(loaded.language, "en");
    assert_eq!(loaded.typography.size_pt, 13.0);
    assert_eq!(loaded.page_layout.margins.sides, 4);
    assert!(loaded.progress_sync.on);
    assert_eq!(loaded.progress_sync.send_every, 15);
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!({"nested": [1, 2, 3]})), "unknown key is read");

    saved
        .update(|file| {
            file.theme = Theme::Dark;
            file.language = "unknown-language".into();
            file.typography.size_pt = 15.0;
            file.progress_sync.readest.username = "me@example.test".into();
        })
        .unwrap();
    let updated = saved.get();
    assert_eq!(updated.theme, Theme::Dark);
    assert_eq!(updated.language, "en", "unknown languages normalize to English");
    assert_eq!(updated.typography.size_pt, 15.0);
    assert_eq!(updated.progress_sync.readest.username, "me@example.test");
    assert_eq!(updated.extra.get("future_key"), Some(&serde_json::json!({"nested": [1, 2, 3]})));

    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert_eq!(raw["future_key"], serde_json::json!({"nested": [1, 2, 3]}));
    assert_eq!(raw["progress_sync"]["on"], true);
    assert_eq!(raw["progress_sync"]["readest"]["username"], "me@example.test");
    assert_eq!(raw["theme"], "dark");

    let reloaded = SavedSettings::load(paths).get();
    assert_eq!(reloaded, updated, "round-trip keeps every field and unknown key");
}

#[test]
fn invalid_settings_field_only_resets_that_field_and_keeps_unknown_keys() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let path = paths.data.join("settings.json");
    std::fs::write(&path, r#"{"theme":"purple","language":"en","future_key":7,"page_layout":{"margins":{"sides":5}}}"#)
        .unwrap();
    let saved = SavedSettings::load(paths);
    let loaded = saved.get();
    assert_eq!(loaded.theme, Theme::Light, "unknown theme resets to default");
    assert_eq!(loaded.language, "en");
    assert_eq!(loaded.page_layout.margins.sides, 5);
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!(7)));
}
