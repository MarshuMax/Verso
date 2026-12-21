//! Phone settings: `<data>/settings.json` holds the core's typography and
//! page-layout types plus phone-only fields (theme, tap behaviour, language,
//! progress sync login). Unknown top-level keys are kept when the file is
//! rewritten. Every load and save pushes the core's [`CoreConfig`].

use std::sync::atomic::AtomicU64;
use std::sync::{Arc, Mutex};

use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use verso_core::config::{CoreConfig, SharedConfig};
use verso_core::document::typography::Typography;
use verso_core::library::format::TextFiles;
use verso_core::lock::MutexExt;
use verso_core::page_layout::{Bar, BarItem as CoreBarItem, Margins, PageLayout, ProgressLine};
use verso_core::paths::CorePaths;
use verso_core::stats::goal::GoalKind;
use verso_core::store::{atomic, read_to_edit};
use verso_core::sync::config::{Config as SyncConfig, ReadestLogin};

use crate::error::MobileError;

/// A phone reader's colour theme.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum Theme {
    #[default]
    Light,
    Sepia,
    Dark,
    Black,
    SolarizedLight,
    SolarizedDark,
    GruvboxLight,
    GruvboxDark,
    NordLight,
    Nord,
    DraculaAlucard,
    Dracula,
    CatppuccinLatte,
    CatppuccinMocha,
}

impl Theme {
    pub(crate) fn is_dark(self) -> bool {
        match self {
            Self::Light
            | Self::Sepia
            | Self::SolarizedLight
            | Self::GruvboxLight
            | Self::NordLight
            | Self::DraculaAlucard
            | Self::CatppuccinLatte => false,
            Self::Dark
            | Self::Black
            | Self::SolarizedDark
            | Self::GruvboxDark
            | Self::Nord
            | Self::Dracula
            | Self::CatppuccinMocha => true,
        }
    }
}

/// The app interface's colour palette.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum AppearancePalette {
    #[default]
    Modern,
    Warm,
    Solarized,
    Gruvbox,
    Nord,
    Dracula,
    Catppuccin,
}

/// How group previews draw their sample covers.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum CollectionPreviews {
    #[default]
    Mosaics,
    Stacks,
}

/// The app interface's light or dark appearance.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum AppearanceMode {
    #[default]
    System,
    Light,
    Dark,
    Black,
}

/// How the page is divided into tap zones. Book direction is separate.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum TapZone {
    /// Edges: left 30% goes back in a left-to-right book.
    #[default]
    Standard,
    /// Left-handed: the edges mirror, independently of the book's direction.
    /// Older prototype files called this "reversed".
    #[serde(alias = "reversed")]
    Mirrored,
    /// Halves: left half goes back in a left-to-right book.
    Halves,
    /// Swipe only: taps never turn pages.
    SwipeOnly,
}

/// How the reader's screen turns while reading.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum Rotation {
    /// Follow the phone and its rotation lock.
    #[default]
    FollowPhone,
    Portrait,
    Landscape,
}

/// How paragraphs are set apart.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, uniffi::Enum)]
pub enum ParagraphsMode {
    #[default]
    Book,
    Indented,
    Spaced,
}

impl From<ParagraphsMode> for verso_core::document::typography::Paragraphs {
    fn from(value: ParagraphsMode) -> Self {
        match value {
            ParagraphsMode::Book => Self::Book,
            ParagraphsMode::Indented => Self::Indented,
            ParagraphsMode::Spaced => Self::Spaced,
        }
    }
}

impl From<verso_core::document::typography::Paragraphs> for ParagraphsMode {
    fn from(value: verso_core::document::typography::Paragraphs) -> Self {
        match value {
            verso_core::document::typography::Paragraphs::Book => Self::Book,
            verso_core::document::typography::Paragraphs::Indented => Self::Indented,
            verso_core::document::typography::Paragraphs::Spaced => Self::Spaced,
        }
    }
}

/// Text alignment.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, uniffi::Enum)]
pub enum TextAlignment {
    #[default]
    Book,
    Left,
    Justify,
}

impl From<TextAlignment> for verso_core::document::typography::Alignment {
    fn from(value: TextAlignment) -> Self {
        match value {
            TextAlignment::Book => Self::Book,
            TextAlignment::Left => Self::Left,
            TextAlignment::Justify => Self::Justify,
        }
    }
}

impl From<verso_core::document::typography::Alignment> for TextAlignment {
    fn from(value: verso_core::document::typography::Alignment) -> Self {
        match value {
            verso_core::document::typography::Alignment::Book => Self::Book,
            verso_core::document::typography::Alignment::Left => Self::Left,
            verso_core::document::typography::Alignment::Justify => Self::Justify,
        }
    }
}

/// Which bar edge shows the reading progress line.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, uniffi::Enum)]
pub enum ProgressLineMode {
    #[default]
    Off,
    Top,
    Bottom,
}

impl From<ProgressLineMode> for ProgressLine {
    fn from(value: ProgressLineMode) -> Self {
        match value {
            ProgressLineMode::Off => Self::Off,
            ProgressLineMode::Top => Self::Top,
            ProgressLineMode::Bottom => Self::Bottom,
        }
    }
}

impl From<ProgressLine> for ProgressLineMode {
    fn from(value: ProgressLine) -> Self {
        match value {
            ProgressLine::Off => Self::Off,
            ProgressLine::Top => Self::Top,
            ProgressLine::Bottom => Self::Bottom,
        }
    }
}

/// Whether the phone's progress line fills with the whole book or the current chapter.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum ProgressScope {
    #[default]
    Book,
    Chapter,
}

/// What page numbers the phone shows outside its bars (Contents, Go-to, search).
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
#[serde(rename_all = "snake_case")]
pub enum PageNumberSource {
    #[default]
    Screen,
    Book,
}

impl From<PageNumberSource> for verso_core::page_layout::PageNumbers {
    fn from(value: PageNumberSource) -> Self {
        match value {
            PageNumberSource::Screen => Self::Screen,
            PageNumberSource::Book => Self::Book,
        }
    }
}

/// What one of a bar's three slots can show.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum BarItem {
    ChapterTitle,
    ChapterPagesLeft,
    BookTitle,
    Author,
    PagesLeft,
    PageInChapter,
    TimeLeftChapter,
    Percent,
    /// The current page's number alone.
    Page,
    PageTotal,
    BookPage,
    TimeLeftBook,
    Clock24h,
    Clock12h,
    Battery,
}

impl From<BarItem> for CoreBarItem {
    fn from(item: BarItem) -> Self {
        match item {
            BarItem::ChapterTitle => Self::ChapterTitle,
            BarItem::ChapterPagesLeft => Self::ChapterPagesLeft,
            BarItem::BookTitle => Self::BookTitle,
            BarItem::Author => Self::Author,
            BarItem::PagesLeft => Self::PagesLeft,
            BarItem::PageInChapter => Self::PageInChapter,
            BarItem::TimeLeftChapter => Self::TimeLeftChapter,
            BarItem::Percent => Self::Percent,
            BarItem::Page => Self::Page,
            BarItem::PageTotal => Self::PageTotal,
            BarItem::BookPage => Self::BookPage,
            BarItem::TimeLeftBook => Self::TimeLeftBook,
            BarItem::Clock24h => Self::Clock24,
            BarItem::Clock12h => Self::Clock12,
            BarItem::Battery => Self::Battery,
        }
    }
}

impl From<CoreBarItem> for BarItem {
    fn from(item: CoreBarItem) -> Self {
        match item {
            CoreBarItem::ChapterTitle => Self::ChapterTitle,
            CoreBarItem::ChapterPagesLeft => Self::ChapterPagesLeft,
            CoreBarItem::BookTitle => Self::BookTitle,
            CoreBarItem::Author => Self::Author,
            CoreBarItem::PagesLeft => Self::PagesLeft,
            CoreBarItem::PageInChapter => Self::PageInChapter,
            CoreBarItem::TimeLeftChapter => Self::TimeLeftChapter,
            CoreBarItem::Percent => Self::Percent,
            CoreBarItem::Page => Self::Page,
            CoreBarItem::PageTotal => Self::PageTotal,
            CoreBarItem::BookPage => Self::BookPage,
            CoreBarItem::TimeLeftBook => Self::TimeLeftBook,
            CoreBarItem::Clock24 => Self::Clock24h,
            CoreBarItem::Clock12 => Self::Clock12h,
            CoreBarItem::Battery => Self::Battery,
        }
    }
}

/// One bar's settings.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct BarSettings {
    pub on: bool,
    pub left: Option<BarItem>,
    pub center: Option<BarItem>,
    pub right: Option<BarItem>,
}

/// Typography settings as the UI edits them.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct TypographySettings {
    pub font: String,
    pub size_pt: f32,
    pub weight: i32,
    pub contrast: i32,
    pub line_spacing: i32,
    pub word_spacing: i32,
    pub paragraphs: ParagraphsMode,
    pub spaced_indent: bool,
    pub paragraph_spacing: i32,
    pub alignment: TextAlignment,
    pub hyphenate: bool,
    pub book_styles: bool,
    pub book_margins: bool,
}

/// Page layout settings as the UI edits them.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PageLayoutSettings {
    pub top: BarSettings,
    pub bottom: BarSettings,
    pub progress: ProgressLineMode,
    pub chapter_marks: bool,
    pub two_pages: bool,
    pub margins_sides: u32,
    pub margins_top: u32,
    pub margins_bottom: u32,
}

/// The phone settings crossing the bridge.
#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct PhoneSettings {
    pub typography: TypographySettings,
    pub page_layout: PageLayoutSettings,
    pub tap_zones: TapZone,
    /// Reading theme used while the app is in light mode.
    pub theme: Theme,
    /// Reading theme used while the app is in dark or black mode.
    pub theme_dark: Theme,
    pub app_palette: AppearancePalette,
    pub app_mode: AppearanceMode,
    pub language: String,
    pub first_launch_done: bool,
    /// Show the weekly statistics card on Home. Hiding it keeps history and the goal.
    pub show_reading_stats: bool,
    /// Library group previews: a mosaic of covers or a stack.
    pub collection_previews: CollectionPreviews,
    /// Show series numbers from metadata on Library covers and lists.
    pub series_badges: bool,
    /// Show non-EPUB formats on Library covers and lists.
    pub format_badges: bool,
    /// Tap the top-right corner of a page to add or remove a bookmark.
    pub bookmark_corner: bool,
    /// Slide the page in the reading direction when turning.
    pub page_animation: bool,
    /// How the screen turns while reading.
    pub rotation: Rotation,
    /// Keep the screen awake while reading.
    pub keep_screen_on: bool,
    /// Turn pages with the volume buttons while reading.
    pub volume_buttons: bool,
    /// Leave marked non-linear notes out of progress for books without their own choice.
    pub hide_notes: bool,
    /// Page turns jump over sections left out of progress.
    pub skip_hidden: bool,
    /// Whether the phone progress line fills with the whole book or the chapter.
    pub progress_scope: ProgressScope,
    /// Screen pages or publisher/generated book pages on the phone.
    pub page_numbers: PageNumberSource,
}

/// The file's shape: core settings plus phone-only fields. Unknown top-level
/// keys stay in `extra` and are written back unchanged.
#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub(crate) struct SettingsFile {
    pub typography: Typography,
    pub page_layout: PageLayout,
    pub tap_zones: TapZone,
    pub theme: Theme,
    pub theme_dark: Theme,
    pub app_palette: AppearancePalette,
    pub app_mode: AppearanceMode,
    pub language: String,
    pub first_launch_done: bool,
    pub show_reading_stats: bool,
    pub collection_previews: CollectionPreviews,
    pub series_badges: bool,
    pub format_badges: bool,
    pub bookmark_corner: bool,
    pub page_animation: bool,
    pub rotation: Rotation,
    pub keep_screen_on: bool,
    pub volume_buttons: bool,
    pub hide_notes: bool,
    pub skip_hidden: bool,
    pub progress_scope: ProgressScope,
    pub page_numbers: PageNumberSource,
    /// Characters per generated book page; the Kindle's default.
    pub page_chars: u32,
    pub progress_sync: SyncConfig,
    /// What the daily reading goal counts, with the Kindle's key names; the
    /// other kind's value is kept. Read and written by `Stats`.
    pub daily_goal_kind: GoalKind,
    pub daily_reading_goal_mins: u32,
    pub daily_reading_goal_pages: u32,
    #[serde(flatten)]
    pub extra: Map<String, Value>,
}

pub(crate) const DEFAULT_BOOK_FONT: &str = "Lora";

impl Default for SettingsFile {
    fn default() -> Self {
        Self {
            typography: Typography { font: DEFAULT_BOOK_FONT.into(), ..Typography::default() },
            page_layout: phone_page_layout(),
            tap_zones: TapZone::default(),
            theme: Theme::Light,
            theme_dark: Theme::Dark,
            app_palette: AppearancePalette::default(),
            app_mode: AppearanceMode::default(),
            language: crate::strings::FOLLOW_PHONE.to_owned(),
            first_launch_done: false,
            show_reading_stats: true,
            collection_previews: CollectionPreviews::Mosaics,
            series_badges: true,
            format_badges: true,
            bookmark_corner: true,
            page_animation: true,
            rotation: Rotation::default(),
            keep_screen_on: true,
            volume_buttons: false,
            hide_notes: false,
            skip_hidden: false,
            progress_scope: ProgressScope::Book,
            page_numbers: PageNumberSource::Screen,
            page_chars: DEFAULT_PAGE_CHARS,
            progress_sync: SyncConfig::default(),
            daily_goal_kind: GoalKind::default(),
            daily_reading_goal_mins: 0,
            daily_reading_goal_pages: 0,
            extra: Map::new(),
        }
    }
}

/// Fresh phone page layout: no running title, Chapter and Chapter time in the
/// footer, a thin whole-book line, and Medium margins on every side.
fn phone_page_layout() -> PageLayout {
    PageLayout {
        top: Bar { on: false, slots: [None, None, None] },
        bottom: Bar { on: true, slots: [Some(CoreBarItem::ChapterTitle), None, Some(CoreBarItem::TimeLeftChapter)] },
        progress: ProgressLine::Bottom,
        chapter_marks: false,
        two_pages: false,
        margins: Margins { sides: 7, top: 7, bottom: 7 },
        standalone_line: true,
    }
}

impl SettingsFile {
    /// The reading theme for the app's current light or dark (including black) mode.
    pub(crate) fn reading_theme(&self, app_dark: bool) -> Theme {
        if app_dark { self.theme_dark } else { self.theme }
    }

    pub(crate) fn normalize(mut self) -> Self {
        self.typography.normalize();
        self.page_layout.normalize();
        self.language = if self.language.trim().eq_ignore_ascii_case(crate::strings::FOLLOW_PHONE) {
            crate::strings::FOLLOW_PHONE.to_owned()
        } else {
            crate::strings::normalize_code(&self.language).to_owned()
        };
        self.daily_reading_goal_mins = self.daily_reading_goal_mins.min(crate::stats::MAX_GOAL_MINS);
        self.daily_reading_goal_pages = self.daily_reading_goal_pages.min(crate::stats::MAX_GOAL_PAGES);
        self.page_chars = self.page_chars.clamp(MIN_PAGE_CHARS, MAX_PAGE_CHARS);
        self
    }
}

impl From<&SettingsFile> for PhoneSettings {
    fn from(settings: &SettingsFile) -> Self {
        let t = &settings.typography;
        let p = &settings.page_layout;
        let bar = |bar: &Bar| BarSettings {
            on: bar.on,
            left: bar.slots[0].map(BarItem::from),
            center: bar.slots[1].map(BarItem::from),
            right: bar.slots[2].map(BarItem::from),
        };
        Self {
            typography: TypographySettings {
                font: t.font.clone(),
                size_pt: t.size_pt,
                weight: t.weight,
                contrast: t.contrast,
                line_spacing: t.line_spacing,
                word_spacing: t.word_spacing,
                paragraphs: t.paragraphs.into(),
                spaced_indent: t.spaced_indent,
                paragraph_spacing: t.paragraph_spacing,
                alignment: t.alignment.into(),
                hyphenate: t.hyphenate,
                book_styles: t.book_styles,
                book_margins: t.book_margins,
            },
            page_layout: PageLayoutSettings {
                top: bar(&p.top),
                bottom: bar(&p.bottom),
                progress: p.progress.into(),
                chapter_marks: p.chapter_marks,
                two_pages: p.two_pages,
                margins_sides: p.margins.sides,
                margins_top: p.margins.top,
                margins_bottom: p.margins.bottom,
            },
            tap_zones: settings.tap_zones,
            theme: settings.theme,
            theme_dark: settings.theme_dark,
            app_palette: settings.app_palette,
            app_mode: settings.app_mode,
            language: settings.language.clone(),
            first_launch_done: settings.first_launch_done,
            show_reading_stats: settings.show_reading_stats,
            collection_previews: settings.collection_previews,
            series_badges: settings.series_badges,
            format_badges: settings.format_badges,
            bookmark_corner: settings.bookmark_corner,
            page_animation: settings.page_animation,
            rotation: settings.rotation,
            keep_screen_on: settings.keep_screen_on,
            volume_buttons: settings.volume_buttons,
            hide_notes: settings.hide_notes,
            skip_hidden: settings.skip_hidden,
            progress_scope: settings.progress_scope,
            page_numbers: settings.page_numbers,
        }
    }
}

impl SettingsFile {
    pub(crate) fn apply(&mut self, settings: &PhoneSettings) {
        let t = &settings.typography;
        self.typography.font = t.font.clone();
        self.typography.size_pt = t.size_pt;
        self.typography.weight = t.weight;
        self.typography.contrast = t.contrast;
        self.typography.line_spacing = t.line_spacing;
        self.typography.word_spacing = t.word_spacing;
        self.typography.paragraphs = t.paragraphs.into();
        self.typography.spaced_indent = t.spaced_indent;
        self.typography.paragraph_spacing = t.paragraph_spacing;
        self.typography.alignment = t.alignment.into();
        self.typography.hyphenate = t.hyphenate;
        self.typography.book_styles = t.book_styles;
        self.typography.book_margins = t.book_margins;
        let bar = |bar: &BarSettings| Bar {
            on: bar.on,
            slots: [
                bar.left.map(CoreBarItem::from),
                bar.center.map(CoreBarItem::from),
                bar.right.map(CoreBarItem::from),
            ],
        };
        self.page_layout.top = bar(&settings.page_layout.top);
        self.page_layout.bottom = bar(&settings.page_layout.bottom);
        self.page_layout.progress = settings.page_layout.progress.into();
        self.page_layout.chapter_marks = settings.page_layout.chapter_marks;
        self.page_layout.two_pages = settings.page_layout.two_pages;
        self.page_layout.margins.sides = settings.page_layout.margins_sides;
        self.page_layout.margins.top = settings.page_layout.margins_top;
        self.page_layout.margins.bottom = settings.page_layout.margins_bottom;
        self.tap_zones = settings.tap_zones;
        self.theme = settings.theme;
        self.theme_dark = settings.theme_dark;
        self.app_palette = settings.app_palette;
        self.app_mode = settings.app_mode;
        self.language = settings.language.clone();
        self.first_launch_done = settings.first_launch_done;
        self.show_reading_stats = settings.show_reading_stats;
        self.collection_previews = settings.collection_previews;
        self.series_badges = settings.series_badges;
        self.format_badges = settings.format_badges;
        self.bookmark_corner = settings.bookmark_corner;
        self.page_animation = settings.page_animation;
        self.rotation = settings.rotation;
        self.keep_screen_on = settings.keep_screen_on;
        self.volume_buttons = settings.volume_buttons;
        self.hide_notes = settings.hide_notes;
        self.skip_hidden = settings.skip_hidden;
        self.progress_scope = settings.progress_scope;
        self.page_numbers = settings.page_numbers;
    }
}

const DEFAULT_PAGE_CHARS: u32 = 1_800;
const MIN_PAGE_CHARS: u32 = 500;
const MAX_PAGE_CHARS: u32 = 5_000;

const KNOWN_KEYS: [&str; 27] = [
    "typography",
    "page_layout",
    "tap_zones",
    "theme",
    "theme_dark",
    "app_palette",
    "app_mode",
    "language",
    "first_launch_done",
    "show_reading_stats",
    "collection_previews",
    "series_badges",
    "format_badges",
    "bookmark_corner",
    "page_animation",
    "rotation",
    "keep_screen_on",
    "volume_buttons",
    "hide_notes",
    "skip_hidden",
    "progress_scope",
    "page_numbers",
    "page_chars",
    "progress_sync",
    "daily_goal_kind",
    "daily_reading_goal_mins",
    "daily_reading_goal_pages",
];

/// Reads settings field by field when the whole file doesn't parse, keeping
/// unknown top-level keys so a newer phone's settings survive a rollback.
pub(crate) fn read_settings(path: &std::path::Path) -> anyhow::Result<SettingsFile> {
    let Some(fields) = read_to_edit::<Map<String, Value>>(path)? else {
        return Ok(SettingsFile::default());
    };
    let has_theme = fields.contains_key("theme");
    let has_theme_dark = fields.contains_key("theme_dark");
    match serde_json::from_value::<SettingsFile>(Value::Object(fields.clone())) {
        Ok(mut settings) => {
            // Existing files saved one theme before dark mode got its own: copy it to both.
            if !has_theme_dark && has_theme {
                settings.theme_dark = settings.theme;
            }
            Ok(settings)
        }
        Err(e) => {
            log::warn!("ignoring invalid {}: {e}", path.display());
            let mut settings = SettingsFile::default();
            let mut extra = Map::new();
            let mut theme_parsed = false;
            for (key, value) in fields {
                let known = KNOWN_KEYS.contains(&key.as_str());
                let parsed = match key.as_str() {
                    "typography" => serde_json::from_value(value.clone()).map(|v| settings.typography = v).is_ok(),
                    "page_layout" => serde_json::from_value(value.clone()).map(|v| settings.page_layout = v).is_ok(),
                    "tap_zones" => serde_json::from_value(value.clone()).map(|v| settings.tap_zones = v).is_ok(),
                    "theme" => {
                        let ok = serde_json::from_value(value.clone()).map(|v| settings.theme = v).is_ok();
                        theme_parsed = ok;
                        ok
                    }
                    "theme_dark" => serde_json::from_value(value.clone()).map(|v| settings.theme_dark = v).is_ok(),
                    "app_palette" => serde_json::from_value(value.clone()).map(|v| settings.app_palette = v).is_ok(),
                    "app_mode" => serde_json::from_value(value.clone()).map(|v| settings.app_mode = v).is_ok(),
                    "language" => serde_json::from_value(value.clone()).map(|v| settings.language = v).is_ok(),
                    "first_launch_done" => {
                        serde_json::from_value(value.clone()).map(|v| settings.first_launch_done = v).is_ok()
                    }
                    "show_reading_stats" => {
                        serde_json::from_value(value.clone()).map(|v| settings.show_reading_stats = v).is_ok()
                    }
                    "collection_previews" => {
                        serde_json::from_value(value.clone()).map(|v| settings.collection_previews = v).is_ok()
                    }
                    "series_badges" => {
                        serde_json::from_value(value.clone()).map(|v| settings.series_badges = v).is_ok()
                    }
                    "format_badges" => {
                        serde_json::from_value(value.clone()).map(|v| settings.format_badges = v).is_ok()
                    }
                    "bookmark_corner" => {
                        serde_json::from_value(value.clone()).map(|v| settings.bookmark_corner = v).is_ok()
                    }
                    "page_animation" => {
                        serde_json::from_value(value.clone()).map(|v| settings.page_animation = v).is_ok()
                    }
                    "rotation" => serde_json::from_value(value.clone()).map(|v| settings.rotation = v).is_ok(),
                    "keep_screen_on" => {
                        serde_json::from_value(value.clone()).map(|v| settings.keep_screen_on = v).is_ok()
                    }
                    "volume_buttons" => {
                        serde_json::from_value(value.clone()).map(|v| settings.volume_buttons = v).is_ok()
                    }
                    "hide_notes" => serde_json::from_value(value.clone()).map(|v| settings.hide_notes = v).is_ok(),
                    "skip_hidden" => serde_json::from_value(value.clone()).map(|v| settings.skip_hidden = v).is_ok(),
                    "progress_scope" => {
                        serde_json::from_value(value.clone()).map(|v| settings.progress_scope = v).is_ok()
                    }
                    "page_numbers" => serde_json::from_value(value.clone()).map(|v| settings.page_numbers = v).is_ok(),
                    "page_chars" => serde_json::from_value(value.clone()).map(|v| settings.page_chars = v).is_ok(),
                    "daily_goal_kind" => {
                        serde_json::from_value(value.clone()).map(|v| settings.daily_goal_kind = v).is_ok()
                    }
                    "daily_reading_goal_mins" => {
                        serde_json::from_value(value.clone()).map(|v| settings.daily_reading_goal_mins = v).is_ok()
                    }
                    "daily_reading_goal_pages" => {
                        serde_json::from_value(value.clone()).map(|v| settings.daily_reading_goal_pages = v).is_ok()
                    }
                    "progress_sync" => {
                        serde_json::from_value(value.clone()).map(|v| settings.progress_sync = v).is_ok()
                    }
                    _ => false,
                };
                if known {
                    if !parsed {
                        log::warn!("ignoring invalid setting {key} in {}", path.display());
                    }
                } else {
                    extra.insert(key, value);
                }
            }
            if !has_theme_dark && theme_parsed {
                settings.theme_dark = settings.theme;
            }
            settings.extra = extra;
            Ok(settings)
        }
    }
}

/// Phone settings cached and written under one lock, pushing [`CoreConfig`].
pub(crate) struct SavedSettings {
    paths: Arc<CorePaths>,
    config: SharedConfig,
    cache: Mutex<Option<SettingsFile>>,
    write: Mutex<()>,
    saves: AtomicU64,
}

impl SavedSettings {
    pub(crate) fn load(paths: Arc<CorePaths>) -> Self {
        let read = read_settings(&paths.data.join("settings.json")).map(SettingsFile::normalize);
        let (settings, cached) = match read {
            Ok(settings) => (settings.clone(), Some(settings)),
            Err(e) => {
                log::error!("reading phone settings, using the defaults: {e:#}");
                (SettingsFile::default(), None)
            }
        };
        Self {
            config: SharedConfig::new(core_config(&paths, &settings)),
            paths,
            cache: Mutex::new(cached),
            write: Mutex::new(()),
            saves: AtomicU64::new(0),
        }
    }

    pub(crate) fn config(&self) -> SharedConfig {
        self.config.clone()
    }

    pub(crate) fn get(&self) -> SettingsFile {
        self.to_edit().unwrap_or_else(|e| {
            log::error!("reading phone settings, using the defaults: {e:#}");
            SettingsFile::default()
        })
    }

    pub(crate) fn retry_unread(&self) {
        if self.cache.lock_unpoisoned().is_none() {
            let _ = self.to_edit();
        }
    }

    fn to_edit(&self) -> anyhow::Result<SettingsFile> {
        let mut slot = self.cache.lock_unpoisoned();
        if let Some(cached) = slot.as_ref() {
            return Ok(cached.clone());
        }
        let settings = read_settings(&self.paths.data.join("settings.json"))?.normalize();
        self.cache_settings(&mut slot, settings.clone());
        Ok(settings)
    }

    fn cache_settings(&self, cache: &mut Option<SettingsFile>, settings: SettingsFile) {
        self.config.set(core_config(&self.paths, &settings));
        *cache = Some(settings);
    }

    pub(crate) fn update(&self, edit: impl FnOnce(&mut SettingsFile)) -> anyhow::Result<(u64, u64)> {
        let _guard = self.write.lock_unpoisoned();
        let mut settings = self.to_edit()?;
        edit(&mut settings);
        self.write_locked(settings)
    }

    fn write_locked(&self, settings: SettingsFile) -> anyhow::Result<(u64, u64)> {
        let settings = settings.normalize();
        atomic(&self.paths.data.join("settings.json"), &settings)?;
        self.cache_settings(&mut self.cache.lock_unpoisoned(), settings);
        let before = self.saves.fetch_add(1, std::sync::atomic::Ordering::Release);
        Ok((before, before + 1))
    }

    pub(crate) fn saves(&self) -> u64 {
        self.saves.load(std::sync::atomic::Ordering::Acquire)
    }

    /// Saves Readest's login with the phone settings, for progress sync's
    /// thread. False when it couldn't be saved.
    pub(crate) fn save_readest_login(&self, login: ReadestLogin) -> bool {
        match self.update(|settings| settings.progress_sync.readest = login) {
            Ok(_) => true,
            Err(e) => {
                log::error!("saving the Readest login: {e:#}");
                false
            }
        }
    }
}

/// What the core reads of phone settings.
pub(crate) fn core_config(paths: &CorePaths, settings: &SettingsFile) -> CoreConfig {
    CoreConfig {
        library_folders: paths.library_folders.clone(),
        // The phone imports books explicitly; every imported text file should
        // be listed, while the ignored names (README, LICENSE…) stay hidden.
        text_files: TextFiles { show: true, min_kb: 0 },
        stretch_covers: false,
        catalog_folder: None,
        progress_sync: settings.progress_sync.clone(),
        online: Default::default(),
    }
}

/// The settings API error wrapper.
pub(crate) fn settings_error(e: anyhow::Error) -> MobileError {
    MobileError::Io { message: format!("{e:#}") }
}
