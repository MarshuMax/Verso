package app.versoreader.shared.test

import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.core.ReaderContents
import app.versoreader.shared.core.ReaderEvent
import app.versoreader.shared.core.ReaderLayout
import app.versoreader.shared.core.ReaderPage
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.core.ReaderSession
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/** An in-memory [ReaderSession]: pages are drawn at once, one part each. */
class FakeReaderSession(
    override val bookId: String,
    pages: Int = 10,
    private val onEnded: () -> Unit = {},
) : ReaderSession {
    override val layout = MutableStateFlow<ReaderLayout?>(
        ReaderLayout(
            generation = 1,
            title = "Book",
            authors = "Author",
            pages = pages,
            columns = 1,
            fixed = false,
            rtl = false,
            textColor = 0xFF000000,
            backgroundColor = 0xFFFFFFFF,
        ),
    )
    override val contents = MutableStateFlow<ReaderContents?>(null)
    override val page = MutableStateFlow<ReaderPage?>(pageAt(0))
    private val eventChannel = Channel<ReaderEvent>(Channel.UNLIMITED)
    override val events = eventChannel.receiveAsFlow()

    val presented = mutableListOf<ReaderPage>()
    val positions = mutableListOf<String>()
    val pageJumps = mutableListOf<Int>()
    val progressJumps = mutableListOf<Int>()
    val sizes = mutableListOf<ReaderScreen>()
    val covered = mutableListOf<Boolean>()
    val neighbourCalls = mutableListOf<Boolean>()
    val pixelRequests = mutableListOf<ReaderPage>()
    var settingsChanges = 0
    var inBackground = false
    var closed = false
    /** When set, the next turn reports this event instead of drawing the next page. */
    var failNextTurn: ReaderEvent? = null

    fun emit(event: ReaderEvent) {
        eventChannel.trySend(event)
    }

    fun pageAt(number: Int): ReaderPage? {
        val layout = layout.value ?: return null
        if (number !in 0 until layout.pages) return null
        val progress = number * 10_000 / layout.pages
        return ReaderPage(
            generation = layout.generation,
            revision = 0,
            page = number,
            part = 0,
            parts = 1,
            progress = progress,
            percent = progress / 100,
        )
    }

    override suspend fun turn(forward: Boolean): Boolean {
        val failure = failNextTurn
        if (failure != null) {
            failNextTurn = null
            emit(failure)
            return true
        }
        page.value = neighbour(forward) ?: return false
        return true
    }

    override suspend fun neighbour(forward: Boolean): ReaderPage? {
        neighbourCalls += forward
        return page.value?.let { pageAt(it.page + if (forward) 1 else -1) }
    }

    override suspend fun pixels(page: ReaderPage): PagePixels? {
        pixelRequests += page
        return if (page.generation == layout.value?.generation) {
            PagePixels(1, 1, byteArrayOf(0, 0, 0, -1))
        } else {
            null
        }
    }

    override fun goToPage(page: Int) {
        pageJumps += page
        pageAt(page)?.let { this.page.value = it }
    }

    override fun goToProgress(progress: Int) {
        progressJumps += progress
        layout.value?.let { goToPage((progress * it.pages / 10_000).coerceAtMost(it.pages - 1)) }
    }

    override fun goToPosition(position: String) {
        positions += position
    }

    override fun presented(page: ReaderPage) {
        if (page.generation == layout.value?.generation) presented += page
    }

    override fun setCovered(covered: Boolean) {
        this.covered += covered
    }

    override suspend fun background(): Boolean {
        inBackground = true
        return true
    }

    override fun foreground() {
        inBackground = false
    }

    override fun settingsChanged() {
        settingsChanges += 1
    }

    override fun resize(screen: ReaderScreen) {
        sizes += screen
    }

    override suspend fun close(): Boolean {
        finishClose()
        return true
    }

    override fun requestClose() = finishClose()

    private fun finishClose() {
        if (closed) return
        closed = true
        emit(ReaderEvent.Closed(saved = true))
        eventChannel.close()
        onEnded()
    }
}
