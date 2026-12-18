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

/** A short reader notice for a failed page or layout, or a failed save. */
internal fun readerMessageSpec(message: ReaderMessage): MessageSpec = when (message) {
    ReaderMessage.PageFailed -> MessageSpec("reader-error-page-failed")
    ReaderMessage.Failed -> MessageSpec("reader-error-failed")
    ReaderMessage.SaveFailed -> MessageSpec("reader-error-save-failed")
    ReaderMessage.AnnotationsLoadFailed -> MessageSpec("reader-error-annotations-load-failed")
    ReaderMessage.AnnotationsSaveFailed -> MessageSpec("reader-error-annotations-save-failed")
}
