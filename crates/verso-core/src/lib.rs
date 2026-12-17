//! Verso's shared core: the document engine, library, store, annotations,
//! dictionary, sync, OPDS, stats, online lookup, KOReader import, i18n
//! machinery, reader rules and the shared leaf helpers every Verso app uses.
//!
//! This crate never names an app, a platform or a screen.

pub mod device;
pub mod dictionary;
pub mod geom;
pub mod gfx;
pub mod lock;
pub mod network;
pub mod paths;
pub mod perf;
pub mod reader;
