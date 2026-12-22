package app.versoreader.shared.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.MAX_GOAL_MINUTES
import app.versoreader.shared.core.MAX_GOAL_PAGES
import app.versoreader.shared.core.StatsBar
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

/** The screen's tabs; the Calendar tab slots in with the rest in Phase 55. */
enum class StatsTab(val labelId: String) {
    Overview("stats-tab-overview"),
    Books("stats-tab-books"),
}

/** The options sheet, one at a time. */
enum class StatsSheet { Menu, Info }

/** The goal editor's three chips, as the prototype has them. */
enum class StatsGoalChoice(val labelId: String) {
    Off("stats-goal-off"),
    Time("stats-goal-kind-time"),
    Pages("stats-goal-kind-pages"),
}

/** The goal being edited: the choice, the kind the picker shows, and both values. */
data class GoalDraft(
    val choice: StatsGoalChoice,
    /** The kind the picker shows; kept while Off, so switching back finds its value again. */
    val kind: StatsGoalKind,
    val minutes: Int,
    val pages: Int,
) {
    val value: Int get() = if (kind == StatsGoalKind.Time) minutes else pages
    val max: Int get() = if (kind == StatsGoalKind.Time) MAX_GOAL_MINUTES else MAX_GOAL_PAGES

    /**
     * The goal this draft saves. Off keeps the shown kind's value by zeroing
     * the other one, which nothing counts; a goal is off exactly when the
     * counting kind is 0, so one of the two has to give.
     */
    fun toGoal(): StatsGoal = when (choice) {
        StatsGoalChoice.Time, StatsGoalChoice.Pages -> StatsGoal(kind, minutes, pages)
        StatsGoalChoice.Off ->
            if (kind == StatsGoalKind.Time) StatsGoal(StatsGoalKind.Pages, minutes, 0)
            else StatsGoal(StatsGoalKind.Time, 0, pages)
    }

    companion object {
        /** The editor's draft of [goal]; a value of 0 shows the stepper's first value. */
        fun of(goal: StatsGoal): GoalDraft {
            val choice = when {
                goal.target == 0 -> StatsGoalChoice.Off
                goal.kind == StatsGoalKind.Time -> StatsGoalChoice.Time
                else -> StatsGoalChoice.Pages
            }
            // While off, the kind that kept a value is the one to show again.
            val kind = when {
                goal.target > 0 -> goal.kind
                goal.minutes > 0 -> StatsGoalKind.Time
                goal.pages > 0 -> StatsGoalKind.Pages
                else -> StatsGoalKind.Time
            }
            return GoalDraft(
                choice = choice,
                kind = kind,
                minutes = goal.minutes.takeIf { it > 0 } ?: DEFAULT_GOAL_MINUTES,
                pages = goal.pages.takeIf { it > 0 } ?: DEFAULT_GOAL_PAGES,
            )
        }

        const val DEFAULT_GOAL_MINUTES = 30
        const val DEFAULT_GOAL_PAGES = 50
    }
}

/** The stepper's first values, as the prototype's range starts. */
internal const val MIN_GOAL_MINUTES = 15
internal const val MIN_GOAL_PAGES = 5

/**
 * The goal value one step up or down, on the grid the stepper follows: 15
 * minutes, and pages 5 up to 50, 10 up to 200, then 50. A value saved off
 * the grid steps to the grid's next one that way, as on the Kindle.
 */
internal fun steppedGoal(kind: StatsGoalKind, value: Int, up: Boolean): Int {
    val max = if (kind == StatsGoalKind.Time) MAX_GOAL_MINUTES else MAX_GOAL_PAGES
    val current = value.coerceIn(0, max)
    if (kind == StatsGoalKind.Time) {
        return if (up) (current / 15 * 15 + 15).coerceAtMost(max)
        else ((current - 1).coerceAtLeast(0) / 15 * 15).coerceAtLeast(MIN_GOAL_MINUTES)
    }
    val stepAt = { at: Int -> if (at <= 50) 5 else if (at <= 200) 10 else 50 }
    return if (up) {
        val grid = intArrayOf(50, 200, max)
        val from = grid.indexOfFirst { current < it }.let { if (it < 0) grid.lastIndex else it }
        val step = intArrayOf(5, 10, 50)[from.coerceAtMost(2)]
        (current / step * step + step).coerceAtMost(max)
    } else {
        val below = (current - 1).coerceAtLeast(0)
        val step = stepAt(below)
        (below / step * step).coerceAtLeast(MIN_GOAL_PAGES)
    }
}

/** One level of the drill: the view it left, where it was scrolled to, and what it showed. */
data class StatsDrillLevel(
    val span: StatsSpan,
    val anchor: String,
    val scrollIndex: Int,
    val scrollOffset: Int,
    val overview: StatsOverview,
)

/** Where to put the overview list back after Back, with a token so each spot applies once. */
data class ScrollSpot(val index: Int, val offset: Int, val token: Long)

/** A message shown once, over whatever screen is up; the App hosts it. */
data class StatsNotice(val id: Long, val messageId: String)

data class StatsUiState(
    val visible: Boolean = false,
    val tab: StatsTab = StatsTab.Overview,
    val span: StatsSpan = StatsSpan.Week,
    /** The shown period's first day; null while the current period is shown. */
    val anchor: String? = null,
    /** The drilled-from views, oldest first; Back leaves the newest. */
    val drill: List<StatsDrillLevel> = emptyList(),
    val overview: StatsOverview? = null,
    val metric: StatsMetric = StatsMetric.Time,
    val sheet: StatsSheet? = null,
    val bookFilter: StatsBookFilter = StatsBookFilter.All,
    val books: List<StatsBook>? = null,
    /** The book whose reading the detail dialog shows. */
    val detail: StatsBook? = null,
    /** The saved goal, as the settings row and the editor's seed. */
    val goal: StatsGoal? = null,
    val goalDraft: GoalDraft? = null,
    val confirmReset: Boolean = false,
    /** A reset is in flight; the menu's row waits for it. */
    val resetting: Boolean = false,
    /** The overview or the list couldn't be loaded; asking again clears it. */
    val loadFailed: Boolean = false,
    /** Scroll the overview to the top: a new period or a drill. */
    val scrollToken: Long = 0,
    /** Where to put the overview list back after Back. */
    val restoreScroll: ScrollSpot? = null,
    /** Home's card asks again when this grows: a saved goal or a reset. */
    val homeRefresh: Long = 0,
    val notice: StatsNotice? = null,
)

class StatsViewModel(private val core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    // Request ids only grow, so a reply older than the newest request of its kind is stale.
    // A reply can come before its own id is noted here, which a newer id then also allows.
    private var latestOverview = 0L
    private var latestBooks = 0L
    private var nextNotice = 0L
    private var nextScroll = 0L

    /** The goal of the newest save still on its way; the next change compares with it, not with the saved one. */
    private var savingGoal: StatsGoal? = null

    init {
        // The settings row and the goal editor read the saved goal.
        viewModelScope.launch {
            core.statsGoal()?.let { goal -> _state.update { it.copy(goal = goal) } }
        }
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
                    is StatsEvent.Reset -> if (event.bookId == null) onReset(event.error)
                    is StatsEvent.Home -> Unit
                    // The richer book, calendar, day and read results
                    // belong to the screens that ask for them.
                    is StatsEvent.Book,
                    is StatsEvent.Calendar,
                    is StatsEvent.Day,
                    is StatsEvent.ThisRead,
                    -> Unit
                    StatsEvent.WorkerGone -> {
                        // No answer to a reset comes any more.
                        if (_state.value.resetting) onReset("the stats worker is gone")
                        _state.update { it.copy(loadFailed = true) }
                    }
                }
            }
        }
    }

    /** Shows this week's Overview with fresh numbers: reading reaches the files only when the reader flushes. */
    fun open() {
        _state.update {
            it.copy(
                visible = true,
                tab = StatsTab.Overview,
                span = StatsSpan.Week,
                anchor = null,
                // The last visit's period would flash under this week's title.
                overview = it.overview.takeIf { _ -> it.span == StatsSpan.Week && it.anchor == null },
                scrollToken = it.scrollToken + 1,
            )
        }
        refresh()
    }

    fun close() {
        _state.update {
            it.copy(
                visible = false,
                detail = null,
                goalDraft = null,
                sheet = null,
                confirmReset = false,
                drill = emptyList(),
                restoreScroll = null,
            )
        }
    }

    /** System Back and the header's arrow: leaves one drill level, then the screen. */
    fun back() {
        val level = _state.value.drill.lastOrNull() ?: return close()
        _state.update {
            it.copy(
                span = level.span,
                anchor = level.anchor,
                drill = it.drill.dropLast(1),
                overview = level.overview,
                restoreScroll = ScrollSpot(level.scrollIndex, level.scrollOffset, nextScroll++),
            )
        }
        requestOverview(level.span, level.anchor)
    }

    /** Asks again for the overview of the shown period and the book list. */
    fun refresh() {
        val state = _state.value
        requestOverview(state.span, state.anchor)
        requestBooks(state.bookFilter)
    }

    fun setTab(tab: StatsTab) {
        if (tab == _state.value.tab) return
        // A drill belongs to the tab it was made on; Back on Books leaves the screen.
        _state.update { it.copy(tab = tab, drill = emptyList()) }
    }

    fun setSpan(span: StatsSpan) {
        if (span == _state.value.span && _state.value.anchor == null) return
        _state.update { it.copy(span = span, anchor = null, drill = emptyList(), scrollToken = it.scrollToken + 1) }
        requestOverview(span, null)
    }

    fun older() {
        val state = _state.value
        val overview = state.overview ?: return
        if (!overview.hasOlder) return
        val anchor = CivilDay.parse(overview.firstDay)?.plusDays(-1)?.toString() ?: return
        _state.update { it.copy(anchor = anchor, scrollToken = it.scrollToken + 1) }
        requestOverview(state.span, anchor)
    }

    fun newer() {
        val state = _state.value
        val overview = state.overview ?: return
        if (!overview.hasNewer) return
        val anchor = CivilDay.parse(overview.lastDay)?.plusDays(1)?.toString() ?: return
        _state.update { it.copy(anchor = anchor, scrollToken = it.scrollToken + 1) }
        requestOverview(state.span, anchor)
    }

    /** Drills into a chart bar: a year into its month, a month into its week. The day waits for Phase 55. */
    fun drill(bar: StatsBar, scrollIndex: Int, scrollOffset: Int) {
        val state = _state.value
        val overview = state.overview ?: return
        val next = when (state.span) {
            StatsSpan.AllTime -> StatsSpan.Year
            StatsSpan.Year -> StatsSpan.Month
            StatsSpan.Month -> StatsSpan.Week
            StatsSpan.Week -> return
        }
        val level = StatsDrillLevel(
            span = state.span,
            anchor = state.anchor ?: overview.firstDay,
            scrollIndex = scrollIndex,
            scrollOffset = scrollOffset,
            overview = overview,
        )
        _state.update {
            it.copy(span = next, anchor = bar.firstDay, drill = it.drill + level, scrollToken = it.scrollToken + 1)
        }
        requestOverview(next, bar.firstDay)
    }

    fun setMetric(metric: StatsMetric) {
        _state.update { it.copy(metric = metric) }
    }

    fun openMenu() = _state.update { it.copy(sheet = StatsSheet.Menu) }

    fun openInfo() = _state.update { it.copy(sheet = StatsSheet.Info) }

    fun dismissSheet() = _state.update { it.copy(sheet = null) }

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

    /** Opens the shared goal editor, seeded from the saved goal. */
    fun editGoal() {
        val state = _state.value
        val known = state.goal ?: state.overview?.goal
        if (known != null) {
            _state.update { it.copy(sheet = null, goalDraft = GoalDraft.of(known)) }
            return
        }
        viewModelScope.launch {
            val loaded = core.statsGoal() ?: return@launch
            _state.update { it.copy(goal = loaded, sheet = null, goalDraft = GoalDraft.of(loaded)) }
        }
    }

    /** Picks a kind; every change saves at once, as the prototype and the Kindle do. */
    fun setGoalChoice(choice: StatsGoalChoice) {
        val draft = _state.value.goalDraft ?: return
        val next = when (choice) {
            StatsGoalChoice.Off -> draft.copy(choice = choice)
            StatsGoalChoice.Time -> draft.copy(choice = choice, kind = StatsGoalKind.Time)
            StatsGoalChoice.Pages -> draft.copy(choice = choice, kind = StatsGoalKind.Pages)
        }
        if (next == draft) return
        _state.update { it.copy(goalDraft = next) }
        saveGoal(next)
    }

    fun stepGoal(up: Boolean) {
        val draft = _state.value.goalDraft ?: return
        if (draft.choice == StatsGoalChoice.Off) return
        val min = if (draft.kind == StatsGoalKind.Time) MIN_GOAL_MINUTES else MIN_GOAL_PAGES
        val value = steppedGoal(draft.kind, draft.value, up).coerceIn(min, draft.max)
        val next = if (draft.kind == StatsGoalKind.Time) draft.copy(minutes = value) else draft.copy(pages = value)
        if (next == draft) return
        _state.update { it.copy(goalDraft = next) }
        saveGoal(next)
    }

    fun dismissGoal() {
        _state.update { it.copy(goalDraft = null) }
    }

    fun askReset() {
        if (_state.value.resetting) return
        _state.update { it.copy(sheet = null, confirmReset = true) }
    }

    fun dismissReset() = _state.update { it.copy(confirmReset = false) }

    /**
     * Resets every book's reading. A live reader flushes first: the reset
     * reads the files, and an open session reaches them only at a flush.
     */
    fun confirmReset() {
        if (_state.value.resetting) return
        _state.update { it.copy(confirmReset = false, resetting = true) }
        viewModelScope.launch {
            core.reader.value?.background()
            val id = core.resetStats(null)
            if (id == null) {
                _state.update { it.copy(resetting = false) }
                notice("stats-reset-error")
            }
        }
    }

    fun noticeShown(id: Long) {
        _state.update { if (it.notice?.id == id) it.copy(notice = null) else it }
    }

    private fun saveGoal(draft: GoalDraft) {
        val goal = draft.toGoal()
        if (goal == (savingGoal ?: _state.value.goal)) return
        savingGoal = goal
        viewModelScope.launch {
            val saved = core.setStatsGoal(goal)
            val newest = savingGoal === goal
            if (newest) savingGoal = null
            if (saved == null) {
                // Tell, and put the editor back on what is actually saved.
                if (newest) {
                    _state.update { state ->
                        state.copy(goalDraft = state.goalDraft?.let { state.goal?.let { GoalDraft.of(it) } })
                    }
                }
                notice("stats-goal-save-error")
            } else {
                _state.update { it.copy(goal = saved, homeRefresh = it.homeRefresh + 1) }
                if (_state.value.visible) refresh()
            }
        }
    }

    private fun onReset(error: String?) {
        _state.update { it.copy(resetting = false) }
        if (error != null) {
            notice("stats-reset-error")
        } else {
            notice("stats-reset-done")
            _state.update { it.copy(homeRefresh = it.homeRefresh + 1) }
            refresh()
        }
    }

    private fun notice(messageId: String) {
        _state.update { it.copy(notice = StatsNotice(nextNotice++, messageId)) }
    }

    private fun requestOverview(span: StatsSpan, anchor: String?) {
        viewModelScope.launch {
            val id = if (anchor == null) {
                core.requestStatsOverview(span, 0)
            } else {
                core.requestStatsOverviewOf(span, anchor)
            }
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
