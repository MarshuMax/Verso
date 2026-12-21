use std::sync::Arc;

use verso_core::paths::CorePaths;

use crate::settings::{
    AppearanceMode, AppearancePalette, CollectionPreviews, PageNumberSource, ProgressScope, Rotation, SavedSettings,
    TapZone, Theme,
};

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
    assert_eq!(loaded.tap_zones, TapZone::Mirrored);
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
    assert_eq!(updated.theme_dark, Theme::Sepia, "changing light paper keeps dark paper independent");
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
    std::fs::write(
        &path,
        r#"{"theme":"purple","theme_dark":"black","language":"en","future_key":7,"page_layout":{"margins":{"sides":5}}}"#,
    )
    .unwrap();
    let loaded = SavedSettings::load(paths.clone()).get();
    assert_eq!(loaded.theme, Theme::Light, "unknown theme resets to default");
    assert_eq!(loaded.theme_dark, Theme::Black, "valid theme_dark survives invalid theme");
    assert_eq!(loaded.language, "en");
    assert_eq!(loaded.page_layout.margins.sides, 5);
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!(7)));
    assert_eq!(loaded.app_palette, AppearancePalette::Modern);
    assert_eq!(loaded.app_mode, AppearanceMode::System);

    std::fs::write(&path, r#"{"theme":"sepia","theme_dark":"purple","language":"en"}"#).unwrap();
    let loaded = SavedSettings::load(paths.clone()).get();
    assert_eq!(loaded.theme, Theme::Sepia, "valid theme survives invalid theme_dark");
    assert_eq!(loaded.theme_dark, Theme::Dark, "unknown theme_dark resets to its default");

    std::fs::write(&path, r#"{"theme":"purple","language":"en"}"#).unwrap();
    let loaded = SavedSettings::load(paths.clone()).get();
    assert_eq!(loaded.theme, Theme::Light, "unknown theme resets to default");
    assert_eq!(loaded.theme_dark, Theme::Dark, "missing theme_dark keeps its default when theme was invalid");

    std::fs::write(
        &path,
        r#"{"theme":"solarized_light","theme_dark":"future_dark","app_palette":"future_palette","language":"en","future_key":11}"#,
    )
    .unwrap();
    let saved = SavedSettings::load(paths.clone());
    let loaded = saved.get();
    assert_eq!(loaded.theme, Theme::SolarizedLight, "a valid new theme survives unknown values");
    assert_eq!(loaded.theme_dark, Theme::Dark, "unknown theme_dark resets to its default");
    assert_eq!(loaded.app_palette, AppearancePalette::Modern, "unknown app palette resets to its default");
    assert_eq!(loaded.language, "en", "other fields stay");
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!(11)), "unknown keys stay");
    saved.update(|file| file.theme_dark = Theme::CatppuccinMocha).unwrap();
    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert_eq!(raw["theme"], "solarized_light");
    assert_eq!(raw["theme_dark"], "catppuccin_mocha");
    assert_eq!(raw["app_palette"], "modern", "the reset field is saved as its default");
    assert_eq!(raw["future_key"], 11);
}

#[test]
fn new_theme_and_palette_variants_round_trip_with_snake_case_names() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let saved = SavedSettings::load(paths.clone());
    for (theme, name) in [
        (Theme::SolarizedLight, "solarized_light"),
        (Theme::SolarizedDark, "solarized_dark"),
        (Theme::GruvboxLight, "gruvbox_light"),
        (Theme::GruvboxDark, "gruvbox_dark"),
        (Theme::NordLight, "nord_light"),
        (Theme::Nord, "nord"),
        (Theme::DraculaAlucard, "dracula_alucard"),
        (Theme::Dracula, "dracula"),
        (Theme::CatppuccinLatte, "catppuccin_latte"),
        (Theme::CatppuccinMocha, "catppuccin_mocha"),
    ] {
        saved
            .update(|file| {
                file.theme = theme;
                file.theme_dark = theme;
            })
            .unwrap();
        let raw: serde_json::Value =
            serde_json::from_slice(&std::fs::read(paths.data.join("settings.json")).unwrap()).unwrap();
        assert_eq!(raw["theme"], name);
        assert_eq!(raw["theme_dark"], name);
        let reloaded = SavedSettings::load(paths.clone()).get();
        assert_eq!(reloaded.theme, theme);
        assert_eq!(reloaded.theme_dark, theme);
    }
    for (palette, name) in [
        (AppearancePalette::Solarized, "solarized"),
        (AppearancePalette::Gruvbox, "gruvbox"),
        (AppearancePalette::Nord, "nord"),
        (AppearancePalette::Dracula, "dracula"),
        (AppearancePalette::Catppuccin, "catppuccin"),
    ] {
        saved.update(|file| file.app_palette = palette).unwrap();
        let raw: serde_json::Value =
            serde_json::from_slice(&std::fs::read(paths.data.join("settings.json")).unwrap()).unwrap();
        assert_eq!(raw["app_palette"], name);
        assert_eq!(SavedSettings::load(paths.clone()).get().app_palette, palette);
    }
}

#[test]
fn legacy_reversed_tap_zones_load_as_left_handed_and_swipe_only_round_trips() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let path = paths.data.join("settings.json");
    std::fs::write(&path, r#"{"language":"en","tap_zones":"reversed"}"#).unwrap();
    let saved = SavedSettings::load(paths.clone());
    assert_eq!(saved.get().tap_zones, TapZone::Mirrored, "old Reversed files load as Left-handed");
    saved.update(|file| file.tap_zones = TapZone::SwipeOnly).unwrap();
    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert_eq!(raw["tap_zones"], "swipe_only");
    assert_eq!(SavedSettings::load(paths).get().tap_zones, TapZone::SwipeOnly);
}

#[test]
fn old_settings_files_keep_their_values_and_gain_defaulted_appearance() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let path = paths.data.join("settings.json");
    // A file written before appearance and language choices existed.
    std::fs::write(
        &path,
        r#"{
            "typography": {"font": "Literata", "size_pt": 17.0},
            "page_layout": {"margins": {"sides": 7}},
            "theme": "sepia",
            "language": "en",
            "progress_sync": {"on": true, "username": "alice"},
            "future_key": [1, 2, 3]
        }"#,
    )
    .unwrap();
    let saved = SavedSettings::load(paths.clone());
    let loaded = saved.get();
    assert_eq!(loaded.typography.font, "Literata");
    assert_eq!(loaded.typography.size_pt, 17.0);
    assert_eq!(loaded.page_layout.margins.sides, 7);
    assert_eq!(loaded.theme, Theme::Sepia, "reading paper is kept");
    assert_eq!(loaded.theme_dark, Theme::Sepia, "existing reading paper is copied to dark mode");
    assert_eq!(loaded.language, "en", "an explicit saved language is kept");
    assert!(loaded.progress_sync.on);
    assert_eq!(loaded.progress_sync.username, "alice");
    assert_eq!(loaded.app_palette, AppearancePalette::Modern);
    assert_eq!(loaded.app_mode, AppearanceMode::System);
    assert!(!loaded.first_launch_done, "a file from before this key leaves the choice to the library check");
    assert!(loaded.show_reading_stats, "older files show the Home statistics card");
    assert_eq!(loaded.collection_previews, CollectionPreviews::Mosaics);
    assert!(loaded.series_badges && loaded.format_badges, "older files show Library badges");
    assert!(
        loaded.bookmark_corner && loaded.page_animation,
        "older files default bookmark corner and page animation on"
    );
    assert_eq!(loaded.rotation, Rotation::FollowPhone, "older files follow the phone");
    assert!(loaded.keep_screen_on, "older files keep the screen on while reading");
    assert!(!loaded.volume_buttons, "older files leave volume keys to the system");
    assert!(!loaded.hide_notes && !loaded.skip_hidden, "older files count everything and don't skip");
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!([1, 2, 3])));

    // Saving an unrelated edit doesn't rewrite the old values.
    saved.update(|file| file.theme = Theme::Dark).unwrap();
    let updated = saved.get();
    assert_eq!(updated.typography.font, "Literata");
    assert_eq!(updated.language, "en");
    assert_eq!(updated.extra.get("future_key"), Some(&serde_json::json!([1, 2, 3])));
    assert_eq!(updated.app_palette, AppearancePalette::Modern);
    assert_eq!(updated.app_mode, AppearanceMode::System);
    assert_eq!(updated.theme, Theme::Dark);
    assert_eq!(updated.theme_dark, Theme::Sepia, "changing light paper keeps dark paper independent");
}

#[test]
fn appearance_settings_round_trip_and_language_choices_normalize() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let fresh = SavedSettings::load(paths.clone()).get();
    assert_eq!(fresh.language, "phone", "new installs follow the phone by default");
    assert_eq!(fresh.app_palette, AppearancePalette::Modern);
    assert_eq!(fresh.app_mode, AppearanceMode::System);
    assert_eq!(fresh.theme, Theme::Light, "reading paper is independent");
    assert_eq!(fresh.theme_dark, Theme::Dark, "new installs follow dark mode with dark paper");

    let saved = SavedSettings::load(paths.clone());
    saved
        .update(|file| {
            file.app_palette = AppearancePalette::Warm;
            file.app_mode = AppearanceMode::Black;
            file.language = "PHONE".into();
            file.first_launch_done = true;
        })
        .unwrap();
    let updated = saved.get();
    assert_eq!(updated.app_palette, AppearancePalette::Warm);
    assert_eq!(updated.app_mode, AppearanceMode::Black);
    assert_eq!(updated.language, "phone");
    assert_eq!(updated.theme, Theme::Light);
    assert!(updated.first_launch_done);
    let raw: serde_json::Value =
        serde_json::from_slice(&std::fs::read(paths.data.join("settings.json")).unwrap()).unwrap();
    assert_eq!(raw["app_palette"], "warm");
    assert_eq!(raw["app_mode"], "black");
    assert_eq!(raw["language"], "phone");
    assert_eq!(raw["theme"], "light");
    assert_eq!(raw["theme_dark"], "dark");
    assert_eq!(raw["first_launch_done"], true);
    let reloaded = SavedSettings::load(paths).get();
    assert_eq!(reloaded, updated);
}

#[test]
fn library_preview_and_badge_settings_round_trip() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let saved = SavedSettings::load(paths.clone());
    let default = saved.get();
    assert_eq!(default.collection_previews, CollectionPreviews::Mosaics);
    assert!(default.series_badges && default.format_badges);
    assert!(default.bookmark_corner && default.page_animation);

    saved
        .update(|file| {
            file.collection_previews = CollectionPreviews::Stacks;
            file.series_badges = false;
            file.format_badges = false;
            file.bookmark_corner = false;
            file.page_animation = false;
        })
        .unwrap();
    let updated = saved.get();
    assert_eq!(updated.collection_previews, CollectionPreviews::Stacks);
    assert!(!updated.series_badges && !updated.format_badges);
    assert!(!updated.bookmark_corner && !updated.page_animation);
    let raw: serde_json::Value =
        serde_json::from_slice(&std::fs::read(paths.data.join("settings.json")).unwrap()).unwrap();
    assert_eq!(raw["collection_previews"], "stacks");
    assert_eq!(raw["series_badges"], false);
    assert_eq!(raw["format_badges"], false);
    assert_eq!(raw["bookmark_corner"], false);
    assert_eq!(raw["page_animation"], false);
    assert_eq!(SavedSettings::load(paths).get(), updated);
}

#[test]
fn screen_settings_round_trip_and_unknown_rotation_resets_only_itself() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let saved = SavedSettings::load(paths.clone());
    let fresh = saved.get();
    assert_eq!(fresh.rotation, Rotation::FollowPhone);
    assert!(fresh.keep_screen_on, "new installs keep the screen on while reading");
    assert!(!fresh.volume_buttons, "new installs leave volume keys to the system");

    saved
        .update(|file| {
            file.rotation = Rotation::Landscape;
            file.keep_screen_on = false;
            file.volume_buttons = true;
        })
        .unwrap();
    let updated = saved.get();
    assert_eq!(updated.rotation, Rotation::Landscape);
    assert!(!updated.keep_screen_on);
    assert!(updated.volume_buttons);
    let raw: serde_json::Value =
        serde_json::from_slice(&std::fs::read(paths.data.join("settings.json")).unwrap()).unwrap();
    assert_eq!(raw["rotation"], "landscape");
    assert_eq!(raw["keep_screen_on"], false);
    assert_eq!(raw["volume_buttons"], true);
    assert_eq!(SavedSettings::load(paths.clone()).get(), updated);

    let path = paths.data.join("settings.json");
    std::fs::write(
        &path,
        r#"{"rotation":"sideways","keep_screen_on":false,"volume_buttons":true,"future_key":"kept"}"#,
    )
    .unwrap();
    let damaged = SavedSettings::load(paths.clone());
    let loaded = damaged.get();
    assert_eq!(loaded.rotation, Rotation::FollowPhone, "unknown rotation resets to follow phone");
    assert!(!loaded.keep_screen_on, "valid keep screen on survives");
    assert!(loaded.volume_buttons, "valid volume buttons survives");
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!("kept")));
    damaged.update(|file| file.rotation = Rotation::Portrait).unwrap();
    let fixed = damaged.get();
    assert_eq!(fixed.rotation, Rotation::Portrait);
    assert!(!fixed.keep_screen_on);
    assert!(fixed.volume_buttons);
    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert_eq!(raw["rotation"], "portrait");
    assert_eq!(raw["future_key"], "kept");
    assert!(raw.get("rotation").is_some() && raw.get("future_key").is_some());
    assert_eq!(SavedSettings::load(paths).get(), fixed);
}

#[test]
fn hiding_home_statistics_keeps_the_goal_and_history() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    for path in [&paths.data, &paths.cache] {
        std::fs::create_dir_all(path).unwrap();
    }
    let settings_path = paths.data.join("settings.json");
    std::fs::write(
        &settings_path,
        r#"{"daily_goal_kind":"time","daily_reading_goal_mins":30,"daily_reading_goal_pages":50}"#,
    )
    .unwrap();
    let stats_dir = paths.data.join("stats");
    std::fs::create_dir_all(&stats_dir).unwrap();
    let sessions = br#"{"version":1,"sessions":[{"date":"2026-12-16","secs":1200,"pages":10}]}"#;
    std::fs::write(stats_dir.join("2026.json"), sessions).unwrap();

    let saved = SavedSettings::load(paths.clone());
    assert!(saved.get().show_reading_stats);
    saved.update(|file| file.show_reading_stats = false).unwrap();
    assert!(!saved.get().show_reading_stats);
    assert_eq!(saved.get().daily_reading_goal_mins, 30, "hiding the card keeps the goal");
    assert_eq!(std::fs::read(stats_dir.join("2026.json")).unwrap(), sessions, "history is untouched");

    saved.update(|file| file.show_reading_stats = true).unwrap();
    assert!(saved.get().show_reading_stats);
    assert_eq!(saved.get().daily_reading_goal_mins, 30);
    assert_eq!(std::fs::read(stats_dir.join("2026.json")).unwrap(), sessions);
}

#[test]
fn invalid_appearance_field_resets_only_that_field() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let path = paths.data.join("settings.json");
    std::fs::write(
        &path,
        r#"{"app_palette":"warm","app_mode":"sepia","theme":"sepia","language":"phone","future_key":9}"#,
    )
    .unwrap();
    let loaded = SavedSettings::load(paths).get();
    assert_eq!(loaded.app_palette, AppearancePalette::Warm);
    assert_eq!(loaded.app_mode, AppearanceMode::System, "invalid app mode resets to its default");
    assert_eq!(loaded.theme, Theme::Sepia, "reading paper is untouched");
    assert_eq!(loaded.theme_dark, Theme::Sepia, "existing reading paper still migrates alongside an invalid app mode");
    assert_eq!(loaded.language, "phone");
    assert_eq!(loaded.extra.get("future_key"), Some(&serde_json::json!(9)));
}

#[test]
fn progress_settings_default_off_and_round_trip() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let saved = SavedSettings::load(paths.clone());
    let fresh = saved.get();
    assert!(!fresh.hide_notes, "new installs count marked notes");
    assert!(!fresh.skip_hidden, "new installs walk through left-out pages");

    saved
        .update(|file| {
            file.hide_notes = true;
            file.skip_hidden = true;
        })
        .unwrap();
    let updated = saved.get();
    assert!(updated.hide_notes && updated.skip_hidden);
    let raw: serde_json::Value =
        serde_json::from_slice(&std::fs::read(paths.data.join("settings.json")).unwrap()).unwrap();
    assert_eq!(raw["hide_notes"], true);
    assert_eq!(raw["skip_hidden"], true);
    assert_eq!(SavedSettings::load(paths).get(), updated);
}

#[test]
fn fresh_phone_settings_use_the_page_layout_defaults_and_keep_kindle_defaults() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    let fresh = SavedSettings::load(paths).get();
    let layout = &fresh.page_layout;
    use verso_core::page_layout::{BarItem as CoreBarItem, Margins, ProgressLine};
    assert!(!layout.top.on, "fresh phones hide the running title");
    assert_eq!(layout.top.slots, [None, None, None]);
    assert!(layout.bottom.on);
    assert_eq!(layout.bottom.slots, [Some(CoreBarItem::ChapterTitle), None, Some(CoreBarItem::TimeLeftChapter)]);
    assert_eq!(layout.progress, ProgressLine::Bottom);
    assert!(!layout.chapter_marks, "the line is a thin whole-book bar");
    assert!(!layout.two_pages);
    assert_eq!(layout.margins, Margins { sides: 7, top: 7, bottom: 7 });
    assert_eq!(fresh.progress_scope, ProgressScope::Book);
    assert_eq!(fresh.page_numbers, PageNumberSource::Screen);
    assert_eq!(fresh.page_chars, 1800);
    let raw = serde_json::to_value(&fresh).unwrap();
    assert_eq!(raw["page_chars"], 1800);

    // Kindle defaults and hot paths stay where they were.
    let kindle = verso_core::page_layout::PageLayout::default();
    assert!(!kindle.top.on);
    assert_eq!(
        kindle.top.slots,
        [Some(verso_core::page_layout::BarItem::BookTitle), None, Some(verso_core::page_layout::BarItem::Clock24)]
    );
    assert_eq!(
        kindle.bottom.slots,
        [
            Some(verso_core::page_layout::BarItem::ChapterTitle),
            Some(verso_core::page_layout::BarItem::PageTotal),
            Some(verso_core::page_layout::BarItem::Percent),
        ]
    );
    assert!(kindle.chapter_marks);
    assert_eq!(kindle.margins, verso_core::page_layout::Margins::default());
}

#[test]
fn old_phone_settings_keep_their_layout_and_new_fields_get_defaults() {
    let dir = tempfile::tempdir().unwrap();
    let paths = phone_test_paths(dir.path());
    std::fs::create_dir_all(&paths.data).unwrap();
    let path = paths.data.join("settings.json");
    // An existing phone file: old page layout (core defaults) without the new fields.
    std::fs::write(
        &path,
        r#"{
            "page_layout": {
                "top": {"on": true, "slots": ["book_title", null, null]},
                "bottom": {"on": true, "slots": ["chapter_title", "page_total", "percent"]},
                "progress": "bottom",
                "chapter_marks": true,
                "margins": {"sides": 4, "top": 3, "bottom": 2}
            },
            "theme": "sepia"
        }"#,
    )
    .unwrap();
    let loaded = SavedSettings::load(paths.clone()).get();
    assert_eq!(loaded.theme, Theme::Sepia);
    // Nothing is migrated or rewritten on load.
    use verso_core::page_layout::{BarItem as CoreBarItem, Margins};
    assert!(loaded.page_layout.top.on);
    assert_eq!(loaded.page_layout.top.slots[0], Some(CoreBarItem::BookTitle));
    assert_eq!(loaded.page_layout.margins, Margins { sides: 4, top: 3, bottom: 2 });
    assert!(loaded.page_layout.chapter_marks);
    // New phone-only fields default.
    assert_eq!(loaded.progress_scope, ProgressScope::Book);
    assert_eq!(loaded.page_numbers, PageNumberSource::Screen);
    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert!(raw.get("progress_scope").is_none(), "loading does not rewrite the file");
    assert!(raw.get("page_numbers").is_none());

    // They save and round-trip under snake_case names, and invalid values
    // reset only that field.
    let saved = SavedSettings::load(paths.clone());
    saved
        .update(|file| {
            file.progress_scope = ProgressScope::Chapter;
            file.page_numbers = PageNumberSource::Book;
            file.page_chars = 2400;
        })
        .unwrap();
    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert_eq!(raw["progress_scope"], "chapter");
    assert_eq!(raw["page_numbers"], "book");
    assert_eq!(raw["page_chars"], 2400);
    let reloaded = SavedSettings::load(paths.clone()).get();
    assert_eq!(reloaded.progress_scope, ProgressScope::Chapter);
    assert_eq!(reloaded.page_numbers, PageNumberSource::Book);
    assert_eq!(
        reloaded.page_layout.top.slots[0],
        Some(verso_core::page_layout::BarItem::BookTitle),
        "stored layout stays"
    );

    std::fs::write(
        &path,
        r#"{"progress_scope":"chapter","page_numbers":"future","page_chars":10,"theme":"sepia","future_key":9}"#,
    )
    .unwrap();
    let saved = SavedSettings::load(paths.clone());
    let partial = saved.get();
    assert_eq!(partial.progress_scope, ProgressScope::Chapter);
    assert_eq!(partial.page_numbers, PageNumberSource::Screen, "invalid page_numbers resets to default");
    assert_eq!(partial.theme, Theme::Sepia, "valid fields survive");
    assert_eq!(partial.extra.get("future_key"), Some(&serde_json::json!(9)));
    saved.update(|file| file.page_chars = 100).unwrap();
    let raw: serde_json::Value = serde_json::from_slice(&std::fs::read(&path).unwrap()).unwrap();
    assert_eq!(raw["page_chars"], 500, "page_chars clamps to its range");
}
