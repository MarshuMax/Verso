package app.versoreader.shared.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * One open book, over Rust's session. Calls run on the bridge dispatcher in
 * the order they are made. Page numbers count from 0 and belong to a layout
 * generation, so [page] and [contents] go with a [layout] of the same one.
 * Once [close] has answered, or [ReaderEvent.Closed] came, calls do nothing.
 */
interface ReaderSession {
    val bookId: String

    /** The latest layout; null until the book is laid out. */
    val layout: StateFlow<ReaderLayout?>

    /** The latest table of contents. */
    val contents: StateFlow<ReaderContents?>

    /** The page to show: turns and jumps set it once it is drawn; `revision` changes when it is redrawn. */
    val page: StateFlow<ReaderPage?>

    /** Everything else, kept in order for one collector; ends after [ReaderEvent.Closed]. */
    val events: Flow<ReaderEvent>

    /** Turns one page, or one part of a PDF page; false at either end of the book or while it is laid out. */
    suspend fun turn(forward: Boolean): Boolean

    /** The page a turn would land on, once it is drawn. */
    suspend fun neighbour(forward: Boolean): ReaderPage?

    /** Copies a drawn page's pixels; null when it isn't kept any more. */
    suspend fun pixels(page: ReaderPage): PagePixels?

    fun goToPage(page: Int)

    /** Jumps to a share of the book, in basis points (0..10000). */
    fun goToProgress(progress: Int)

    /** Jumps to a position, such as a [ContentsEntry]'s. */
    fun goToPosition(position: String)

    /**
     * [page] reached the screen and settled there. Only this saves the
     * reading place; a page of an old layout saves nothing.
     */
    fun presented(page: ReaderPage)

    /** Bars, a sheet or a dialog cover the page, so reading time stops. */
    fun setCovered(covered: Boolean)

    /** The app left the screen: saves everything; true once it is written, even if the caller is cancelled. */
    suspend fun background(): Boolean

    /** The app is back on screen. */
    fun foreground()

    /** The saved settings changed: a new [layout] follows when they touch the page. */
    fun settingsChanged()

    /** The page area has a new size; a new [layout] follows. */
    fun resize(screen: ReaderScreen)

    /** Saves and closes the book, even if the caller is cancelled; true once its place is written. */
    suspend fun close(): Boolean

    /**
     * Closes the book now without waiting; [close] waits for that close.
     * A cancelled view-model scope can still call this.
     */
    fun requestClose()
}

/** The page area in pixels and its density. */
data class ReaderScreen(val width: Int, val height: Int, val dpi: Int)

/** The result of [VersoCore.openReader]. */
sealed interface OpenReaderResult {
    /** The book is opening; one that can't be read says so in [ReaderEvent.OpenFailed]. */
    data class Opened(val session: ReaderSession) : OpenReaderResult

    /** The library isn't ready yet or the app is closing. */
    data object NotReady : OpenReaderResult
    data object UnknownBook : OpenReaderResult

    /** [bookId] is still open; close it first. */
    data class AlreadyOpen(val bookId: String) : OpenReaderResult
    data class Failed(val detail: String) : OpenReaderResult
}

/** The book as laid out now. */
data class ReaderLayout(
    val generation: Long,
    val title: String,
    val authors: String,
    val pages: Int,
    /** Book pages side by side on each page. */
    val columns: Int,
    /** A PDF or comic: text settings and themes don't apply. */
    val fixed: Boolean,
    /** The book turns pages right to left. */
    val rtl: Boolean,
    /** The colours pages are drawn in, as 0xAARRGGBB. */
    val textColor: Long,
    val backgroundColor: Long,
)

data class ContentsEntry(
    val title: String,
    val level: Int,
    val page: Int,
    val position: String,
)

data class ReaderContents(
    val generation: Long,
    /** A huge book's contents are still being worked out and follow. */
    val pending: Boolean,
    val entries: List<ContentsEntry>,
)

/** A drawn page, without its pixels. */
data class ReaderPage(
    val generation: Long,
    /** Grows whenever this page's pixels are drawn again, such as a new contrast or annotation paint. */
    val revision: Long,
    val page: Int,
    /** The part of a PDF page, of [parts]; books have one. */
    val part: Int,
    val parts: Int,
    /** Progress in basis points (0..10000). */
    val progress: Int,
    /** The percentage to show. */
    val percent: Int,
)

/** A page's opaque RGBA pixels, without row padding. */
class PagePixels(val width: Int, val height: Int, val rgba: ByteArray)

/** Why a book didn't open. */
enum class ReaderFailure { Drm, Password, Missing, Damaged, StateUnreadable, Engine }

sealed interface ReaderEvent {
    /** A page beside the shown one is drawn. */
    data class NeighbourReady(val page: ReaderPage) : ReaderEvent

    /** The book didn't open; [Closed] follows. */
    data class OpenFailed(val reason: ReaderFailure, val detail: String) : ReaderEvent

    /** A layout or jump failed; the book stays open. */
    data class Failed(val detail: String) : ReaderEvent
    data class PageFailed(val page: Int, val detail: String) : ReaderEvent

    /** The place couldn't be saved; it is tried again. */
    data class SaveFailed(val detail: String) : ReaderEvent
    data object SaveRecovered : ReaderEvent

    /** The session ended and another book can open. */
    data class Closed(val saved: Boolean) : ReaderEvent

    /** The reader's engine stopped; [Closed] follows. */
    data object WorkerGone : ReaderEvent
}
