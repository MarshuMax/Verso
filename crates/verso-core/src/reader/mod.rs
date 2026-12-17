//! Reader logic shared by every Verso app.
pub mod hidden;
pub mod speed;
mod tap;
mod text;

pub use tap::{BOOKMARK_CORNER_MM, TapZones, Zone, bookmark_corner, bookmark_mark, tap_zone};
pub use text::TextMap;
