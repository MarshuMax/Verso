package app.versoreader.shared.stats

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.StatsBar
import app.versoreader.shared.core.StatsBook
import app.versoreader.shared.core.StatsBookDetail
import app.versoreader.shared.core.StatsCalendar
import app.versoreader.shared.core.StatsCalendarKind
import app.versoreader.shared.core.StatsDay
import app.versoreader.shared.core.StatsEvent
import app.versoreader.shared.core.StatsGoal
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.core.StatsHabits
import app.versoreader.shared.core.StatsOverview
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
        assertEquals(2, core.bookRequests.size, "Books asks again")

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

        // A row opens the book's details; Back leaves the day and its grouping as they were.
        viewModel.setDayGroup(StatsDayGroup.Books)
        viewModel.showBookById("a")
        advanceUntilIdle()
        assertEquals(listOf("a"), core.bookDetailRequests)
        core.statsEvents.emit(StatsEvent.Book(4, StatsBookDetail(book = book("a"), reads = emptyList())))
        advanceUntilIdle()
        assertEquals("a", viewModel.state.value.detail?.bookId)
        viewModel.dismissBook()
        assertEquals("2026-12-15", viewModel.state.value.daySheet, "the day stays open")
        assertEquals(StatsDayGroup.Books, viewModel.state.value.dayGroup, "the grouping stays")
        assertNull(viewModel.state.value.detail)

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
        viewModel.viewModelScope.cancel()
    }

    private fun calendar(
        kind: StatsCalendarKind,
        firstDay: String,
        lastDay: String,
        hasOlder: Boolean = false,
        hasNewer: Boolean = false,
    ) = StatsCalendar(
        kind = kind,
        firstDay = firstDay,
        lastDay = lastDay,
        hasOlder = hasOlder,
        hasNewer = hasNewer,
        lead = 0,
        days = emptyList(),
        books = emptyList(),
        bookId = null,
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
    )
}
