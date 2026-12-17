//! The app's sleep work as the library worker sees it: the worker runs it on
//! its own thread, between its other jobs, and publishes what it found. The
//! app's side is `sleep`.
use super::Book;
use std::path::PathBuf;

/// What the app does for its sleep screen.
pub trait SleepWork: Send {
    /// Prepares `book`'s sleep cover as the settings say now.
    fn cover(&self, book: &Book);
    /// Prepares the sleep pictures. `interrupted` is asked before each one;
    /// `publish` gets those ready so far.
    fn pass(&mut self, interrupted: &dyn Fn() -> bool, publish: &mut dyn FnMut(Pictures)) -> Outcome;
    /// Pictures prepared this session, for the log.
    fn prepared(&self) -> usize;
}

/// A picture ready to show: its file name, its prepared PNG and its
/// thumbnail. The thumbnail path is deterministic; the file may not exist
/// yet (readiness is the full PNG alone), and the picker draws an outline
/// cell for a missing one.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Ready {
    pub name: String,
    pub path: PathBuf,
    pub thumb: PathBuf,
}

/// What a pass found: the ready pictures in natural name order, how many
/// files couldn't be used, and how many subfolders were passed over (their
/// pictures are never used, so Settings says so).
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub struct Pictures {
    pub ready: Vec<Ready>,
    pub skipped: usize,
    pub subfolders: usize,
}

/// How a pass ended.
#[derive(Debug, PartialEq, Eq)]
pub enum Outcome {
    /// Show is Book cover, or the panel size is unknown: nothing was done.
    Off,
    /// Stopped before a picture, for other work; nothing was pruned.
    Interrupted,
    Done(Pictures),
}
