//! Drawing: the canvas, text and icons.

mod canvas;
mod icons;
mod text;

#[cfg(test)]
pub use canvas::Color;
#[cfg(any(feature = "kindle", feature = "kobo", test))]
pub use canvas::RotateScratch;
pub use canvas::{BLUE, Canvas, GREEN, ORANGE, PINK, Tint, YELLOW, highlight_gray};
#[cfg(feature = "desktop")]
pub use canvas::{save_gray_png, save_rgba_png};
pub use icons::{Icon, IconRenderer};
#[cfg(test)]
pub use text::shown_start;
pub use text::styled::{SpanStyle, StyledBlock, StyledPagination, StyledParagraph, StyledSpan, StyledWordHit};
pub use text::{Family, HAlign, TextRenderer, TextStyle, Weight};
