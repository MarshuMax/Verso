package app.versoreader.shared.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.MAX_GOAL_MINUTES
import app.versoreader.shared.core.MAX_GOAL_PAGES
import app.versoreader.shared.core.StatsBook
import app.versoreader.shared.core.StatsBookFilter
import app.versoreader.shared.core.StatsEvent
import app.versoreader.shared.core.StatsGoal
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The goal being edited: both values are kept, [kind] says which one counts. */
data class GoalDraft(val kind: StatsGoalKind, val minutes: Int, val pages: Int) {
    val value: Int get() = if (kind == StatsGoalKind.Time) minutes else pages
    val max: Int get() = if (kind == StatsGoalKind.Time) MAX_GOAL_MINUTES else MAX_GOAL_PAGES
}

data class StatsUiState(
    val visible: Boolean = false,
    val span: StatsSpan = StatsSpan.Week,
    /** 0 is the current period; each step goes one period back. */
    val periodsBack: Int = 0,
    val overview: StatsOverview? = null,
    val bookFilter: StatsBookFilter = StatsBookFilter.All,
    val books: List<StatsBook>? = null,
    /** The book whose reading the detail dialog shows. */
    val detail: StatsBook? = null,
    val goalDraft: GoalDraft? = null,
    /** The overview or the list couldn't be loaded; asking again clears it. */
    val loadFailed: Boolean = false,
    /** The goal couldn't be saved; shown once. */
    val goalSaveFailed: Boolean = false,
)

class StatsViewModel(private val core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    // Request ids only grow, so a reply older than the newest request of its kind is stale.
    // A reply can come before its own id is noted here, which a newer id then also allows.
    private var latestOverview = 0L
    private var latestBooks = 0L

    init {
        // A book opened over the screen (Open with) flushes its reading when it closes.
        viewModelScope.launch {
            var open = core.reader.value != null
            core.reader.collect { session ->
                val closed = open && session == null
                open = session != null
                if (closed && _state.value.visible) refresh()
            }
        }
        viewModelScope.launch {
            core.statsEvents.collect { event ->
                when (event) {
                    is StatsEvent.Overview -> if (event.requestId >= latestOverview) {
                        latestOverview = event.requestId
                        _state.update { it.copy(overview = event.overview, loadFailed = false) }
                    }
                    is StatsEvent.Books -> if (event.requestId >= latestBooks) {
                        latestBooks = event.requestId
                        _state.update { it.copy(books = event.books, loadFailed = false) }
                    }
                    is StatsEvent.Home -> Unit
                    // The richer book, calendar, day, read and reset results
                    // belong to the screens that ask for them.
                    is StatsEvent.Book,
                    is StatsEvent.Calendar,
                    is StatsEvent.Day,
                    is StatsEvent.ThisRead,
                    is StatsEvent.Reset,
                    -> Unit
                    StatsEvent.WorkerGone -> _state.update { it.copy(loadFailed = true) }
                }
            }
        }
    }

    /** Shows the screen with fresh numbers: reading reaches the files only when the reader flushes. */
    fun open() {
        _state.update { it.copy(visible = true) }
        refresh()
    }

    fun close() {
        _state.update { it.copy(visible = false, detail = null, goalDraft = null, goalSaveFailed = false) }
    }

    /** Asks again for the overview of the shown period and the book list. */
    fun refresh() {
        val state = _state.value
        requestOverview(state.span, state.periodsBack)
        requestBooks(state.bookFilter)
    }

    fun setSpan(span: StatsSpan) {
        if (span == _state.value.span && _state.value.periodsBack == 0) return
        _state.update { it.copy(span = span, periodsBack = 0) }
        requestOverview(span, 0)
    }

    fun older() {
        val state = _state.value
        if (state.overview?.hasOlder != true) return
        _state.update { it.copy(periodsBack = state.periodsBack + 1) }
        requestOverview(state.span, state.periodsBack + 1)
    }

    fun newer() {
        val state = _state.value
        if (state.overview?.hasNewer != true || state.periodsBack == 0) return
        _state.update { it.copy(periodsBack = state.periodsBack - 1) }
        requestOverview(state.span, state.periodsBack - 1)
    }

    fun setBookFilter(filter: StatsBookFilter) {
        if (filter == _state.value.bookFilter) return
        _state.update { it.copy(bookFilter = filter) }
        requestBooks(filter)
    }

    fun showBook(book: StatsBook) {
        _state.update { it.copy(detail = book) }
    }

    fun dismissBook() {
        _state.update { it.copy(detail = null) }
    }

    fun editGoal() {
        val goal = _state.value.overview?.goal ?: return
        _state.update { it.copy(goalDraft = GoalDraft(goal.kind, goal.minutes, goal.pages)) }
    }

    fun setGoalKind(kind: StatsGoalKind) {
        _state.update { state -> state.goalDraft?.let { state.copy(goalDraft = it.copy(kind = kind)) } ?: state }
    }

    /** Sets the counting value of the draft, capped as the core caps it; 0 means no goal. */
    fun setGoalValue(value: Int) {
        _state.update { state ->
            val draft = state.goalDraft ?: return@update state
            val capped = value.coerceIn(0, draft.max)
            state.copy(
                goalDraft = if (draft.kind == StatsGoalKind.Time) draft.copy(minutes = capped) else draft.copy(pages = capped),
            )
        }
    }

    fun dismissGoal() {
        _state.update { it.copy(goalDraft = null) }
    }

    fun saveGoal() {
        val draft = _state.value.goalDraft ?: return
        _state.update { it.copy(goalDraft = null) }
        viewModelScope.launch {
            val saved = core.setStatsGoal(StatsGoal(draft.kind, draft.minutes, draft.pages))
            if (saved == null) _state.update { it.copy(goalSaveFailed = true) } else refresh()
        }
    }

    fun goalSaveFailedShown() {
        _state.update { it.copy(goalSaveFailed = false) }
    }

    private fun requestOverview(span: StatsSpan, periodsBack: Int) {
        viewModelScope.launch {
            val id = core.requestStatsOverview(span, periodsBack)
            if (id == null) _state.update { it.copy(loadFailed = true) } else latestOverview = maxOf(latestOverview, id)
        }
    }

    private fun requestBooks(filter: StatsBookFilter) {
        viewModelScope.launch {
            val id = core.requestStatsBooks(filter)
            if (id == null) _state.update { it.copy(loadFailed = true) } else latestBooks = maxOf(latestBooks, id)
        }
    }
}
