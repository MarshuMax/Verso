package app.versoreader.shared.reader

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.AnnotationItem
import app.versoreader.shared.core.AnnotationKind
import app.versoreader.shared.core.ContentsEntry
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.HighlightStyle
import app.versoreader.shared.core.OpenReaderResult
import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.ReaderContents
import app.versoreader.shared.core.ReaderEvent
import app.versoreader.shared.core.ReaderFailure
import app.versoreader.shared.core.ReaderLayout
import app.versoreader.shared.core.ReaderPage
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.core.ReaderSession
import app.versoreader.shared.core.SearchHitMark
import app.versoreader.shared.core.SearchSnapshot
import app.versoreader.shared.core.SelectionHandle
import app.versoreader.shared.core.Sharing
import app.versoreader.shared.core.Theme
import app.versoreader.shared.core.VersoCore
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A page with its decoded bitmap. */
data class ReaderPageImage(val page: ReaderPage, val bitmap: ImageBitmap?)

/** A turn in progress: [from] and [to] slide across the page area. */
data class ReaderSlide(
    val id: Long,
    val from: ReaderPageImage,
    val to: ReaderPageImage,
    /** Page progression forward (the next page in the book). */
    val forward: Boolean,
    /** Where the animation starts, 0..1; a swipe seeds it with how far the finger moved. */
    val initialProgress: Float,
)

/** A short reader message: a failed page or layout, a failed save, or annotations. */
enum class ReaderMessage {
    PageFailed, Failed, SaveFailed, AnnotationsLoadFailed, AnnotationsSaveFailed,
    BookmarkFailed, HighlightNotSaved, NoteNotSaved, StyleNotSaved, ExportFailed,
}

data class ReaderNotice(val id: Long, val message: ReaderMessage)

/** A bottom sheet over the reader page. */
enum class ReaderSheet { Contents, GoTo, Settings }

data class ReaderUiState(
    /** The reader screen should cover the library. */
    val visible: Boolean = false,
    val layout: ReaderLayout? = null,
    /** The page at rest; during a slide stays on the outgoing page until the slide finishes. */
    val page: ReaderPageImage? = null,
    val slide: ReaderSlide? = null,
    /** Drawn neighbours for swiping and next-turn prefetch. */
    val previous: ReaderPageImage? = null,
    val next: ReaderPageImage? = null,
    val barsVisible: Boolean = false,
    val sheet: ReaderSheet? = null,
    /** The in-book search over the page: results or the slim bar; null when closed. */
    val search: ReaderSearchUi? = null,
    /** The bound book's latest table of contents. */
    val contents: ReaderContents? = null,
    /** The saved phone settings; null until read. */
    val settings: PhoneSettings? = null,
    /** The book font families the engine registered, sorted. */
    val availableFonts: List<String> = emptyList(),
    val failure: ReaderFailure? = null,
    val notice: ReaderNotice? = null,
)

/**
 * One reader screen's state over the app-scoped [VersoCore.reader] session.
 * It opens and closes books, keeps at most the current page and its two
 * neighbours as bitmaps, serializes turns (a tap during a slide snaps it and
 * starts the next) and tells the session about a page only when it is settled
 * and visible.
 */
class ReaderViewModel(
    private val core: VersoCore,
    private val platform: PageDecoder,
    sharing: Sharing,
) : ViewModel() {
    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val annotationController = ReaderAnnotationsController(
        sharing = sharing,
        scope = viewModelScope,
        onNoteEditorCovered = ::onNoteEditorCovered,
        onNotice = ::showNotice,
    )

    /** Selection, annotations and their menus over the page. */
    val annotations: StateFlow<ReaderAnnotationUi> = annotationController.ui

    private data class PageKey(val generation: Long, val page: Int, val part: Int)

    private data class CachedFrame(
        val frame: ReaderPageImage,
        val revision: Long,
        val copyNanos: Long,
        val decodeNanos: Long,
    )

    private data class TurnRequest(
        val forward: Boolean,
        val initialProgress: Float,
        val tapMark: TimeSource.Monotonic.ValueTimeMark,
    )

    private class SlideTiming(
        val tapMark: TimeSource.Monotonic.ValueTimeMark,
        val copyNanos: Long,
        val decodeNanos: Long,
        val page: ReaderPage,
    ) {
        var firstFrameNanos: Long? = null
    }

    private data class OpenRequest(val bookId: String, val screen: ReaderScreen)

    private var bound: ReaderSession? = null
    private val sessionJobs = mutableListOf<Job>()
    private val openRequests = Channel<OpenRequest>(Channel.UNLIMITED)
    private var openInProgress = false
    private var latestScreen: ReaderScreen? = null
    private var sessionOpenedScreen: ReaderScreen? = null
    private var leaving = false
    private var saveFailureReported = false
    private var noticeSequence = 0L
    private val settingsLock = Mutex()
    /** Highest search snapshot id seen; older snapshots never come back. */
    private var highestSearchId = 0L
    /** The search id currently shown in [ReaderUiState.search], or null while awaiting a new one. */
    private var activeSearchId: Long? = null

    private val cache = LinkedHashMap<PageKey, CachedFrame>()
    private var desiredKeys: Set<PageKey> = emptySet()
    private var neighbourPrev: PageKey? = null
    private var neighbourNext: PageKey? = null
    private var prefetchToken = 0L
    private var prefetchJob: Job? = null

    private var current: ReaderPageImage? = null
    private var slide: ReaderSlide? = null
    private var slideTiming: SlideTiming? = null
    private var slideSequence = 0L
    private var presented: Pair<PageKey, Long>? = null

    private val pendingTurns = ArrayDeque<TurnRequest>()
    private var turnJob: Job? = null
    private var turnWaiter: CompletableDeferred<Unit>? = null
    private var turnWaiterBefore: PageKey? = null
    private var activeTurn: TurnRequest? = null

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            for (request in openRequests) handleOpen(request)
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.reader.collect { session ->
                if (session != null) {
                    bindSession(session)
                } else if (bound != null) {
                    unbindSession(keepVisible = openInProgress)
                }
            }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { loadSettings() }
    }

    /** Opens [bookId], closing a different open book first. */
    fun open(bookId: String, screen: ReaderScreen) {
        latestScreen = screen
        _state.update { it.copy(visible = true, failure = null) }
        openRequests.trySend(OpenRequest(bookId, screen))
    }

    private suspend fun handleOpen(request: OpenRequest) {
        openInProgress = true
        try {
            val existing = core.reader.value
            if (existing != null && existing.bookId == request.bookId && !leaving) {
                latestScreen = request.screen
                bindSession(existing)
                _state.update { it.copy(visible = true) }
                return
            }
            if (existing != null) {
                closeForSwitch(existing)
            }
            var attempts = 0
            while (true) {
                val screen = latestScreen ?: request.screen
                when (val result = core.openReader(request.bookId, screen)) {
                    is OpenReaderResult.Opened -> {
                        bindSession(result.session, screen)
                        _state.update { it.copy(visible = true) }
                        return
                    }
                    is OpenReaderResult.AlreadyOpen -> {
                        val open = core.reader.value
                        if (open != null && open.bookId == request.bookId) {
                            bindSession(open)
                            _state.update { it.copy(visible = true) }
                            return
                        }
                        if (open != null && attempts++ < 2) {
                            closeForSwitch(open)
                            continue
                        }
                        failOpen(ReaderFailure.Engine, "already open: ${result.bookId}")
                        return
                    }
                    OpenReaderResult.NotReady -> {
                        failOpen(ReaderFailure.Engine, "library not ready")
                        return
                    }
                    OpenReaderResult.UnknownBook -> {
                        failOpen(ReaderFailure.Missing, "unknown book ${request.bookId}")
                        return
                    }
                    is OpenReaderResult.Failed -> {
                        failOpen(ReaderFailure.Engine, result.detail)
                        return
                    }
                }
            }
        } finally {
            openInProgress = false
        }
    }

    private suspend fun closeForSwitch(session: ReaderSession) {
        try {
            session.close()
        } catch (e: CancellationException) {
            session.requestClose()
            throw e
        }
        if (bound === session) unbindSession(keepVisible = true)
    }

    private fun failOpen(reason: ReaderFailure, detail: String) {
        platform.logDebug("Reader", "open failed: $reason ($detail)")
        pendingTurns.clear()
        turnJob?.cancel()
        turnJob = null
        _state.update {
            it.copy(visible = false, failure = reason, barsVisible = false, sheet = null, search = null, contents = null)
        }
    }

    /** The book is closing for good or for a switch; the app leaves the reader. */
    fun leave() {
        val session = bound ?: core.reader.value
        leaving = true
        pendingTurns.clear()
        turnJob?.cancel()
        turnJob = null
        activeSearchId = null
        _state.update { it.copy(visible = false, barsVisible = false, sheet = null, search = null) }
        if (session == null) return
        viewModelScope.launch {
            try {
                session.close()
            } catch (e: CancellationException) {
                session.requestClose()
                throw e
            }
        }
    }

    /** The page area changed size (rotation, split screen), even while a book is still opening. */
    fun resize(screen: ReaderScreen) {
        latestScreen = screen
        val session = bound ?: return
        if (sessionOpenedScreen == screen) return
        sessionOpenedScreen = screen
        session.resize(screen)
    }

    /**
     * A tap across the page area: a selection, its menu or a highlight menu
     * consumes it; otherwise a painted highlight opens its menu, and the
     * left/right zones turn (mirrored for rtl) while the middle toggles bars.
     */
    fun onTap(zoneFraction: Float, pageX: Int, pageY: Int) {
        val current = annotationController.ui.value
        if (current.noteEditor != null) return
        if (current.selection != null || current.selectionMenu) {
            annotationController.dismissSelection()
            return
        }
        if (current.highlightMenu != null) {
            annotationController.closeHighlightMenu()
            return
        }
        val session = bound
        val hasHighlights = current.annotations?.items?.any { it.kind == AnnotationKind.Highlight } == true
        if (session == null || !hasHighlights) {
            performTap(zoneFraction)
            return
        }
        viewModelScope.launch {
            val hit = try {
                session.annotationAt(pageX, pageY)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                null
            }
            if (bound !== session) return@launch
            val state = annotationController.ui.value
            if (state.selection != null || state.selectionMenu || state.highlightMenu != null) return@launch
            if (hit != null) {
                annotationController.openHighlightMenu(hit, pageX, pageY)
            } else {
                performTap(zoneFraction)
            }
        }
    }

    private fun performTap(zoneFraction: Float) {
        val layout = _state.value.layout
        if (layout == null) {
            if (zoneFraction >= 1f / 3f && zoneFraction <= 2f / 3f) toggleBars()
            return
        }
        when {
            zoneFraction < 1f / 3f -> turn(forward = layout.rtl)
            zoneFraction > 2f / 3f -> turn(forward = !layout.rtl)
            else -> toggleBars()
        }
    }

    /** Starts a long-press selection touch at page pixel (x, y). */
    fun startSelection(x: Int, y: Int) = annotationController.startSelectionTouch(x, y)

    /** Moves the selection's dragged end to page pixel (x, y). */
    fun dragSelection(x: Int, y: Int) = annotationController.dragSelection(x, y)

    /** Ends the touch holding the selection; its menu shows once released. */
    fun endSelectionTouch() = annotationController.endSelectionTouch()

    /** Starts dragging [handle] of the active selection. */
    fun beginHandleDrag(handle: SelectionHandle) = annotationController.beginHandleDrag(handle)

    /** Clears the active selection. */
    fun dismissSelection() = annotationController.dismissSelection()

    fun highlightSelection() = annotationController.highlightSelection()

    fun copySelection() = annotationController.copySelection()

    fun shareSelection() = annotationController.shareSelection()

    fun openSelectionNote() = annotationController.openSelectionNote()

    fun dismissHighlightMenu() = annotationController.closeHighlightMenu()

    fun changeHighlightStyle(style: HighlightStyle) = annotationController.changeHighlightStyle(style)

    fun changeHighlightColor(color: HighlightColor) = annotationController.changeHighlightColor(color)

    fun copyHighlight() = annotationController.copyHighlight()

    fun shareHighlight() = annotationController.shareHighlight()

    fun deleteHighlight() = annotationController.deleteHighlight()

    fun openHighlightNote() = annotationController.openHighlightNote()

    fun updateNoteDraft(text: String) = annotationController.updateNoteDraft(text)

    fun saveNote() = annotationController.saveNote()

    fun cancelNote() = annotationController.cancelNote()

    /** Toggles the bookmark on the displayed page; a noted bookmark asks first. */
    fun toggleBookmark() {
        val page = _state.value.page?.page?.page ?: return
        annotationController.toggleBookmark(page)
    }

    fun confirmBookmarkRemoval() = annotationController.confirmBookmarkRemoval()

    fun dismissBookmarkConfirm() = annotationController.dismissBookmarkConfirm()

    fun exportAnnotations() = annotationController.exportAnnotations()

    /** Jumps to a highlight or bookmark by position or page and closes the sheet. */
    fun selectAnnotation(item: AnnotationItem) {
        if (item.startPosition.isEmpty() && item.page == null) return
        val session = prepareJump() ?: return
        if (item.startPosition.isNotEmpty()) {
            session.goToPosition(item.startPosition)
        } else {
            session.goToPage(item.page!!.coerceAtLeast(0))
        }
        finishJump()
    }

    fun editAnnotationNote(item: AnnotationItem) = annotationController.openAnnotationNote(item)

    fun shareAnnotation(item: AnnotationItem) = annotationController.shareAnnotation(item)

    fun deleteAnnotation(item: AnnotationItem) = annotationController.deleteAnnotation(item)

    private fun onNoteEditorCovered(covered: Boolean) {
        val session = bound ?: return
        val current = _state.value
        if (current.barsVisible || current.sheet != null) return
        session.setCovered(covered)
    }

    fun toggleBars() {
        val current = _state.value
        if (current.sheet != null) {
            dismissSheet()
            return
        }
        val visible = !current.barsVisible
        _state.update { it.copy(barsVisible = visible) }
        bound?.setCovered(visible)
    }

    fun openContents() = openSheet(ReaderSheet.Contents)

    fun openGoTo() = openSheet(ReaderSheet.GoTo)

    fun openSettingsSheet() {
        openSheet(ReaderSheet.Settings)
        refreshFonts()
    }

    fun dismissSheet() {
        val current = _state.value
        if (current.sheet == null) return
        _state.update { it.copy(sheet = null) }
        if (!current.barsVisible) bound?.setCovered(false)
    }

    /** Opens the in-book search results screen, covering the page like a sheet. */
    fun openSearch() {
        if (leaving) return
        val current = _state.value
        if (current.search != null) return
        annotationController.dismissSelection()
        annotationController.closeMenus()
        val wasCovered = current.barsVisible || current.sheet != null
        activeSearchId = null
        _state.update {
            it.copy(search = ReaderSearchUi(), sheet = null, barsVisible = true)
        }
        if (!wasCovered) bound?.setCovered(true)
    }

    /** Starts [query] (a blank one does nothing), clearing the old results at once. */
    fun submitSearch(query: String) {
        if (query.isBlank() || leaving) return
        val session = bound ?: return
        val current = _state.value
        val search = current.search ?: return
        if (search.view != ReaderSearchView.Results) return
        activeSearchId = null
        _state.update { state ->
            val ui = state.search ?: return@update state
            state.copy(
                search = ui.copy(
                    query = query.trim(),
                    snapshot = null,
                    current = null,
                    view = ReaderSearchView.Results,
                    mark = null,
                ),
            )
        }
        session.search(query)
    }

    /** Closes the search screen or slim bar and clears the search in Rust. */
    fun closeSearch() {
        val current = _state.value
        val search = current.search ?: return
        val fromBar = search.view == ReaderSearchView.Bar
        activeSearchId = null
        val bars = if (fromBar) false else current.barsVisible
        _state.update { it.copy(search = null, barsVisible = bars) }
        bound?.clearSearch()
        if (!bars && current.sheet == null) bound?.setCovered(false)
    }

    /** Opens match [index] of the results, hiding them behind the slim search bar. */
    fun openSearchResult(index: Int) {
        val current = _state.value
        val search = current.search ?: return
        if (search.view != ReaderSearchView.Results) return
        val snapshot = search.snapshot ?: return
        val searchId = activeSearchId ?: return
        if (snapshot.id != searchId || index !in snapshot.matches.indices) return
        val session = prepareJump() ?: return
        _state.update { state ->
            val ui = state.search ?: return@update state
            state.copy(
                search = ui.copy(view = ReaderSearchView.Bar, current = index, mark = null),
                barsVisible = false,
                sheet = null,
            )
        }
        viewModelScope.launch {
            val moved = searchJump(session, searchId, index)
            if (!moved && bound === session) {
                val ui = _state.value.search
                if (ui != null && ui.view == ReaderSearchView.Bar && ui.current == index) closeSearch()
            }
        }
    }

    /** Moves to the previous search hit; stops at the first. */
    fun previousSearchHit() = stepSearch(-1)

    /** Moves to the next search hit; stops at the last. */
    fun nextSearchHit() = stepSearch(1)

    private fun stepSearch(delta: Int) {
        val current = _state.value
        val search = current.search ?: return
        if (search.view != ReaderSearchView.Bar) return
        val snapshot = search.snapshot ?: return
        val searchId = activeSearchId ?: return
        if (snapshot.id != searchId) return
        val from = search.current ?: return
        val target = from + delta
        if (target !in snapshot.matches.indices) return
        val session = prepareJump() ?: return
        _state.update { state ->
            val ui = state.search ?: return@update state
            if (ui.view != ReaderSearchView.Bar) state else state.copy(search = ui.copy(current = target, mark = null))
        }
        viewModelScope.launch {
            val moved = searchJump(session, searchId, target)
            if (!moved && bound === session) {
                val ui = _state.value.search
                if (ui != null && ui.view == ReaderSearchView.Bar && ui.current == target && activeSearchId == searchId) {
                    _state.update { state ->
                        val currentUi = state.search ?: return@update state
                        state.copy(search = currentUi.copy(current = from))
                    }
                }
            }
        }
    }

    private suspend fun searchJump(session: ReaderSession, searchId: Long, index: Int): Boolean = try {
        session.goToSearchHit(searchId, index)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        platform.logDebug("Reader", "search hit jump failed: $e")
        false
    }

    private fun onSearchSnapshot(snapshot: SearchSnapshot) {
        if (snapshot.id < highestSearchId) return
        val active = activeSearchId
        if (active == snapshot.id) {
            if (snapshot.query.isEmpty()) {
                closeSearchFromRust()
                return
            }
            _state.update { state ->
                val search = state.search ?: return@update state
                state.copy(search = search.copy(query = snapshot.query, snapshot = snapshot))
            }
            return
        }
        if (snapshot.id <= highestSearchId) return
        highestSearchId = snapshot.id
        if (snapshot.query.isEmpty()) {
            closeSearchFromRust()
            return
        }
        if (_state.value.search == null) return
        activeSearchId = snapshot.id
        _state.update { state ->
            val search = state.search ?: return@update state
            state.copy(
                search = search.copy(
                    query = snapshot.query,
                    snapshot = snapshot,
                    current = null,
                    view = ReaderSearchView.Results,
                    mark = null,
                ),
            )
        }
    }

    private fun onSearchHitMark(mark: SearchHitMark) {
        val search = _state.value.search ?: return
        if (mark.searchId != activeSearchId || search.view != ReaderSearchView.Bar) return
        if (mark.index != search.current) return
        val snapshot = search.snapshot ?: return
        if (mark.generation != snapshot.generation) return
        _state.update { state ->
            val ui = state.search ?: return@update state
            if (ui.view != ReaderSearchView.Bar || ui.current != mark.index) state else state.copy(search = ui.copy(mark = mark))
        }
    }

    /** Rust cleared the search (a relayout reset it); put the page's reading UI back. */
    private fun closeSearchFromRust() {
        val current = _state.value
        val search = current.search
        activeSearchId = null
        if (search == null) return
        val fromBar = search.view == ReaderSearchView.Bar
        val bars = if (fromBar) false else current.barsVisible
        _state.update { it.copy(search = null, barsVisible = bars) }
        if (!bars && current.sheet == null) bound?.setCovered(false)
    }

    private fun openSheet(sheet: ReaderSheet) {
        if (leaving) return
        val current = _state.value
        if (current.sheet == sheet) return
        annotationController.closeMenus()
        val wasCovered = current.barsVisible || current.sheet != null
        _state.update { it.copy(sheet = sheet, barsVisible = true) }
        if (!wasCovered) bound?.setCovered(true)
    }

    private fun refreshFonts() {
        viewModelScope.launch {
            val fonts = core.availableFonts()
            _state.update { it.copy(availableFonts = fonts) }
        }
    }

    /** Changes the reading theme, saves it and lays the book out again once. */
    fun setTheme(theme: Theme) = editSettings { it.copy(theme = theme) }

    fun setFont(font: String) = editSettings { it.copy(typography = it.typography.copy(font = font)) }

    fun setFontSize(sizePt: Float) = editSettings {
        it.copy(typography = it.typography.copy(sizePt = sizePt.coerceIn(6f, 48f)))
    }

    fun setLineSpacing(lineSpacing: Int) = editSettings {
        it.copy(typography = it.typography.copy(lineSpacing = lineSpacing.coerceIn(90, 200)))
    }

    fun setMargins(mm: Int) = editSettings {
        it.copy(pageLayout = it.pageLayout.copy(marginsSides = mm.coerceIn(2, 20)))
    }

    private fun editSettings(transform: (PhoneSettings) -> PhoneSettings) {
        if (_state.value.layout?.fixed == true) return
        viewModelScope.launch {
            settingsLock.withLock {
                if (_state.value.layout?.fixed == true) return@withLock
                val current = _state.value.settings ?: core.settings() ?: return@withLock
                val updated = transform(current)
                if (updated == current) return@withLock
                val saved = core.updateSettings(updated) ?: return@withLock
                _state.update { it.copy(settings = saved) }
                bound?.settingsChanged()
            }
        }
    }

    private suspend fun loadSettings() {
        settingsLock.withLock {
            if (_state.value.settings != null) return@withLock
            val loaded = core.settings() ?: return@withLock
            _state.update { if (it.settings == null) it.copy(settings = loaded) else it }
        }
    }

    fun dismissFailure() {
        _state.update { it.copy(failure = null) }
    }

    fun turn(forward: Boolean, initialProgress: Float = 0f) {
        val session = bound ?: return
        if (leaving || session.layout.value == null) return
        annotationController.onTurnStarted()
        if (_state.value.barsVisible) {
            _state.update { it.copy(barsVisible = false) }
            session.setCovered(false)
        }
        pendingTurns.addLast(
            TurnRequest(
                forward = forward,
                initialProgress = initialProgress.coerceIn(0f, 1f),
                tapMark = TimeSource.Monotonic.markNow(),
            ),
        )
        // A tap during a slide finishes it at once; the next slide starts from its target.
        if (slide != null) snapshotSlide()
        if (turnJob?.isActive != true) {
            val job = viewModelScope.launch { processTurns(session) }
            turnJob = job
        }
    }

    private suspend fun processTurns(session: ReaderSession) {
        val thisJob = coroutineContext[Job]
        try {
            while (pendingTurns.isNotEmpty() && bound === session) {
                val request = pendingTurns.removeFirst()
                if (slide != null) snapshotSlide()
                val before = (slide?.to?.page ?: current?.page)?.let(::keyOf)
                val waiter = CompletableDeferred<Unit>()
                turnWaiter = waiter
                turnWaiterBefore = before
                activeTurn = request
                val moved = session.turn(request.forward)
                if (bound !== session) return
                if (!moved) {
                    if (turnWaiter === waiter) {
                        turnWaiter = null
                        turnWaiterBefore = null
                    }
                    activeTurn = null
                    presentIfSettled()
                    continue
                }
                try {
                    waiter.await()
                } finally {
                    if (turnWaiter === waiter) {
                        turnWaiter = null
                        turnWaiterBefore = null
                    }
                    activeTurn = null
                }
            }
        } finally {
            if (turnJob === thisJob) turnJob = null
        }
    }

    fun goToProgress(progress: Int) {
        val session = prepareJump() ?: return
        session.goToProgress(progress.coerceIn(0, 10_000))
    }

    /** Moves to the 1-based [page]; false when it isn't a page of the current layout. */
    fun goToPage(page: Int): Boolean {
        val layout = _state.value.layout ?: return false
        if (page !in 1..layout.pages) return false
        val session = prepareJump() ?: return false
        session.goToPage(page - 1)
        finishJump()
        return true
    }

    /** Moves to a 1-based page typed by the user; false when it isn't valid. */
    fun goToPage(input: String): Boolean = input.trim().toIntOrNull()?.let(::goToPage) ?: false

    /** Moves to [percent] (0..100) of the book; false outside that range. */
    fun goToPercent(percent: Int): Boolean {
        if (_state.value.layout == null) return false
        if (percent !in 0..100) return false
        val session = prepareJump() ?: return false
        session.goToProgress(percent * 100)
        finishJump()
        return true
    }

    /** Moves to a percentage typed by the user; false when it isn't valid. */
    fun goToPercent(input: String): Boolean = input.trim().toIntOrNull()?.let(::goToPercent) ?: false

    /** Jumps to a contents entry by position, or by page when it has none, and closes the sheet. */
    fun selectContentsEntry(entry: ContentsEntry) {
        val session = prepareJump() ?: return
        if (entry.position.isNotEmpty()) {
            session.goToPosition(entry.position)
        } else {
            session.goToPage(entry.page.coerceAtLeast(0))
        }
        finishJump()
    }

    private fun prepareJump(): ReaderSession? {
        val session = bound ?: return null
        if (leaving) return null
        pendingTurns.clear()
        turnJob?.cancel()
        turnJob = null
        turnWaiter = null
        turnWaiterBefore = null
        activeTurn = null
        if (slide != null) snapshotSlide()
        presented = null
        return session
    }

    /** Returns to the page with the bars and any sheet hidden. */
    private fun finishJump() {
        val current = _state.value
        val wasCovered = current.barsVisible || current.sheet != null
        _state.update { it.copy(sheet = null, barsVisible = false) }
        if (wasCovered) bound?.setCovered(false)
    }

    fun onSlideFrame(id: Long) {
        val timing = slideTiming ?: return
        if (slide?.id != id) return
        if (timing.firstFrameNanos == null) {
            timing.firstFrameNanos = timing.tapMark.elapsedNow().inWholeNanoseconds
        }
    }

    fun onSlideFinished(id: Long) {
        val active = slide ?: return
        if (active.id != id) return
        val timing = slideTiming
        slide = null
        slideTiming = null
        current = active.to
        publishState()
        timing?.let(::logTurn)
        presentIfSettled()
    }

    private fun snapshotSlide() {
        val active = slide ?: return
        slide = null
        slideTiming = null
        current = active.to
        publishState()
    }

    private fun logTurn(timing: SlideTiming) {
        val settled = timing.tapMark.elapsedNow().inWholeNanoseconds
        val first = timing.firstFrameNanos?.let(::ms) ?: "n/a"
        platform.logDebug(
            "ReaderPerf",
            "turn page=${timing.page.page} first=${first}ms settle=${ms(settled)}ms " +
                "copy=${ms(timing.copyNanos)}ms decode=${ms(timing.decodeNanos)}ms",
        )
    }

    private fun ms(nanos: Long): String {
        val tenths = (nanos.coerceAtLeast(0) + 50_000) / 100_000
        return "${tenths / 10}.${tenths % 10}"
    }

    private fun bindSession(session: ReaderSession, openedScreen: ReaderScreen? = null) {
        if (bound === session) {
            if (!_state.value.visible) _state.update { it.copy(visible = true) }
            resizeBoundToLatest(session)
            return
        }
        teardownSession()
        bound = session
        annotationController.bind(session)
        leaving = false
        sessionOpenedScreen = openedScreen
        _state.update { it.copy(visible = true, barsVisible = false, sheet = null) }
        if (_state.value.settings == null) viewModelScope.launch { loadSettings() }
        resizeBoundToLatest(session)
        sessionJobs += viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.layout.collect { layout ->
                if (layout != null && bound === session) onLayout(session, layout)
            }
        }
        val pages = Channel<ReaderPage>(Channel.UNLIMITED)
        sessionJobs += viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            for (page in pages) {
                if (bound === session) handlePage(session, page)
            }
        }
        sessionJobs += viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.page.collect { page ->
                if (page != null && bound === session) pages.trySend(page)
            }
        }
        sessionJobs += viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.contents.collect { contents ->
                if (bound === session) _state.update { it.copy(contents = contents) }
            }
        }
        sessionJobs += viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            session.events.collect { event ->
                if (bound === session) onEvent(session, event)
            }
        }
    }

    private fun resizeBoundToLatest(session: ReaderSession) {
        val screen = latestScreen ?: return
        if (sessionOpenedScreen == screen) return
        sessionOpenedScreen = screen
        session.resize(screen)
    }

    private fun teardownSession() {
        bound = null
        activeSearchId = null
        highestSearchId = 0
        annotationController.unbind()
        sessionJobs.forEach { it.cancel() }
        sessionJobs.clear()
        turnJob?.cancel()
        turnJob = null
        turnWaiter = null
        turnWaiterBefore = null
        activeTurn = null
        pendingTurns.clear()
        prefetchJob?.cancel()
        prefetchJob = null
        prefetchToken++
        slide = null
        slideTiming = null
        current = null
        sessionOpenedScreen = null
        saveFailureReported = false
        cache.clear()
        desiredKeys = emptySet()
        neighbourPrev = null
        neighbourNext = null
        presented = null
        _state.update {
            it.copy(
                layout = null,
                page = null,
                slide = null,
                previous = null,
                next = null,
                barsVisible = false,
                sheet = null,
                search = null,
                contents = null,
                notice = null,
            )
        }
    }

    private fun unbindSession(keepVisible: Boolean) {
        teardownSession()
        if (!keepVisible && !openInProgress) {
            _state.update { it.copy(visible = false) }
        }
    }

    private fun onEvent(session: ReaderSession, event: ReaderEvent) {
        when (event) {
            is ReaderEvent.NeighbourReady -> {
                val target = slide?.to?.page ?: current?.page ?: return
                if (event.page.generation == target.generation) requestNeighbours(session, target)
            }
            is ReaderEvent.OpenFailed -> {
                platform.logDebug("Reader", "open failed: ${event.reason} (${event.detail})")
                activeSearchId = null
                _state.update {
                    it.copy(
                        visible = false,
                        failure = event.reason,
                        barsVisible = false,
                        sheet = null,
                        search = null,
                        contents = null,
                    )
                }
                session.requestClose()
            }
            is ReaderEvent.Failed -> {
                platform.logDebug("Reader", "reader failed: ${event.detail}")
                releaseTurnWaiter()
                showNotice(ReaderMessage.Failed)
            }
            is ReaderEvent.PageFailed -> {
                platform.logDebug("Reader", "page ${event.page} failed: ${event.detail}")
                releaseTurnWaiter()
                showNotice(ReaderMessage.PageFailed)
            }
            is ReaderEvent.SaveFailed -> {
                platform.logDebug("Reader", "save failed: ${event.detail}")
                if (!saveFailureReported) {
                    saveFailureReported = true
                    showNotice(ReaderMessage.SaveFailed)
                }
            }
            ReaderEvent.SaveRecovered -> saveFailureReported = false
            is ReaderEvent.Annotations -> annotationController.onEvent(event)
            is ReaderEvent.Selection -> annotationController.onEvent(event)
            is ReaderEvent.Search -> onSearchSnapshot(event.search)
            is ReaderEvent.SearchHit -> onSearchHitMark(event.hit)
            is ReaderEvent.AnnotationsLoadFailed -> {
                platform.logDebug("Reader", "annotations load failed: ${event.detail}")
                annotationController.onAnnotationsLoadFailed()
                showNotice(ReaderMessage.AnnotationsLoadFailed)
            }
            is ReaderEvent.AnnotationsSaveFailed -> {
                platform.logDebug("Reader", "annotations save failed: ${event.detail}")
                showNotice(ReaderMessage.AnnotationsSaveFailed)
            }
            is ReaderEvent.BookmarkFailed -> {
                platform.logDebug("Reader", "bookmark failed: ${event.detail}")
                showNotice(ReaderMessage.BookmarkFailed)
            }
            is ReaderEvent.AnnotationsExported -> annotationController.onExported(event.path)
            is ReaderEvent.AnnotationsExportFailed -> {
                platform.logDebug("Reader", "annotations export failed: ${event.detail}")
                annotationController.onExportFailed()
                showNotice(ReaderMessage.ExportFailed)
            }
            is ReaderEvent.Closed -> {}
            ReaderEvent.WorkerGone -> {
                platform.logDebug("Reader", "reader worker gone")
                releaseTurnWaiter()
            }
        }
    }

    private fun releaseTurnWaiter() {
        val waiter = turnWaiter ?: return
        turnWaiter = null
        turnWaiterBefore = null
        activeTurn = null
        waiter.complete(Unit)
    }

    private fun showNotice(message: ReaderMessage) {
        _state.update { it.copy(notice = ReaderNotice(++noticeSequence, message)) }
    }

    fun noticeShown(id: Long) {
        _state.update { if (it.notice?.id == id) it.copy(notice = null) else it }
    }

    private fun onLayout(session: ReaderSession, layout: ReaderLayout) {
        val previous = _state.value.layout
        if (previous?.generation != layout.generation) {
            annotationController.onLayoutChanged(layout.generation)
            // A relayout clears the search in Rust; show nothing from the old pages.
            activeSearchId = null
            if (_state.value.search != null) closeSearchFromRust()
            pendingTurns.clear()
            turnJob?.cancel()
            turnJob = null
            turnWaiter = null
            turnWaiterBefore = null
            activeTurn = null
            prefetchJob?.cancel()
            prefetchJob = null
            prefetchToken++
            slide = null
            slideTiming = null
            cache.clear()
            desiredKeys = emptySet()
            neighbourPrev = null
            neighbourNext = null
            presented = null
            publishNeighbours()
            _state.update { it.copy(layout = layout, slide = null, previous = null, next = null) }
        } else {
            _state.update { it.copy(layout = layout) }
        }
        if (_state.value.availableFonts.isEmpty()) refreshFonts()
    }

    private suspend fun handlePage(session: ReaderSession, page: ReaderPage) {
        if (bound !== session) return
        val layoutNow = session.layout.value ?: return
        if (layoutNow.generation != page.generation) return
        if (_state.value.layout?.generation != layoutNow.generation) onLayout(session, layoutNow)
        val key = keyOf(page)
        val shown = current
        if (shown != null && keyOf(shown.page) == key) {
            if (shown.page.revision == page.revision) {
                if (shown.page != page) {
                    current = shown.copy(page = page)
                    if (slide != null) {
                        slide = slide?.let {
                            it.copy(
                                from = if (keyOf(it.from.page) == key) it.from.copy(page = page) else it.from,
                                to = if (keyOf(it.to.page) == key) it.to.copy(page = page) else it.to,
                            )
                        }
                    }
                    publishState()
                }
                return
            }
            val loaded = loadPageImage(session, page) ?: return
            if (bound !== session) return
            cache[key] = loaded
            if (current != null && keyOf(current!!.page) == key) current = loaded.frame
            if (slide != null) {
                slide = slide?.let {
                    it.copy(
                        from = if (keyOf(it.from.page) == key) loaded.frame else it.from,
                        to = if (keyOf(it.to.page) == key) loaded.frame else it.to,
                    )
                }
            }
            publishState()
            publishNeighbours()
            presentIfSettled()
            return
        }
        val loaded = loadPageImage(session, page)
        if (bound !== session) return
        if (loaded == null) {
            platform.logDebug("Reader", "no pixels for page ${page.page} of generation ${page.generation}")
            releaseTurnWaiter()
            showNotice(ReaderMessage.PageFailed)
            return
        }
        val waiter = turnWaiter
        val completingTurn = waiter != null && turnWaiterBefore != key
        if (completingTurn) {
            val request = activeTurn
            val from = current
            if (from == null) {
                cache.clear()
                cache[key] = loaded
                current = loaded.frame
                slide = null
                slideTiming = null
                publishState()
                presentIfSettled()
                requestNeighbours(session, page)
            } else {
                evictExcept(setOf(key, keyOf(from.page)))
                cache[key] = loaded
                if (slide != null) snapshotSlide()
                val fromImage = current ?: from
                val id = ++slideSequence
                slide = ReaderSlide(
                    id = id,
                    from = fromImage,
                    to = loaded.frame,
                    forward = request?.forward ?: true,
                    initialProgress = request?.initialProgress ?: 0f,
                )
                slideTiming = SlideTiming(
                    tapMark = request?.tapMark ?: TimeSource.Monotonic.markNow(),
                    copyNanos = loaded.copyNanos,
                    decodeNanos = loaded.decodeNanos,
                    page = page,
                )
                current = fromImage
                publishState()
                requestNeighbours(session, page)
            }
            turnWaiter = null
            turnWaiterBefore = null
            waiter.complete(Unit)
        } else {
            cache.clear()
            cache[key] = loaded
            slide = null
            slideTiming = null
            current = loaded.frame
            publishState()
            presentIfSettled()
            requestNeighbours(session, page)
        }
    }

    private suspend fun loadPageImage(session: ReaderSession, page: ReaderPage): CachedFrame? {
        val key = keyOf(page)
        cache[key]?.let { cached ->
            if (cached.revision == page.revision && cached.frame.page.generation == page.generation) return cached
        }
        val copyStart = TimeSource.Monotonic.markNow()
        val pixels: PagePixels? = try {
            session.pixels(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            platform.logDebug("Reader", "page pixels failed: $e")
            null
        }
        val copyNanos = copyStart.elapsedNow().inWholeNanoseconds
        if (pixels == null) return null
        val decodeStart = TimeSource.Monotonic.markNow()
        val decoded: PageBitmap? = try {
            platform.decodePage(pixels)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            platform.logDebug("Reader", "page decode failed: $e")
            null
        }
        val decodeNanos = decodeStart.elapsedNow().inWholeNanoseconds
        if (decoded == null) return null
        return CachedFrame(ReaderPageImage(page, decoded.bitmap), page.revision, copyNanos, decodeNanos)
    }

    private fun requestNeighbours(session: ReaderSession, target: ReaderPage) {
        if (bound !== session) return
        val targetKey = keyOf(target)
        val displayed = current?.let { keyOf(it.page) }?.takeIf { it.generation == target.generation }
        evictExcept(setOfNotNull(targetKey, displayed))
        neighbourPrev = null
        neighbourNext = null
        publishNeighbours()
        prefetchJob?.cancel()
        val token = ++prefetchToken
        prefetchJob = viewModelScope.launch {
            val prev = neighbourOf(session, false)
            val next = neighbourOf(session, true)
            if (bound !== session || token != prefetchToken) return@launch
            val prevKey = prev?.let(::keyOf)
            val nextKey = next?.let(::keyOf)
            neighbourPrev = prevKey
            neighbourNext = nextKey
            val desired = setOfNotNull(targetKey, prevKey, nextKey)
            desiredKeys = desired
            evictExcept(desired)
            publishNeighbours()
            coroutineScope {
                if (prev != null) launch { prefetchImage(session, token, desired, prev) }
                if (next != null) launch { prefetchImage(session, token, desired, next) }
            }
        }
    }

    private suspend fun neighbourOf(session: ReaderSession, forward: Boolean): ReaderPage? = try {
        session.neighbour(forward)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        null
    }

    private suspend fun prefetchImage(
        session: ReaderSession,
        token: Long,
        desired: Set<PageKey>,
        page: ReaderPage,
    ) {
        val key = keyOf(page)
        val cached = cache[key]
        if (cached != null && cached.revision == page.revision && cached.frame.page.generation == page.generation) return
        val loaded = loadPageImage(session, page) ?: return
        if (bound !== session || token != prefetchToken || key !in desiredKeys || key !in desired) return
        cache[key] = loaded
        publishNeighbours()
    }

    private fun evictExcept(keep: Set<PageKey>) {
        val iterator = cache.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() !in keep) iterator.remove()
        }
    }

    private fun publishState() {
        _state.update { it.copy(page = current, slide = slide) }
    }

    private fun publishNeighbours() {
        val generation = _state.value.layout?.generation
        val prev = neighbourPrev?.let { cache[it] }?.frame?.takeIf { it.page.generation == generation }
        val next = neighbourNext?.let { cache[it] }?.frame?.takeIf { it.page.generation == generation }
        _state.update { it.copy(previous = prev, next = next) }
    }

    private fun presentIfSettled() {
        val session = bound ?: return
        if (slide != null) return
        val frame = current ?: return
        val layout = session.layout.value ?: return
        val page = frame.page
        if (page.generation != layout.generation) return
        val key = keyOf(page)
        val latest = session.page.value
        if (latest != null && keyOf(latest) != key) return
        val stamp = key to page.revision
        if (presented == stamp) return
        presented = stamp
        session.presented(page)
    }

    private fun keyOf(page: ReaderPage) = PageKey(page.generation, page.page, page.part)

    override fun onCleared() {
        // A cancelled view-model scope must still let the app-scoped book close.
        (bound ?: core.reader.value)?.requestClose()
        super.onCleared()
    }
}
