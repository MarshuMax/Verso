//! What the reader session hands over the bridge: the screen it draws for,
//! layouts, contents, pages and events.

use verso_core::document::ThemeColors;
use verso_core::gfx::Color;

use crate::error::MobileError;
use crate::settings::Theme;

/// The longest side a page may have, in pixels.
const MAX_SIDE: u32 = 8192;

/// The page area in device pixels, and its density.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ReaderScreen {
    pub width: u32,
    pub height: u32,
    /// Turns point sizes and millimetre margins into pixels. The first book
    /// opened sets it for as long as the app runs.
    pub dpi: u32,
}

impl ReaderScreen {
    pub(crate) fn check(self) -> Result<(), MobileError> {
        let side = 1..=MAX_SIDE;
        if side.contains(&self.width) && side.contains(&self.height) && (50..=2000).contains(&self.dpi) {
            return Ok(());
        }
        Err(MobileError::InvalidInput { message: format!("reader screen {self:?}") })
    }

    /// Bytes in one RGBA page.
    pub(crate) fn page_bytes(self) -> usize {
        self.width as usize * self.height as usize * 4
    }
}

/// The book as laid out now. Page numbers count from 0 and hold for this
/// generation only.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ReaderLayout {
    pub generation: u64,
    pub title: String,
    pub authors: String,
    pub pages: u32,
    /// Book pages side by side on each page: 2 with two pages, else 1.
    pub columns: u32,
    /// A PDF or comic: text settings and themes don't apply.
    pub fixed: bool,
    /// The book turns pages right to left.
    pub rtl: bool,
    /// The colours pages are drawn in, as 0xAARRGGBB.
    pub text_color: u32,
    pub background_color: u32,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ContentsEntry {
    pub title: String,
    pub level: u32,
    pub page: u32,
    /// For `go_to_position`.
    pub position: String,
}

/// The table of contents, with the layout's page numbers.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ReaderContents {
    pub generation: u64,
    /// A huge book's contents are still being worked out and follow.
    pub pending: bool,
    pub entries: Vec<ContentsEntry>,
}

/// A drawn page, without its pixels.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ReaderPage {
    pub generation: u64,
    /// Grows whenever this page's pixels are drawn again (a new contrast or
    /// annotation paint), so the same page can be told apart.
    pub revision: u64,
    pub page: u32,
    /// The part of a PDF page, of `parts`; books have one.
    pub part: u32,
    pub parts: u32,
    /// Main progress in basis points (`0..=10_000`).
    pub progress: u32,
    /// The percentage to show: 100 from the last main page on.
    pub percent: u32,
}

/// A page's opaque RGBA pixels, without row padding.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct PagePixels {
    pub width: u32,
    pub height: u32,
    pub rgba: Vec<u8>,
}

/// Why a book didn't open. Kotlin words it.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum ReaderFailure {
    /// DRM-protected.
    Drm,
    /// A PDF that needs a password.
    Password,
    /// The file is gone.
    Missing,
    /// The engine can't read the file.
    Damaged,
    /// Its saved place can't be read, so it isn't written over.
    StateUnreadable,
    /// The book engine didn't start.
    Engine,
}

/// Events returned by `ReaderSession::drain`.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum ReaderEvent {
    /// A layout is ready; its first page follows.
    Layout {
        layout: ReaderLayout,
    },
    Contents {
        contents: ReaderContents,
    },
    /// The target page is drawn. It comes again when its progress changed or
    /// its pixels were drawn again under a higher `revision`.
    Page {
        page: ReaderPage,
    },
    /// A page beside the target is drawn (`neighbour`).
    NeighbourReady {
        page: ReaderPage,
    },
    /// The book didn't open; `Closed` follows. `detail` is for the log.
    OpenFailed {
        reason: ReaderFailure,
        detail: String,
    },
    /// A layout or jump failed; the book stays open.
    Failed {
        detail: String,
    },
    /// The target page couldn't be drawn; the target is the page before it.
    PageFailed {
        page: u32,
        detail: String,
    },
    /// The place couldn't be saved; it is tried again at the next flush.
    SaveFailed {
        detail: String,
    },
    SaveRecovered,
    /// `background`'s saves are written, or failed.
    Flushed {
        request_id: u64,
        saved: bool,
    },
    /// The session ended and another book can open.
    Closed {
        saved: bool,
    },
    /// The book thread or the session's own died; `Closed` follows.
    WorkerGone,
}

/// The colours a theme draws books in; `None` is the engine's black on white.
/// Dark and Black override the book's own CSS text and link colours so dark
/// text or navy links stay readable; Light and Sepia leave book CSS alone.
pub(super) fn theme_colors(theme: Theme) -> Option<ThemeColors> {
    let color = |[r, g, b]: [u8; 3]| Color { r, g, b };
    match theme {
        Theme::Light => None,
        Theme::Sepia => Some(ThemeColors {
            text: color([0x4A, 0x38, 0x28]),
            background: color([0xF6, 0xEC, 0xD9]),
            link: None,
            override_book: false,
        }),
        Theme::Dark => Some(ThemeColors {
            text: color([0xD6, 0xD3, 0xCE]),
            background: color([0x1C, 0x1B, 0x1A]),
            link: Some(color([0x8A, 0xB4, 0xF8])),
            override_book: true,
        }),
        Theme::Black => Some(ThemeColors {
            text: color([0xC4, 0xC4, 0xC4]),
            background: color([0, 0, 0]),
            link: Some(color([0x7C, 0xA6, 0xE8])),
            override_book: true,
        }),
    }
}

pub(super) fn argb(color: Color) -> u32 {
    u32::from_be_bytes([0xFF, color.r, color.g, color.b])
}
