//! Reader logic shared by every Verso app.
pub mod hidden;
pub mod offer;
mod pages;
mod presented;
pub mod speed;
pub mod status;
mod tap;
mod text;

pub use pages::{PageCache, Turning, shows};
pub use presented::{main_progress, presented};
pub use tap::{BOOKMARK_CORNER_MM, TapZones, Zone, bookmark_corner, bookmark_mark, tap_zone};
pub use text::TextMap;
