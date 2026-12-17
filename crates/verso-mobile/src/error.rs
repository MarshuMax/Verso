//! Typed errors crossing the phone bridge. Core code returns semantic errors;
//! the Kotlin UI words them in the app's language.

/// Why a bridge call failed.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum MobileError {
    #[error("io error: {message}")]
    Io { message: String },
    #[error("invalid description: {message}")]
    InvalidInput { message: String },
    #[error("invalid file descriptor: {message}")]
    InvalidFile { message: String },
    #[error("unknown book: {id}")]
    UnknownBook { id: String },
    #[error("library not ready")]
    NotReady,
    #[error("worker gone")]
    WorkerGone,
    #[error("object closed")]
    Closed,
    #[error("panic: {message}")]
    Panicked { message: String },
}

/// Why a book import didn't land in the library.
#[derive(Clone, Debug, PartialEq, Eq, thiserror::Error, uniffi::Error)]
pub enum ImportError {
    #[error("invalid file name")]
    InvalidName,
    #[error("unsupported book format")]
    UnsupportedFormat,
    #[error("file name too long")]
    NameTooLong,
    #[error("invalid book: {detail}")]
    InvalidBook { detail: String },
    #[error("book is too large")]
    TooLarge,
    #[error("hidden text file")]
    HiddenText,
    #[error("already in library")]
    Duplicate,
    #[error("not enough free space")]
    NoSpace,
    #[error("io error: {detail}")]
    Io { detail: String },
    #[error("worker gone")]
    WorkerGone,
}
