package app.versoreader.shared.core

import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import uniffi.verso_mobile.PagePixels as RustPagePixels
import uniffi.verso_mobile.ReaderContents as RustReaderContents
import uniffi.verso_mobile.ReaderEvent as RustReaderEvent
import uniffi.verso_mobile.ReaderFailure as RustReaderFailure
import uniffi.verso_mobile.ReaderLayout as RustReaderLayout
import uniffi.verso_mobile.ReaderPage as RustReaderPage
import uniffi.verso_mobile.ReaderScreen as RustReaderScreen
import uniffi.verso_mobile.ReaderSession as RustReaderSession

/**
 * [ReaderSession] over the UniFFI object, which only the bridge dispatcher
 * touches. [onEnded] runs there once the Rust session is gone.
 */
internal class AndroidReaderSession(
    override val bookId: String,
    handle: RustReaderSession,
    private val dispatcher: BridgeDispatcher,
    private val onEnded: (AndroidReaderSession) -> Unit,
) : ReaderSession {
    private var handle: RustReaderSession? = handle
    private val layoutFlow = MutableStateFlow<ReaderLayout?>(null)
    private val contentsFlow = MutableStateFlow<ReaderContents?>(null)
    private val pageFlow = MutableStateFlow<ReaderPage?>(null)
    // Events carry no pixels, so a slow collector costs little.
    private val eventChannel = Channel<ReaderEvent>(Channel.UNLIMITED)
    private val pendingFlushes = mutableMapOf<ULong, CompletableDeferred<Boolean>>()
    private val ended = CompletableDeferred<Boolean>()

    override val layout: StateFlow<ReaderLayout?> = layoutFlow.asStateFlow()
    override val contents: StateFlow<ReaderContents?> = contentsFlow.asStateFlow()
    override val page: StateFlow<ReaderPage?> = pageFlow.asStateFlow()
    override val events: Flow<ReaderEvent> = eventChannel.receiveAsFlow()

    override suspend fun turn(forward: Boolean): Boolean = ask("turn", false) { it.turn(forward) }

    override suspend fun neighbour(forward: Boolean): ReaderPage? =
        ask("neighbour", null) { it.neighbour(forward)?.toModel() }

    override suspend fun pixels(page: ReaderPage): PagePixels? = ask("pixels", null) {
        it.pixels(page.generation.toULong(), page.page.toUInt(), page.part.toUInt())?.toModel()
    }

    override fun goToPage(page: Int) = run("go_to_page") { it.goToPage(page.coerceAtLeast(0).toUInt()) }

    override fun goToProgress(progress: Int) =
        run("go_to_progress") { it.goToProgress(progress.coerceIn(0, 10_000).toUInt()) }

    override fun goToPosition(position: String) = run("go_to_position") { it.goToPosition(position) }

    override fun presented(page: ReaderPage) =
        run("presented") { it.presented(page.generation.toULong(), page.page.toUInt(), page.part.toUInt()) }

    override fun setCovered(covered: Boolean) = run("set_covered") { it.setCovered(covered) }

    override fun foreground() = run("foreground") { it.foreground() }

    override fun settingsChanged() = run("settings_changed") { it.settingsChanged() }

    override fun resize(screen: ReaderScreen) = run("resize") { it.resize(screen.toRust()) }

    override suspend fun background(): Boolean {
        val saved = CompletableDeferred<Boolean>()
        val posted = dispatcher.post {
            val request = handle?.let { attempt("background", null) { it.background() } }
            if (request == null) saved.complete(false) else pendingFlushes[request] = saved
        }
        return posted && saved.await()
    }

    override suspend fun close(): Boolean {
        // Nothing posted: the app is closing, which saves the book itself.
        val posted = dispatcher.post { handle?.let { attempt("close_book", Unit) { it.closeBook() } } }
        return (posted || ended.isCompleted) && ended.await()
    }

    override fun requestClose() = run("close_book") { it.closeBook() }

    /** Publishes Rust's events; runs on the dispatcher for every wake. */
    fun drain() {
        val handle = handle ?: return
        for (event in attempt("drain", emptyList()) { handle.drain() }) {
            when (event) {
                is RustReaderEvent.Layout -> layoutFlow.value = event.layout.toModel()
                is RustReaderEvent.Contents -> contentsFlow.value = event.contents.toModel()
                is RustReaderEvent.Page -> pageFlow.value = event.page.toModel()
                is RustReaderEvent.Flushed -> pendingFlushes.remove(event.requestId)?.complete(event.saved)
                is RustReaderEvent.NeighbourReady -> emit(ReaderEvent.NeighbourReady(event.page.toModel()))
                is RustReaderEvent.OpenFailed ->
                    emit(ReaderEvent.OpenFailed(event.reason.toModel(), event.detail))
                is RustReaderEvent.Failed -> emit(ReaderEvent.Failed(event.detail))
                is RustReaderEvent.PageFailed -> emit(ReaderEvent.PageFailed(event.page.toInt(), event.detail))
                is RustReaderEvent.SaveFailed -> emit(ReaderEvent.SaveFailed(event.detail))
                RustReaderEvent.SaveRecovered -> emit(ReaderEvent.SaveRecovered)
                RustReaderEvent.WorkerGone -> emit(ReaderEvent.WorkerGone)
                is RustReaderEvent.Closed -> end(event.saved)
                // Phases 22-23 wire these up to the reader UI.
                is RustReaderEvent.Annotations,
                is RustReaderEvent.AnnotationsLoadFailed,
                RustReaderEvent.AnnotationsSaved,
                is RustReaderEvent.AnnotationsSaveFailed,
                is RustReaderEvent.BookmarkFailed,
                is RustReaderEvent.AnnotationsExported,
                is RustReaderEvent.AnnotationsExportFailed,
                is RustReaderEvent.Selection,
                is RustReaderEvent.Search,
                is RustReaderEvent.Footnote,
                is RustReaderEvent.ExternalLink,
                is RustReaderEvent.LinkJump,
                is RustReaderEvent.Back,
                is RustReaderEvent.Image,
                is RustReaderEvent.ImageFailed,
                -> Unit
            }
        }
    }

    /**
     * Lets the Rust session go, on the dispatcher. One that isn't closed yet
     * saves first, and this waits for it.
     */
    fun end(saved: Boolean) {
        val handle = handle ?: return
        this.handle = null
        handle.close()
        pendingFlushes.values.forEach { it.complete(false) }
        pendingFlushes.clear()
        onEnded(this)
        emit(ReaderEvent.Closed(saved))
        eventChannel.close()
        ended.complete(saved)
    }

    private fun emit(event: ReaderEvent) {
        eventChannel.trySend(event)
    }

    /** Runs [block] on the dispatcher, whatever becomes of the caller. */
    private fun run(what: String, block: (RustReaderSession) -> Unit) {
        dispatcher.post { handle?.let { attempt(what, Unit) { block(it) } } }
    }

    /** Asks the session on the dispatcher; [none] when it is gone or fails. */
    private suspend fun <T> ask(what: String, none: T, block: (RustReaderSession) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val posted = dispatcher.post {
                if (continuation.isActive) {
                    continuation.resume(handle?.let { attempt(what, none) { block(it) } } ?: none)
                }
            }
            if (!posted && continuation.isActive) continuation.resume(none)
        }

    /** Catches everything, such as no memory for a page's pixels: the caller waits for an answer. */
    private fun <T> attempt(what: String, none: T, block: () -> T): T = try {
        block()
    } catch (e: Throwable) {
        VersoLog.e("ReaderSession", "$what failed: $e")
        none
    }
}

internal fun ReaderScreen.toRust() = RustReaderScreen(
    width = width.coerceAtLeast(0).toUInt(),
    height = height.coerceAtLeast(0).toUInt(),
    dpi = dpi.coerceAtLeast(0).toUInt(),
)

private fun RustReaderLayout.toModel() = ReaderLayout(
    generation = generation.toLong(),
    title = title,
    authors = authors,
    pages = pages.toInt(),
    columns = columns.toInt(),
    fixed = fixed,
    rtl = rtl,
    textColor = textColor.toLong(),
    backgroundColor = backgroundColor.toLong(),
)

private fun RustReaderContents.toModel() = ReaderContents(
    generation = generation.toLong(),
    pending = pending,
    entries = entries.map {
        ContentsEntry(title = it.title, level = it.level.toInt(), page = it.page.toInt(), position = it.position)
    },
)

private fun RustReaderPage.toModel() = ReaderPage(
    generation = generation.toLong(),
    revision = revision.toLong(),
    page = page.toInt(),
    part = part.toInt(),
    parts = parts.toInt(),
    progress = progress.toInt(),
    percent = percent.toInt(),
)

private fun RustPagePixels.toModel() = PagePixels(width = width.toInt(), height = height.toInt(), rgba = rgba)

private fun RustReaderFailure.toModel() = when (this) {
    RustReaderFailure.DRM -> ReaderFailure.Drm
    RustReaderFailure.PASSWORD -> ReaderFailure.Password
    RustReaderFailure.MISSING -> ReaderFailure.Missing
    RustReaderFailure.DAMAGED -> ReaderFailure.Damaged
    RustReaderFailure.STATE_UNREADABLE -> ReaderFailure.StateUnreadable
    RustReaderFailure.ENGINE -> ReaderFailure.Engine
}
