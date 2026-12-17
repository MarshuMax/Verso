//! Document types shared by settings and drawing.
pub mod typography;

/// The text under a highlight rectangle, for placing underlines and
/// strikethroughs: its baseline (screen y), and its font's x-height and
/// underline offset below the baseline, in pixels.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct TextLine {
    pub baseline: i32,
    pub x_height: i32,
    pub underline: i32,
}

/// A stable position in a book, or text in it.
#[derive(Clone, Debug, Default, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub struct Position(pub String);

/// One entry of the book's table of contents.
#[derive(Clone, Debug)]
pub struct TocEntry {
    pub title: String,
    pub level: usize,
    pub page: usize,
    pub position: Position,
    /// Where the entry starts, in ten-thousandths of the book's height (the
    /// units of `PageList::starts`); None when unknown.
    pub y: Option<u16>,
}
