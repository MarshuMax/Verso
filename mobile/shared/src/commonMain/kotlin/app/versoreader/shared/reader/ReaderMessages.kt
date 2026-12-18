package app.versoreader.shared.reader

import app.versoreader.shared.core.ReaderFailure
import app.versoreader.shared.imports.MessageSpec

/** The message for a book that didn't open; the wording lives in en.ftl. */
internal fun readerFailureSpec(reason: ReaderFailure): MessageSpec = when (reason) {
    ReaderFailure.Drm -> MessageSpec("reader-error-drm")
    ReaderFailure.Password -> MessageSpec("reader-error-password")
    ReaderFailure.Missing -> MessageSpec("reader-error-missing")
    ReaderFailure.Damaged -> MessageSpec("reader-error-damaged")
    ReaderFailure.StateUnreadable -> MessageSpec("reader-error-state-unreadable")
    ReaderFailure.Engine -> MessageSpec("reader-error-engine")
}
