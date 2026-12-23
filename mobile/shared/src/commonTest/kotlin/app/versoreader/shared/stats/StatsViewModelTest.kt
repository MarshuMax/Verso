package app.versoreader.shared.stats

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.StatsBar
import app.versoreader.shared.core.StatsBook
import app.versoreader.shared.core.StatsBookDetail
import app.versoreader.shared.core.StatsBookFilter
import app.versoreader.shared.core.StatsBookStatus
import app.versoreader.shared.core.StatsCalendar
import app.versoreader.shared.core.StatsCalendarKind
import app.versoreader.shared.core.StatsDay
import app.versoreader.shared.core.StatsEvent
import app.versoreader.shared.core.StatsGoal
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.core.StatsHabits
import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsRead
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.StatsTotals
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aNewerSpanRequestDropsTheOlderReply() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.setSpan(StatsSpan.Month)
        advanceUntilIdle()
        assertEquals(listOf(StatsSpan.Week to 0, StatsSpan.Month to 0), core.overviewRequests)

        // Requests: 1 week overview, 2 books, 3 month overview. The week's reply lands late.
        core.statsEvents.emit(StatsEvent.Overview(1, overview(StatsSpan.Week)))
        advanceUntilIdle()
        assertEquals(null, viewModel.state.value.overview)

        core.statsEvents.emit(StatsEvent.Overview(3, overview(StatsSpan.Month)))
        advanceUntilIdle()
        assertEquals(StatsSpan.Month, viewModel.state.value.overview?.span)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aBookClosingOverTheVisibleScreenRefreshesTheOverview() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        assertEquals(1, core.overviewRequests.size)

        val session = FakeReaderSession("book")
        core.reader.value = session
        advanceUntilIdle()
        assertEquals(1, core.overviewRequests.size, "opening a book asks for nothing")
        core.reader.value = null
        advanceUntilIdle()
        assertEquals(2, core.overviewRequests.size)

        viewModel.close()
        core.reader.value = session
        core.reader.value = null
        advanceUntilIdle()
        assertEquals(2, core.overviewRequests.size, "a hidden screen waits for open()")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun olderAndNewerStepByOnePeriodAroundTheShownOne() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        core.statsEvents.emit(
            StatsEvent.Overview(1, overview(StatsSpan.Week, "2026-12-14", "2026-12-20", hasOlder = true)),
        )
        advanceUntilIdle()

        viewModel.older()
        advanceUntilIdle()
        assertEquals(listOf(StatsSpan.Week to "2026-12-13"), core.overviewOfRequests)
        assertEquals("2026-12-13", viewModel.state.value.anchor)

        core.statsEvents.emit(
            StatsEvent.Overview(3, overview(StatsSpan.Week, "2026-12-07", "2026-12-13", hasNewer = true)),
        )
        advanceUntilIdle()
        viewModel.newer()
        advanceUntilIdle()
        assertEquals(listOf(StatsSpan.Week to "2026-12-13", StatsSpan.Week to "2026-12-14"), core.overviewOfRequests)

        // A span change starts over at the current period.
        viewModel.setSpan(StatsSpan.Month)
        advanceUntilIdle()
        assertEquals(null, viewModel.state.value.anchor)
        assertEquals(listOf(StatsSpan.Week to 0, StatsSpan.Month to 0), core.overviewRequests)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun drillingIntoABarGoesOneSpanInAndBackRestoresThePeriodAndScroll() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.setSpan(StatsSpan.Year)
        advanceUntilIdle()
        val year = overview(StatsSpan.Year, "2026-01-01", "2026-12-31")
        core.statsEvents.emit(StatsEvent.Overview(3, year))
        advanceUntilIdle()

        viewModel.drill(StatsBar("2026-03-01", "2026-03-31", totals(minutes = 90), sessions = 4), 5, 21)
        advanceUntilIdle()
        assertEquals(listOf(StatsSpan.Month to "2026-03-01"), core.overviewOfRequests)
        assertEquals(StatsSpan.Month, viewModel.state.value.span)
        assertEquals(1, viewModel.state.value.drill.size)

        core.statsEvents.emit(StatsEvent.Overview(4, overview(StatsSpan.Month, "2026-03-01", "2026-03-31")))
        advanceUntilIdle()
        assertEquals("2026-03-01", viewModel.state.value.overview?.firstDay)

        viewModel.back()
        advanceUntilIdle()
        assertEquals(StatsSpan.Year, viewModel.state.value.span)
        assertEquals(year, viewModel.state.value.overview, "the drilled-from view comes back at once")
        assertEquals(5, viewModel.state.value.restoreScroll?.index)
        assertEquals(21, viewModel.state.value.restoreScroll?.offset)
        assertTrue(viewModel.state.value.drill.isEmpty())
        assertEquals(listOf(StatsSpan.Month to "2026-03-01", StatsSpan.Year to "2026-01-01"), core.overviewOfRequests)

        // Back again leaves the screen.
        viewModel.back()
        assertEquals(false, viewModel.state.value.visible)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aStaleReplyAfterAQuickChangeIsDropped() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        core.statsEvents.emit(
            StatsEvent.Overview(1, overview(StatsSpan.Week, "2026-12-14", "2026-12-20", hasOlder = true)),
        )
        advanceUntilIdle()

        // Older, then a span change before the older reply lands.
        viewModel.older()
        viewModel.setSpan(StatsSpan.Month)
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Overview(3, overview(StatsSpan.Week, "2026-12-07", "2026-12-13")))
        advanceUntilIdle()
        assertEquals("2026-12-14", viewModel.state.value.overview?.firstDay, "the older week is stale")

        core.statsEvents.emit(StatsEvent.Overview(4, overview(StatsSpan.Month, "2026-12-01", "2026-12-31")))
        advanceUntilIdle()
        assertEquals(StatsSpan.Month, viewModel.state.value.overview?.span)
        assertEquals("2026-12-01", viewModel.state.value.overview?.firstDay)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aSavedGoalShowsOnHomeAtOnceAndRefreshesTheOverview() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.savedStatsGoal = StatsGoal(StatsGoalKind.Time, 30, 0)
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Overview(1, overview(StatsSpan.Week)))
        advanceUntilIdle()

        viewModel.editGoal()
        advanceUntilIdle()
        assertEquals(GoalDraft(StatsGoalChoice.Time, StatsGoalKind.Time, 30, 50), viewModel.state.value.goalDraft)

        viewModel.stepGoal(up = true)
        advanceUntilIdle()
        val saved = StatsGoal(StatsGoalKind.Time, 45, 50)
        assertEquals(listOf(saved), core.savedGoals)
        assertEquals(saved, viewModel.state.value.goal)
        assertEquals(saved, core.savedStatsGoal)
        assertEquals(1L, viewModel.state.value.homeRefresh, "Home's card asks again")
        assertEquals(2, core.overviewRequests.size, "the shown period is asked again")
        assertNull(viewModel.state.value.notice)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aGoalSteppedBackBeforeItsSaveReturnsIsSavedToo() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val saved = StatsGoal(StatsGoalKind.Time, 30, 50)
        core.savedStatsGoal = saved
        val viewModel = StatsViewModel(core)
        advanceUntilIdle()

        viewModel.editGoal()
        viewModel.stepGoal(up = true)
        viewModel.stepGoal(up = false)
        advanceUntilIdle()
        assertEquals(saved, core.savedStatsGoal, "what the editor shows")
        assertEquals(saved, viewModel.state.value.goal)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun reopeningStartsAtThisWeek() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        viewModel.setSpan(StatsSpan.Year)
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Overview(3, overview(StatsSpan.Year)))
        advanceUntilIdle()

        viewModel.close()
        viewModel.open()
        assertEquals(StatsSpan.Week, viewModel.state.value.span)
        assertNull(viewModel.state.value.overview, "last visit's year doesn't show as this week")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aFailedGoalSaveIsToldAndPutsTheEditorBack() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.savedStatsGoal = StatsGoal(StatsGoalKind.Time, 30, 0)
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        core.goalSaveFails = true

        viewModel.editGoal()
        advanceUntilIdle()
        viewModel.stepGoal(up = true)
        advanceUntilIdle()
        assertEquals("stats-goal-save-error", viewModel.state.value.notice?.messageId)
        assertEquals(0L, viewModel.state.value.homeRefresh, "nothing changed on Home")
        assertEquals(GoalDraft.of(core.savedStatsGoal!!), viewModel.state.value.goalDraft, "the editor shows what is saved")
        assertEquals(StatsGoal(StatsGoalKind.Time, 30, 0), viewModel.state.value.goal)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aResetFlushesTheOpenReaderAndThenEmptiesTheScreens() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val session = FakeReaderSession("book")
        core.reader.value = session
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()

        viewModel.askReset()
        assertEquals(true, viewModel.state.value.confirmReset)
        viewModel.confirmReset()
        advanceUntilIdle()
        assertTrue(session.inBackground, "the open reader flushed before the reset")
        assertEquals(listOf<String?>(null), core.resetRequests)

        core.statsEvents.emit(StatsEvent.Reset(3, null, null))
        advanceUntilIdle()
        assertEquals("stats-reset-done", viewModel.state.value.notice?.messageId)
        assertEquals(1L, viewModel.state.value.homeRefresh)
        assertEquals(2, core.overviewRequests.size, "Overview asks again")
        assertEquals(2, core.bookRequests, "Books asks again")

        // A failed reset is told and leaves the figures alone.
        viewModel.noticeShown(viewModel.state.value.notice!!.id)
        viewModel.confirmReset()
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Reset(5, null, "boom"))
        advanceUntilIdle()
        assertEquals("stats-reset-error", viewModel.state.value.notice?.messageId)
        assertEquals(1L, viewModel.state.value.homeRefresh)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun theCalendarWaitsForTodayThenStepsByMonthStoppingAtTheEdges() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.setTab(StatsTab.Calendar)
        advanceUntilIdle()
        assertTrue(core.calendarRequests.isEmpty(), "the model's today isn't known yet")

        core.statsEvents.emit(StatsEvent.Overview(1, overview(StatsSpan.Week, todayDay = "2026-12-23")))
        advanceUntilIdle()
        assertEquals(listOf<Triple<StatsCalendarKind, String, String?>>(Triple(StatsCalendarKind.Month, "2026-12-23", null)), core.calendarRequests)

        core.statsEvents.emit(
            StatsEvent.Calendar(
                3,
                calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", hasOlder = true, hasNewer = false),
            ),
        )
        advanceUntilIdle()
        assertEquals("2026-12-01", viewModel.state.value.calendar?.firstDay)

        // The current month is the newest: forward stops at hasNewer.
        viewModel.stepCalendar(forward = true)
        advanceUntilIdle()
        assertEquals(1, core.calendarRequests.size)

        // Older steps a whole month back, from the requested day.
        viewModel.stepCalendar(forward = false)
        advanceUntilIdle()
        assertEquals(Triple(StatsCalendarKind.Month, "2026-11-01", null), core.calendarRequests.last())
        core.statsEvents.emit(
            StatsEvent.Calendar(
                4,
                calendar(StatsCalendarKind.Month, "2026-11-01", "2026-11-30", hasOlder = false, hasNewer = true),
            ),
        )
        advanceUntilIdle()

        // The oldest month is the other edge: back stops at hasOlder.
        viewModel.stepCalendar(forward = false)
        advanceUntilIdle()
        assertEquals(2, core.calendarRequests.size)

        // The year view keeps the asked day; a year step crosses the boundary.
        viewModel.setCalendarKind(StatsCalendarKind.Year)
        advanceUntilIdle()
        assertEquals(Triple(StatsCalendarKind.Year, "2026-11-01", null), core.calendarRequests.last())
        core.statsEvents.emit(
            StatsEvent.Calendar(
                5,
                calendar(StatsCalendarKind.Year, "2026-01-01", "2026-12-31", hasOlder = true, hasNewer = false),
            ),
        )
        advanceUntilIdle()
        viewModel.stepCalendar(forward = false)
        advanceUntilIdle()
        assertEquals(Triple(StatsCalendarKind.Year, "2025-01-01", null), core.calendarRequests.last())
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aQuickRunOfCalendarStepsShowsTheLastMonthAskedForWithoutEmptying() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.setTab(StatsTab.Calendar)
        core.statsEvents.emit(StatsEvent.Overview(1, overview(StatsSpan.Week, todayDay = "2026-12-23")))
        advanceUntilIdle()
        core.statsEvents.emit(
            StatsEvent.Calendar(
                3,
                calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", hasOlder = true, hasNewer = false),
            ),
        )
        advanceUntilIdle()

        viewModel.stepCalendar(forward = false)
        viewModel.stepCalendar(forward = false)
        viewModel.stepCalendar(forward = false)
        advanceUntilIdle()
        assertEquals(
            listOf("2026-11-01", "2026-10-01", "2026-09-01"),
            core.calendarRequests.drop(1).map { it.second },
            "each swipe steps a month on from the asked one",
        )
        assertEquals("2026-12-01", viewModel.state.value.calendar?.firstDay, "the shown month stays while the next loads")

        // The newest answer lands first, then the older ones arrive late.
        core.statsEvents.emit(
            StatsEvent.Calendar(
                6,
                calendar(StatsCalendarKind.Month, "2026-09-01", "2026-09-30", hasOlder = true, hasNewer = true),
            ),
        )
        advanceUntilIdle()
        assertEquals("2026-09-01", viewModel.state.value.calendar?.firstDay)
        core.statsEvents.emit(StatsEvent.Calendar(5, calendar(StatsCalendarKind.Month, "2026-10-01", "2026-10-31")))
        core.statsEvents.emit(StatsEvent.Calendar(4, calendar(StatsCalendarKind.Month, "2026-11-01", "2026-11-30")))
        advanceUntilIdle()
        assertEquals("2026-09-01", viewModel.state.value.calendar?.firstDay, "an older answer never lands")

        // The shown September says there is more, but a quick run stops at this month.
        repeat(6) { viewModel.stepCalendar(forward = true) }
        advanceUntilIdle()
        assertEquals(listOf("2026-10-01", "2026-11-01", "2026-12-01"), core.calendarRequests.takeLast(3).map { it.second })
        assertEquals(7, core.calendarRequests.size)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun anEmptyDayOpensItsSheetAndBackFromABookKeepsIt() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()

        viewModel.openDay("2026-12-15")
        advanceUntilIdle()
        assertEquals(listOf<Pair<String, String?>>("2026-12-15" to null), core.dayRequests)
        core.statsEvents.emit(StatsEvent.Day(3, emptyDay("2026-12-15")))
        advanceUntilIdle()
        assertEquals("2026-12-15", viewModel.state.value.daySheet)
        assertEquals(0L, viewModel.state.value.day?.totals?.secs, "an empty day answers honestly")
        assertTrue(viewModel.state.value.day?.sessions?.isEmpty() == true)

        // A row opens the book's page; Back leaves the day and its grouping as they were.
        viewModel.setDayGroup(StatsDayGroup.Books)
        viewModel.showBookById("a")
        advanceUntilIdle()
        assertEquals(listOf("a"), core.bookDetailRequests)
        core.statsEvents.emit(StatsEvent.Book(4, "a", StatsBookDetail(book = book("a"), reads = emptyList())))
        advanceUntilIdle()
        assertEquals("a", viewModel.state.value.bookPage?.book?.bookId)
        viewModel.dismissBook()
        assertEquals("2026-12-15", viewModel.state.value.daySheet, "the day stays open")
        assertEquals(StatsDayGroup.Books, viewModel.state.value.dayGroup, "the grouping stays")
        assertNull(viewModel.state.value.bookPage)

        viewModel.dismissDay()
        assertNull(viewModel.state.value.daySheet)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aWeekChartsBarOpensItsDaySheet() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        core.statsEvents.emit(
            StatsEvent.Overview(1, overview(StatsSpan.Week, "2026-12-14", "2026-12-20", todayDay = "2026-12-20")),
        )
        advanceUntilIdle()

        viewModel.drill(StatsBar("2026-12-16", "2026-12-16", totals(minutes = 25), sessions = 1), 0, 0)
        advanceUntilIdle()
        assertEquals(listOf<Pair<String, String?>>("2026-12-16" to null), core.dayRequests)
        assertEquals("2026-12-16", viewModel.state.value.daySheet)
        assertEquals(StatsSpan.Week, viewModel.state.value.span, "a week's bar doesn't drill a span in")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun theYearsSheetOffersEveryYearWithHistoryAndJumpsKeepingTheMonth() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.setTab(StatsTab.Calendar)
        core.statsEvents.emit(StatsEvent.Overview(1, overview(StatsSpan.Week, todayDay = "2026-12-23")))
        advanceUntilIdle()
        core.statsEvents.emit(
            StatsEvent.Calendar(
                3,
                calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", hasOlder = true, hasNewer = false),
            ),
        )
        advanceUntilIdle()

        viewModel.openYears()
        advanceUntilIdle()
        assertEquals(StatsSheet.Years, viewModel.state.value.sheet)
        assertEquals(
            listOf(StatsSpan.Week to 0, StatsSpan.AllTime to 0),
            core.overviewRequests,
            "one AllTime overview answers the years",
        )
        core.statsEvents.emit(
            StatsEvent.Overview(4, overview(StatsSpan.AllTime, "2025-09-01", "2026-12-31", todayDay = "2026-12-23")),
        )
        advanceUntilIdle()
        assertEquals(listOf(2026, 2025), viewModel.state.value.years)
        assertEquals(StatsSpan.Week, viewModel.state.value.overview?.span, "the shown overview is untouched")

        viewModel.jumpToYear(2025)
        advanceUntilIdle()
        assertEquals(Triple(StatsCalendarKind.Month, "2025-12-01", null), core.calendarRequests.last())
        assertNull(viewModel.state.value.sheet)

        // Back in a year that hasn't reached that month yet, it stops at today.
        core.statsEvents.emit(StatsEvent.Overview(5, overview(StatsSpan.Week, todayDay = "2026-03-10")))
        advanceUntilIdle()
        viewModel.jumpToYear(2026)
        advanceUntilIdle()
        assertEquals("2026-03-10", core.calendarRequests.last().second)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aDeadWorkerLeavesTheYearsSheetAbleToAskAgain() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.openYears()
        advanceUntilIdle()
        assertEquals(2, core.overviewRequests.size, "open's week and the years' AllTime")

        core.statsEvents.emit(StatsEvent.WorkerGone)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.loadFailed)

        // The sheet's next open asks the fresh object instead of waiting for good.
        viewModel.dismissSheet()
        viewModel.openYears()
        advanceUntilIdle()
        assertEquals(3, core.overviewRequests.size)

        // A book's reset under way fails with it rather than staying busy.
        viewModel.showBook(book("a"))
        viewModel.confirmBookReset()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.resettingBook)
        core.statsEvents.emit(StatsEvent.WorkerGone)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.resettingBook)
        assertEquals("stats-reset-error", viewModel.state.value.notice?.messageId)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aBookPageOpensFromARowLoadsItsReadsAndKeepsWhatIsBehindIt() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.openDay("2026-12-15")
        advanceUntilIdle()

        // A Books row: the page is up at once, named by the row's line; its
        // figures and timeline wait for the model's own line.
        viewModel.showBook(book("a"))
        assertEquals("a", viewModel.state.value.bookPage?.book?.bookId)
        assertTrue(viewModel.state.value.bookPage?.loaded == false)
        assertTrue(core.calendarRequests.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf("a"), core.bookDetailRequests)

        // The model's line brings the figures, the reads and the timeline.
        val reads = listOf(read(1, "2026-11-01", "2026-12-01"), read(2, "2026-12-10", "2026-12-15"))
        core.statsEvents.emit(StatsEvent.Book(20, "a", StatsBookDetail(book("a"), reads)))
        core.statsEvents.emit(
            StatsEvent.Calendar(
                21,
                calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", bookId = "a"),
            ),
        )
        advanceUntilIdle()
        assertTrue(viewModel.state.value.bookPage?.loaded == true)
        assertEquals(2, viewModel.state.value.bookPage?.reads?.size)
        assertEquals(
            listOf<Triple<StatsCalendarKind, String, String?>>(Triple(StatsCalendarKind.Month, "2026-12-15", "a")),
            core.calendarRequests,
        )
        assertEquals("a", viewModel.state.value.bookCalendar?.bookId)

        // Choosing a read keeps the figures on it; the timeline's day opens scoped.
        viewModel.setBookRead(2)
        assertEquals(2, viewModel.state.value.bookPage?.read)
        viewModel.openBookDay("2026-12-10")
        advanceUntilIdle()
        assertEquals(listOf("2026-12-15" to null, "2026-12-10" to "a"), core.dayRequests)
        core.statsEvents.emit(StatsEvent.Day(22, emptyDay("2026-12-10").copy(bookId = "a")))
        advanceUntilIdle()
        assertEquals("a", viewModel.state.value.bookDay?.bookId)

        // Back closes the page; the day sheet behind it was never touched.
        viewModel.back()
        assertNull(viewModel.state.value.bookPage)
        assertEquals("2026-12-15", viewModel.state.value.daySheet)
        assertTrue(viewModel.state.value.visible, "Back leaves the screen")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun seeAllOpensTheShownPeriodsBooksAndLeavingTheScopeShowsTheWholeList() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        core.statsEvents.emit(
            StatsEvent.Overview(1, overview(StatsSpan.Week, "2026-12-14", "2026-12-20", todayDay = "2026-12-16")),
        )
        advanceUntilIdle()
        val booksAsked = core.bookRequests

        viewModel.setBookQuery("dune")
        viewModel.setBookFilter(StatsBookFilter.Finished)
        viewModel.seeAllBooks()
        assertEquals(StatsTab.Books, viewModel.state.value.tab)
        assertEquals("", viewModel.state.value.bookQuery, "an earlier search hides none of them")
        assertEquals(StatsBookFilter.All, viewModel.state.value.bookFilter)
        assertEquals(StatsScope(StatsSpan.Week, "2026-12-14", "2026-12-20"), viewModel.state.value.bookScope)

        viewModel.clearBookScope()
        advanceUntilIdle()
        assertNull(viewModel.state.value.bookScope)
        assertEquals(booksAsked, core.bookRequests, "the whole list is already loaded")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun theStatusChipsFilterTheLoadedListWithoutAskingTheModel() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        val booksAsked = core.bookRequests

        viewModel.setBookFilter(StatsBookFilter.Finished)
        assertEquals(StatsBookFilter.Finished, viewModel.state.value.bookFilter)
        assertEquals(booksAsked, core.bookRequests, "the chip filters the loaded list; the model is not asked again")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aBookResetAsksThenResetsOnlyThatBookAndRefreshes() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.showBook(book("a"))
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Book(20, "a", StatsBookDetail(book("a"), emptyList())))
        advanceUntilIdle()
        val overviewAsked = core.overviewRequests.size

        viewModel.askBookReset()
        assertTrue(viewModel.state.value.confirmBookReset)
        viewModel.dismissBookReset()
        assertFalse(viewModel.state.value.confirmBookReset)

        viewModel.askBookReset()
        viewModel.confirmBookReset()
        advanceUntilIdle()
        assertEquals(listOf<String?>("a"), core.resetRequests, "only this book's reading is reset")
        assertTrue(viewModel.state.value.resettingBook)
        assertFalse(viewModel.state.value.confirmBookReset)

        // The answer tells, refreshes the figures and asks for the open page again.
        core.statsEvents.emit(StatsEvent.Reset(30, "a", null))
        advanceUntilIdle()
        assertFalse(viewModel.state.value.resettingBook)
        assertEquals("stats-reset-done", viewModel.state.value.notice?.messageId)
        assertEquals(overviewAsked + 1, core.overviewRequests.size)
        assertEquals(2, core.bookDetailRequests.size, "the open page asks again")

        // A failure is told and changes nothing.
        viewModel.askBookReset()
        viewModel.confirmBookReset()
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Reset(31, "a", "the file is gone"))
        advanceUntilIdle()
        assertEquals("stats-reset-error", viewModel.state.value.notice?.messageId)
        assertEquals(overviewAsked + 1, core.overviewRequests.size, "a failed reset refreshes nothing")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aBookResetAsksAgainForTheCalendarAndDayBehindItOnBack() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.setTab(StatsTab.Calendar)
        core.statsEvents.emit(
            StatsEvent.Overview(1, overview(StatsSpan.Week, "2026-12-14", "2026-12-20", todayDay = "2026-12-16")),
        )
        advanceUntilIdle()
        core.answerCalendar(calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31"))
        advanceUntilIdle()
        viewModel.openDay("2026-12-15")
        advanceUntilIdle()
        core.answerDay(emptyDay("2026-12-15"))
        advanceUntilIdle()

        // The day's book row opens the page; its timeline takes the calendar lane.
        viewModel.showBookById("a", title = "Dune")
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Book(20, "a", StatsBookDetail(book("a"), emptyList())))
        advanceUntilIdle()
        assertEquals(Triple(StatsCalendarKind.Month, "2026-12-15", "a"), core.calendarRequests.last())
        core.answerCalendar(calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", bookId = "a"))
        advanceUntilIdle()

        // A reset refreshes the page's own calendar only; the tab's waits behind it.
        val calendars = core.calendarRequests.size
        val days = core.dayRequests.size
        viewModel.askBookReset()
        viewModel.confirmBookReset()
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Reset(30, "a", null))
        advanceUntilIdle()
        assertEquals(calendars + 1, core.calendarRequests.size, "only the page's calendar is asked while it is open")
        assertEquals("a", core.calendarRequests.last().third)
        assertEquals(days, core.dayRequests.size, "the tab's day sheet is not asked behind the page")

        // Back asks again for the tab's calendar and its day sheet, and their
        // answers (the newest on each lane) land.
        viewModel.back()
        advanceUntilIdle()
        assertNull(viewModel.state.value.bookPage)
        assertEquals(Triple(StatsCalendarKind.Month, "2026-12-16", null), core.calendarRequests.last())
        assertEquals("2026-12-15" to null, core.dayRequests.last())
        core.answerCalendar(calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", hasNewer = true))
        core.answerDay(emptyDay("2026-12-15").copy(totals = totals(minutes = 20)))
        advanceUntilIdle()
        assertTrue(viewModel.state.value.calendar?.hasNewer == true, "the tab's calendar answer is taken")
        assertEquals(20L, viewModel.state.value.day?.totals?.minutes, "the day sheet's answer is taken")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aBookWhoseReadingIsGoneSaysSoInsteadOfKeepingStaleFigures() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.showBook(book("a"))
        core.statsEvents.emit(StatsEvent.Book(20, "a", StatsBookDetail(book("a"), emptyList())))
        advanceUntilIdle()
        assertEquals(30L, viewModel.state.value.bookPage?.book?.totals?.minutes)

        // The model has nothing left for it: the page keeps the name and drops the figures.
        viewModel.showBookById("b", title = "Emma")
        // An answer to the page before it can still arrive after this one opened.
        core.statsEvents.emit(StatsEvent.Book(20, "a", StatsBookDetail(book("a"), emptyList())))
        advanceUntilIdle()
        assertEquals("b", viewModel.state.value.bookPage?.book?.bookId, "another book's answer is not this page's")
        core.statsEvents.emit(StatsEvent.Book(21, "b", null))
        advanceUntilIdle()
        val page = viewModel.state.value.bookPage
        assertEquals("b", page?.book?.bookId)
        assertEquals("Emma", page?.book?.title)
        assertEquals(0L, page?.book?.totals?.minutes)
        assertTrue(page?.reads?.isEmpty() == true)
        assertEquals(true, page?.loaded)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun readAgainIsOfferedOnlyForAFinishedBookStillInTheLibrary() {
        assertFalse(book("a").canReadAgain(), "a book being read is not offered")
        val finished = book("a").copy(finished = true, status = StatsBookStatus.Finished)
        assertTrue(finished.canReadAgain())
        assertFalse(finished.copy(status = StatsBookStatus.Rereading).canReadAgain(), "a re-read is not offered again")
        assertFalse(finished.copy(status = StatsBookStatus.DidNotFinish).canReadAgain())
        assertFalse(finished.copy(removed = true).canReadAgain(), "a removed book is not offered")
    }

    @Test
    fun theReadAgainConfirmationAsksAndDismisses() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.showBookById("a", title = "Dune")
        advanceUntilIdle()
        assertFalse(viewModel.state.value.confirmBookReread)

        viewModel.askBookReread()
        assertTrue(viewModel.state.value.confirmBookReread)
        viewModel.dismissBookReread()
        assertFalse(viewModel.state.value.confirmBookReread)

        // Leaving the page drops a confirmation left open.
        viewModel.askBookReread()
        viewModel.dismissBook()
        assertFalse(viewModel.state.value.confirmBookReread)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aBookPageOpenedFromOutsideLoadsTheOverviewForTheTimelinesToday() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        // The statistics screen was never opened, so no overview is loaded.
        viewModel.showBookById("a", title = "Dune")
        advanceUntilIdle()
        assertEquals(listOf(StatsSpan.Week to 0), core.overviewRequests, "today is asked for with the page")

        core.statsEvents.emit(StatsEvent.Overview(1, overview(StatsSpan.Week, todayDay = "2026-12-23")))
        advanceUntilIdle()
        assertEquals("2026-12-23", viewModel.state.value.overview?.todayDay)
        assertFalse(viewModel.state.value.visible, "the statistics screen itself stays closed")

        // Back from the page: Book details or the finish screen shows again.
        viewModel.back()
        assertNull(viewModel.state.value.bookPage)
        assertFalse(viewModel.state.value.visible)

        // Nothing of statistics shows: coming back to the app asks for nothing.
        viewModel.returned()
        advanceUntilIdle()
        assertEquals(1, core.overviewRequests.size)
        // Opened again, maybe on another day: today is asked for again.
        viewModel.showBookById("a", title = "Dune")
        advanceUntilIdle()
        assertEquals(2, core.overviewRequests.size)
        viewModel.returned()
        advanceUntilIdle()
        assertEquals(3, core.overviewRequests.size, "and when the app comes back with the page open")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun comingBackOnAnotherDayRefreshesTodayAndKeepsWhatIsShown() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        val november = overview(StatsSpan.Month, "2026-11-01", "2026-11-30", todayDay = "2026-12-31")
        viewModel.setSpan(StatsSpan.Month)
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Overview(10, november.copy(firstDay = "2026-12-01", hasOlder = true)))
        advanceUntilIdle()
        viewModel.older()
        advanceUntilIdle()
        core.statsEvents.emit(StatsEvent.Overview(11, november))
        viewModel.setTab(StatsTab.Calendar)
        advanceUntilIdle()
        viewModel.openDay("2026-12-30")
        advanceUntilIdle()
        val before = viewModel.state.value
        val periods = core.overviewOfRequests.size
        val days = core.dayRequests.size

        viewModel.returned()
        advanceUntilIdle()
        assertEquals(
            listOf(StatsSpan.Month to "2026-11-30"), core.overviewOfRequests.drop(periods), "the shown period is asked again",
        )
        assertEquals(listOf<Pair<String, String?>>("2026-12-30" to null), core.dayRequests.drop(days))
        core.statsEvents.emit(StatsEvent.Overview(20, november.copy(todayDay = "2027-01-01")))
        core.answerCalendar(calendar(StatsCalendarKind.Month, "2026-12-01", "2026-12-31", hasNewer = true))
        advanceUntilIdle()
        val after = viewModel.state.value
        assertEquals(before.anchor, after.anchor)
        assertEquals(before.scrollToken, after.scrollToken, "the list stays where it was scrolled")
        assertEquals("2026-12-30", after.daySheet)
        assertEquals("2027-01-01", after.overview?.todayDay)
        viewModel.stepCalendar(forward = true)
        assertEquals("2027-01-01", viewModel.state.value.calendarDay, "the new month can be stepped to")
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun backFromABookPageOpenedOverTheStatisticsScreenLeavesItOpen() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = StatsViewModel(core)
        viewModel.open()
        advanceUntilIdle()
        viewModel.showBookById("a", title = "Dune")
        advanceUntilIdle()
        viewModel.back()
        assertNull(viewModel.state.value.bookPage)
        assertTrue(viewModel.state.value.visible, "the statistics screen is what shows again")
        viewModel.viewModelScope.cancel()
    }

    private fun read(index: Int, first: String, last: String) = StatsRead(
        index = index,
        firstDay = first,
        lastDay = last,
        finishDay = null,
        ended = false,
        totals = totals(minutes = 30),
        sessions = 1,
        daysRead = 1,
        longestSessionSecs = 1800,
    )
    private fun calendar(
        kind: StatsCalendarKind,
        firstDay: String,
        lastDay: String,
        hasOlder: Boolean = false,
        hasNewer: Boolean = false,
        bookId: String? = null,
    ) = StatsCalendar(
        kind = kind,
        firstDay = firstDay,
        lastDay = lastDay,
        hasOlder = hasOlder,
        hasNewer = hasNewer,
        lead = 0,
        days = emptyList(),
        books = emptyList(),
        bookId = bookId,
    )

    private fun emptyDay(day: String) = StatsDay(
        day = day,
        totals = totals(),
        sessions = emptyList(),
        books = emptyList(),
        bookId = null,
    )

    private fun book(id: String) = StatsBook(
        bookId = id,
        title = "Dune",
        authors = "Frank Herbert",
        totals = totals(minutes = 30),
        sessions = 1,
        daysRead = 1,
        firstReadDay = "2026-12-15",
        lastReadDay = "2026-12-15",
        finishedDays = emptyList(),
        finished = false,
        status = StatsBookStatus.Reading,
        removed = false,
    )

    private fun totals(secs: Long = 0, minutes: Long = 0, pages: Long = 0) = StatsTotals(secs, minutes, pages, null)

    private fun habits(sessions: Int = 0) = StatsHabits(
        sessions = sessions,
        averageSessionSecs = 0,
        longestSessionSecs = 0,
        morningSecs = 0,
        afternoonSecs = 0,
        eveningSecs = 0,
        nightSecs = 0,
        weekdaySecs = emptyList(),
        bestDay = null,
        bestDaySecs = 0,
        bestMonth = null,
        bestMonthSecs = 0,
        bestYear = null,
        bestYearSecs = 0,
    )

    private fun overview(
        span: StatsSpan,
        firstDay: String = "2026-12-01",
        lastDay: String = "2026-12-31",
        hasOlder: Boolean = false,
        hasNewer: Boolean = false,
        todayDay: String = "2026-12-16",
        previousCovered: Boolean = false,
    ) = StatsOverview(
        span = span,
        firstDay = firstDay,
        lastDay = lastDay,
        hasOlder = hasOlder,
        hasNewer = hasNewer,
        totals = totals(),
        daysRead = 0,
        booksFinished = 0,
        secsPerReadingDay = 0,
        bars = emptyList(),
        previous = totals(),
        previousSessions = 0,
        previousCovered = previousCovered,
        habits = habits(),
        currentStreak = 0,
        longestStreak = 0,
        week = totals(),
        weekDaysRead = 0,
        today = totals(),
        todayDay = todayDay,
        goal = StatsGoal(StatsGoalKind.Time, 30, 0),
        goalMetToday = false,
        empty = false,
        books = emptyList(),
    )
}
