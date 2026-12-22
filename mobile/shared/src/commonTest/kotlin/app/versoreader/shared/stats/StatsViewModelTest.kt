package app.versoreader.shared.stats

import androidx.lifecycle.viewModelScope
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

    private fun totals() = StatsTotals(secs = 0, minutes = 0, pages = 0, wordsPerMin = null)

    private fun habits() = StatsHabits(
        sessions = 0,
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

    private fun overview(span: StatsSpan) = StatsOverview(
        span = span,
        firstDay = "2026-12-01",
        lastDay = "2026-12-31",
        hasOlder = false,
        hasNewer = false,
        totals = totals(),
        daysRead = 0,
        booksFinished = 0,
        secsPerReadingDay = 0,
        bars = emptyList(),
        previous = totals(),
        previousCovered = false,
        habits = habits(),
        currentStreak = 0,
        longestStreak = 0,
        week = totals(),
        weekDaysRead = 0,
        today = totals(),
        goal = StatsGoal(StatsGoalKind.Time, minutes = 30, pages = 0),
        goalMetToday = false,
        empty = false,
    )
}
