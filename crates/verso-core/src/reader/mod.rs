//! Reader logic shared by every Verso app.
pub mod annotations;
pub mod hidden;
pub mod language;
pub mod offer;
mod pages;
mod presented;
pub mod search;
pub mod selection;
pub mod speed;
pub mod status;
pub mod sync;
mod tap;
mod text;

pub use pages::{PageCache, Turning, shows, step_between};
pub use presented::{book_percent, main_progress, presented};
pub use tap::{BOOKMARK_CORNER_MM, TapZones, Zone, bookmark_corner, bookmark_mark, tap_zone};
pub use text::TextMap;
