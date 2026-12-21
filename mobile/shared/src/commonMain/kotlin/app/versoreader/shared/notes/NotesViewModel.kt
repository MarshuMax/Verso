package app.versoreader.shared.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.NOTES_PAGE
import app.versoreader.shared.core.NoteEntry
import app.versoreader.shared.core.NotesBook
import app.versoreader.shared.core.NotesBookLine
import app.versoreader.shared.core.NotesBookSort
import app.versoreader.shared.core.NotesBooks
import app.versoreader.shared.core.NotesCounts
import app.versoreader.shared.core.NotesEntries
import app.versoreader.shared.core.NotesEvent
import app.versoreader.shared.core.NotesQuery
import app.versoreader.shared.core.NotesScope
import app.versoreader.shared.core.NotesShow
import app.versoreader.shared.core.NotesSkipped
import app.versoreader.shared.core.NotesSort
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which of the Notes tab's lists is shown. */
enum class NotesTab { All, Books }

/** One list of entries: the All tab's or the scoped book's. */
data class NotesEntriesState(
    /** The list's id for its next page. */
    val list: Long = 0,
    val entries: List<NoteEntry> = emptyList(),
    val total: Int = 0,
    /** The scope and words' entries before the filters narrow them. */
    val counts: NotesCounts = NotesCounts(),
    /** The scoped book, when the list is one book's and it has entries. */
    val book: NotesBook? = null,
    val skipped: NotesSkipped = NotesSkipped(),
    val limited: Boolean = false,
    /** Something was saved since the list was made. */
    val outdated: Boolean = false,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val failed: Boolean = false,
) {
    val hasMore: Boolean get() = loaded && entries.size < total
}

/** The books list of the Books tab. */
data class NotesBooksState(
    val list: Long = 0,
    val lines: List<NotesBookLine> = emptyList(),
    val total: Int = 0,
    val skipped: NotesSkipped = NotesSkipped(),
    val limited: Boolean = false,
    val outdated: Boolean = false,
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val failed: Boolean = false,
) {
    val hasMore: Boolean get() = loaded && lines.size < total
}

/** One book's Notes view, with its own filters while it is open. */
data class ScopedNotes(
    val scope: NotesScope,
    /** The book being scoped: the row that opened it, or the replies. */
    val book: NotesBook? = null,
    val searchOpen: Boolean = false,
    val query: String = "",
    val show: NotesShow = NotesShow.All,
    val color: HighlightColor? = null,
    val sort: NotesSort = NotesSort.BookOrder,
    val entries: NotesEntriesState = NotesEntriesState(),
)

/** What the Notes tab and the scoped book view show. */
data class NotesUiState(
    val tab: NotesTab = NotesTab.All,
    val searchOpen: Boolean = false,
    val query: String = "",
    val show: NotesShow = NotesShow.All,
    val color: HighlightColor? = null,
    val sort: NotesSort = NotesSort.Newest,
    val booksSort: NotesBookSort = NotesBookSort.Recent,
    val entries: NotesEntriesState = NotesEntriesState(),
    val books: NotesBooksState = NotesBooksState(),
    val scoped: ScopedNotes? = null,
    /** Cover keys by library id, from the latest library snapshot. */
    val covers: Map<String, String?> = emptyMap(),
)

/** A list's remembered first visible row, for when its screen returns. */
data class NotesPosition(val index: Int = 0, val offset: Int = 0)

private enum class NotesView { All, Books, Scoped }

/**
 * One request of the queue. Rust's Notes lanes are shared by the All tab and
 * the scoped view (a newer entries query replaces the older and its pages),
 * so only one request is in flight at a time; the rest wait in the queue.
 */
private class NotesJob(
    val view: NotesView,
    /** A query that replaces the view's list, rather than a page that adds to it. */
    val replaces: Boolean,
    /** A newer query of the same view makes this one's reply useless. */
    var superseded: Boolean = false,
    /** The saves counter read before the query was sent, before the list is made. */
    var savesBefore: Long? = null,
    val run: suspend () -> Long?,
)

/**
 * The Notes tab's state: the All and Books lists, the scoped book view, and
 * their filters, sorts and paging. Replies are matched to the one request in
 * flight; an older reply is dropped, as is a superseded one.
 */
class NotesViewModel(private val core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(NotesUiState())
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    /** Scroll positions by view key; kept out of state so scrolling doesn't recompose. */
    private val scrollPositions = mutableMapOf<String, NotesPosition>()

    private val queue = ArrayDeque<NotesJob>()
    private var inFlight: NotesJob? = null
    private var inFlightId = 0L
    private var lastAccepted = 0L

    /** The saves counter when each list was last read, to refresh only when it changed. */
    private var entriesSaves = -1L
    private var booksSaves = -1L
    private var scopedSaves = -1L

    init {
        viewModelScope.launch {
            core.notesEvents.collect(::onEvent)
        }
        viewModelScope.launch {
            core.librarySnapshot.collect { snapshot ->
                val covers = snapshot?.books.orEmpty().associate { it.id to it.coverKey }
                _state.update { if (it.covers == covers) it else it.copy(covers = covers) }
            }
        }
    }

    /** The remembered first visible row of [key]. */
    fun savedPosition(key: String): NotesPosition = scrollPositions[key] ?: NotesPosition()

    /** Remembers [key]'s first visible row for when the screen returns to it. */
    fun rememberPosition(key: String, position: NotesPosition) {
        scrollPositions[key] = position
    }

    /** The Notes tab was shown: loads what has no list yet or changed since. */
    fun onShown() {
        viewModelScope.launch {
            // No saves count yet (the core isn't ready): ask anyway, and show its failure.
            val saves = core.noteSaves()
            val state = _state.value
            when (state.tab) {
                NotesTab.All -> if (saves == null || !state.entries.loaded || state.entries.outdated || saves != entriesSaves) {
                    requestEntries()
                }
                NotesTab.Books -> if (saves == null || !state.books.loaded || state.books.outdated || saves != booksSaves) {
                    requestBooks()
                }
            }
        }
    }

    /** The scoped view was shown: loads it if it has no list yet or changed since. */
    fun onScopedShown() {
        viewModelScope.launch {
            val saves = core.noteSaves()
            val scoped = _state.value.scoped ?: return@launch
            if (saves == null || !scoped.entries.loaded || scoped.entries.outdated || saves != scopedSaves) {
                requestScoped()
            }
        }
    }

    fun setTab(tab: NotesTab) {
        if (tab == _state.value.tab) return
        _state.update { it.copy(tab = tab) }
    }

    fun toggleSearch() {
        val state = _state.value
        if (state.searchOpen) {
            val hadQuery = state.query.isNotEmpty()
            _state.update { it.copy(searchOpen = false, query = "") }
            if (hadQuery) refreshShown()
        } else {
            _state.update { it.copy(searchOpen = true) }
        }
    }

    fun setQuery(text: String) {
        if (text == _state.value.query) return
        _state.update { it.copy(query = text) }
        refreshShown()
    }

    fun setShow(show: NotesShow) {
        if (show == _state.value.show) return
        _state.update { it.copy(show = show) }
        requestEntries()
    }

    fun setColor(color: HighlightColor?) {
        if (color == _state.value.color) return
        _state.update { it.copy(color = color) }
        requestEntries()
    }

    fun setSort(sort: NotesSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        requestEntries()
    }

    /** Back to every entry of the shown list. */
    fun clearFilters() {
        _state.update { it.copy(show = NotesShow.All, color = null, query = "") }
        requestEntries()
    }

    fun setBooksSort(sort: NotesBookSort) {
        if (sort == _state.value.booksSort) return
        _state.update { it.copy(booksSort = sort) }
        requestBooks()
    }

    /** Opens one book's Notes; [book] names it until the replies do. */
    fun openScoped(scope: NotesScope, book: NotesBook? = null) {
        supersedeQueued(NotesView.Scoped)
        scopedSaves = -1
        _state.update { it.copy(scoped = ScopedNotes(scope = scope, book = book)) }
        requestScoped()
    }

    fun closeScoped() {
        supersedeQueued(NotesView.Scoped)
        _state.update { it.copy(scoped = null) }
    }

    fun scopedToggleSearch() {
        val scoped = _state.value.scoped ?: return
        if (scoped.searchOpen) {
            val hadQuery = scoped.query.isNotEmpty()
            updateScoped { it.copy(searchOpen = false, query = "") }
            if (hadQuery) requestScoped()
        } else {
            updateScoped { it.copy(searchOpen = true) }
        }
    }

    fun scopedSetQuery(text: String) {
        val scoped = _state.value.scoped ?: return
        if (text == scoped.query) return
        updateScoped { it.copy(query = text) }
        requestScoped()
    }

    fun scopedSetShow(show: NotesShow) {
        val scoped = _state.value.scoped ?: return
        if (show == scoped.show) return
        updateScoped { it.copy(show = show) }
        requestScoped()
    }

    fun scopedSetColor(color: HighlightColor?) {
        val scoped = _state.value.scoped ?: return
        if (color == scoped.color) return
        updateScoped { it.copy(color = color) }
        requestScoped()
    }

    fun scopedSetSort(sort: NotesSort) {
        val scoped = _state.value.scoped ?: return
        if (sort == scoped.sort) return
        updateScoped { it.copy(sort = sort) }
        requestScoped()
    }

    /** Back to every entry of the scoped book. */
    fun scopedClearFilters() {
        if (_state.value.scoped == null) return
        updateScoped { it.copy(show = NotesShow.All, color = null, query = "") }
        requestScoped()
    }

    /** Re-asks for whatever list the screen shows after a failure. */
    fun retry() {
        if (_state.value.scoped != null) requestScoped() else refreshShown()
    }

    fun loadMoreEntries() {
        if (!_state.value.entries.hasMore) return
        enqueue(NotesJob(NotesView.All, replaces = false) {
            // Read when it runs: the list may have been replaced meanwhile.
            val list = _state.value.entries
            core.requestNotesEntriesPage(list.list, list.entries.size, NOTES_PAGE)
        })
    }

    fun loadMoreBooks() {
        if (!_state.value.books.hasMore) return
        enqueue(NotesJob(NotesView.Books, replaces = false) {
            val list = _state.value.books
            core.requestNotesBooksPage(list.list, list.lines.size, NOTES_PAGE)
        })
    }

    fun loadMoreScoped() {
        val scoped = _state.value.scoped ?: return
        if (!scoped.entries.hasMore) return
        enqueue(NotesJob(NotesView.Scoped, replaces = false) {
            val list = _state.value.scoped?.entries
            if (list == null) null else core.requestNotesEntriesPage(list.list, list.entries.size, NOTES_PAGE)
        })
    }

    private fun refreshShown() {
        when (_state.value.tab) {
            NotesTab.All -> requestEntries()
            NotesTab.Books -> requestBooks()
        }
    }

    private fun updateScoped(change: (ScopedNotes) -> ScopedNotes) {
        _state.update { state -> state.scoped?.let { state.copy(scoped = change(it)) } ?: state }
    }

    private fun requestEntries() {
        enqueue(NotesJob(NotesView.All, replaces = true) {
            val state = _state.value
            core.requestNotesEntries(
                NotesQuery(
                    scope = NotesScope.All,
                    show = state.show,
                    color = state.color,
                    text = state.query,
                    sort = state.sort,
                ),
                NOTES_PAGE,
            )
        })
    }

    private fun requestBooks() {
        enqueue(NotesJob(NotesView.Books, replaces = true) {
            val state = _state.value
            core.requestNotesBooks(state.query, state.booksSort, NOTES_PAGE)
        })
    }

    private fun requestScoped() {
        val scope = _state.value.scoped?.scope ?: return
        enqueue(NotesJob(NotesView.Scoped, replaces = true) {
            val scoped = _state.value.scoped
            if (scoped == null || scoped.scope != scope) {
                null
            } else {
                core.requestNotesEntries(
                    NotesQuery(
                        scope = scoped.scope,
                        show = scoped.show,
                        color = scoped.color,
                        text = scoped.query,
                        sort = scoped.sort,
                    ),
                    NOTES_PAGE,
                )
            }
        })
    }

    private fun enqueue(job: NotesJob) {
        // A new query of a view replaces its queued requests and makes the one
        // in flight (already sent, so still answered) useless when it lands.
        if (job.replaces) supersedeQueued(job.view)
        queue.addLast(job)
        pump()
    }

    private fun supersedeQueued(view: NotesView) {
        queue.removeAll { it.view == view }
        inFlight?.takeIf { it.view == view }?.let { it.superseded = true }
    }

    /** Runs the next queued request; only one is in flight, so replies can be matched. */
    private fun pump() {
        if (inFlight != null) return
        val next = queue.removeFirstOrNull() ?: return
        inFlight = next
        inFlightId = 0
        setLoading(next.view, true)
        viewModelScope.launch {
            // Before the query: a save landing after this still marks the list
            // outdated, while one landing before it is in the list itself.
            if (next.replaces) next.savesBefore = core.noteSaves()
            val id = next.run()
            if (inFlight !== next) return@launch
            if (id == null) {
                inFlight = null
                fail(next.view)
                pump()
            } else {
                inFlightId = id
            }
        }
    }

    private fun onEvent(event: NotesEvent) {
        when (event) {
            is NotesEvent.Entries -> accept(event.requestId) { view -> applyEntries(view, event.entries) }
            is NotesEvent.Books -> accept(event.requestId) { view ->
                if (view == NotesView.Books) applyBooks(event.books)
            }
            is NotesEvent.Edited, is NotesEvent.EditFailed -> Unit
            NotesEvent.WorkerGone -> onWorkerGone()
        }
    }

    /** Accepts [requestId] when it is the one request in flight, then runs the next. */
    private fun accept(requestId: Long, apply: (NotesView) -> Unit) {
        val job = inFlight ?: return
        // A reply can come before its own id is noted here; ids only grow, so
        // anything newer than the last accepted one is this request's.
        val fresh = if (inFlightId != 0L) requestId == inFlightId else requestId > lastAccepted
        if (!fresh) return
        inFlight = null
        inFlightId = requestId
        lastAccepted = maxOf(lastAccepted, requestId)
        if (!job.superseded) {
            apply(job.view)
            if (job.replaces) recordSaves(job.view, job.savesBefore)
        }
        pump()
    }

    private fun fail(view: NotesView) {
        _state.update { state ->
            when (view) {
                NotesView.All -> state.copy(entries = state.entries.copy(loading = false, failed = true))
                NotesView.Books -> state.copy(books = state.books.copy(loading = false, failed = true))
                NotesView.Scoped -> state.scoped?.let {
                    state.copy(scoped = it.copy(entries = it.entries.copy(loading = false, failed = true)))
                } ?: state
            }
        }
    }

    private fun onWorkerGone() {
        val job = inFlight
        inFlight = null
        queue.clear()
        job?.let { fail(it.view) }
    }

    private fun setLoading(view: NotesView, loading: Boolean) {
        _state.update { state ->
            when (view) {
                NotesView.All -> state.copy(entries = state.entries.copy(loading = loading))
                NotesView.Books -> state.copy(books = state.books.copy(loading = loading))
                NotesView.Scoped -> state.scoped?.let {
                    state.copy(scoped = it.copy(entries = it.entries.copy(loading = loading)))
                } ?: state
            }
        }
    }

    private fun applyEntries(view: NotesView, reply: NotesEntries) {
        when (view) {
            NotesView.All -> _state.update { it.copy(entries = it.entries.merge(reply)) }
            NotesView.Scoped -> _state.update { state ->
                val scoped = state.scoped ?: return@update state
                state.copy(
                    scoped = scoped.copy(
                        book = reply.book ?: scoped.book,
                        entries = scoped.entries.merge(reply),
                    ),
                )
            }
            NotesView.Books -> Unit
        }
    }

    private fun applyBooks(reply: NotesBooks) {
        _state.update { it.copy(books = it.books.merge(reply)) }
    }

    /** The saves counter read before the list was made; a later save makes it stale. */
    private fun recordSaves(view: NotesView, saves: Long?) {
        if (saves == null) return
        when (view) {
            NotesView.All -> entriesSaves = saves
            NotesView.Books -> booksSaves = saves
            NotesView.Scoped -> scopedSaves = saves
        }
    }

    private fun NotesEntriesState.merge(reply: NotesEntries): NotesEntriesState {
        val merged = if (reply.offset <= entries.size) entries.take(reply.offset) + reply.entries else entries
        return copy(
            list = reply.list,
            entries = merged,
            total = reply.total,
            counts = reply.counts,
            book = reply.book ?: book,
            skipped = reply.skipped,
            limited = reply.limited,
            outdated = reply.outdated,
            loading = false,
            loaded = true,
            failed = false,
        )
    }

    private fun NotesBooksState.merge(reply: NotesBooks): NotesBooksState {
        val merged = if (reply.offset <= lines.size) lines.take(reply.offset) + reply.lines else lines
        return copy(
            list = reply.list,
            lines = merged,
            total = reply.total,
            skipped = reply.skipped,
            limited = reply.limited,
            outdated = reply.outdated,
            loading = false,
            loaded = true,
            failed = false,
        )
    }
}
