package app.versoreader.shared.stats

import app.versoreader.shared.core.StatsCalendar
import app.versoreader.shared.core.StatsCalendarDay
import app.versoreader.shared.core.StatsCalendarKind
import app.versoreader.shared.core.StatsDay
import app.versoreader.shared.core.StatsGoal
import app.versoreader.shared.core.StatsGoalKind
import app.versoreader.shared.core.StatsHabits
import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsSession
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.StatsTotals
import app.versoreader.shared.core.Strings
import kotlin.test.Test
import kotlin.test.assertEquals

class StatsTextTest {
    private val strings = TestStrings()

    @Test
    fun theComparisonCountsTheChangeAgainstThePreviousPeriod() {
        val week = overview(
            span = StatsSpan.Week,
            total = totals(minutes = 150),
            previous = totals(minutes = 100),
            previousCovered = true,
        )
        assertEquals("↑ 50% vs. last week", strings.comparison(week, StatsMetric.Time))

        // A period still running compares the same point of the one before.
        assertEquals(
            "↑ 50% vs. same point last week",
            strings.comparison(week.copy(todayDay = "2026-12-16"), StatsMetric.Time),
        )

        val down = overview(
            span = StatsSpan.Month,
            total = totals(pages = 50),
            previous = totals(pages = 100),
            previousCovered = true,
        )
        assertEquals("↓ 50% vs. last month", strings.comparison(down, StatsMetric.Pages))

        val same = overview(
            span = StatsSpan.Year,
            total = totals(minutes = 100),
            previous = totals(minutes = 100),
            previousCovered = true,
        )
        assertEquals("Unchanged vs. last year", strings.comparison(same, StatsMetric.Time))
    }

    @Test
    fun nothingLikeForLikeShowsDaysReadInsteadOfAPercentage() {
        // The previous period isn't covered by history.
        val uncovered = overview(
            span = StatsSpan.Week,
            total = totals(minutes = 150),
            previous = totals(minutes = 100),
            previousCovered = false,
            daysRead = 3,
        )
        assertEquals("3 reading days", strings.comparison(uncovered, StatsMetric.Time))

        // Nothing was read in the previous period: 0 never becomes a percentage.
        val nothingBefore = uncovered.copy(previous = totals(), previousCovered = true)
        assertEquals("3 reading days", strings.comparison(nothingBefore, StatsMetric.Time))

        // All time has no period before it.
        val allTime = uncovered.copy(span = StatsSpan.AllTime, previousCovered = true)
        assertEquals("3 reading days", strings.comparison(allTime, StatsMetric.Time))

        val none = uncovered.copy(daysRead = 0)
        assertEquals("0 reading days", strings.comparison(none, StatsMetric.Time))
    }

    @Test
    fun theSessionsMetricComparesSessionCounts() {
        val week = overview(
            span = StatsSpan.Week,
            previousSessions = 4,
            previousCovered = true,
            sessions = 6,
        )
        assertEquals("↑ 50% vs. last week", strings.comparison(week, StatsMetric.Sessions))
    }

    @Test
    fun theGoalStepperFollowsItsGrid() {
        assertEquals(30, steppedGoal(StatsGoalKind.Time, 15, up = true))
        assertEquals(15, steppedGoal(StatsGoalKind.Time, 25, up = false))
        assertEquals(30, steppedGoal(StatsGoalKind.Time, 25, up = true))
        assertEquals(480, steppedGoal(StatsGoalKind.Time, 480, up = true))
        assertEquals(5, steppedGoal(StatsGoalKind.Pages, 5, up = false))
        assertEquals(10, steppedGoal(StatsGoalKind.Pages, 5, up = true))
        // The page grid is 5 up to 50, 10 up to 200, then 50.
        assertEquals(45, steppedGoal(StatsGoalKind.Pages, 50, up = false))
        assertEquals(60, steppedGoal(StatsGoalKind.Pages, 50, up = true))
        assertEquals(50, steppedGoal(StatsGoalKind.Pages, 55, up = false))
        assertEquals(250, steppedGoal(StatsGoalKind.Pages, 200, up = true))
        assertEquals(1000, steppedGoal(StatsGoalKind.Pages, 1000, up = true))
    }

    @Test
    fun aDraftSavesOffWithTheShownValueStillKept() {
        // Time 60 active, switched off: the time value survives for the next switch back.
        val off = GoalDraft(StatsGoalChoice.Off, StatsGoalKind.Time, minutes = 60, pages = 50).toGoal()
        assertEquals(StatsGoal(StatsGoalKind.Pages, 60, 0), off)
        assertEquals(0, off.target)

        // Opening that off goal again shows Off with 60 minutes still there.
        val draft = GoalDraft.of(off)
        assertEquals(StatsGoalChoice.Off, draft.choice)
        assertEquals(StatsGoalKind.Time, draft.kind)
        assertEquals(60, draft.minutes)
        assertEquals(StatsGoal(StatsGoalKind.Time, 60, 50), draft.copy(choice = StatsGoalChoice.Time).toGoal())
    }

    @Test
    fun aLocalDayStepsADayAtATime() {
        assertEquals("2026-03-01", CivilDay.parse("2026-02-28")!!.plusDays(1).toString())
        assertEquals("2025-12-31", CivilDay.parse("2026-01-01")!!.plusDays(-1).toString())
        assertEquals("2028-02-29", CivilDay.parse("2028-02-28")!!.plusDays(1).toString())
        assertEquals(1, CivilDay.parse("2026-12-14")!!.weekday, "a Monday")
        assertEquals(7, CivilDay.parse("2026-12-20")!!.weekday, "a Sunday")
        for (text in listOf("2026-12-14", "2025-01-01", "2026-06-30", "2027-02-28")) {
            assertEquals(text, CivilDay.fromEpochDay(CivilDay.parse(text)!!.epochDay).toString())
        }
    }

    @Test
    fun chartLabelsFollowTheSpan() {
        assertEquals("M", strings.barLabel(StatsSpan.Week, "2026-12-14", "2026-12-20"))
        assertEquals("1–7", strings.barLabel(StatsSpan.Month, "2026-12-01", "2026-12-07"))
        assertEquals("Jan", strings.barLabel(StatsSpan.Year, "2026-01-01", "2026-01-31"))
        assertEquals("2026", strings.barLabel(StatsSpan.AllTime, "2026-01-01", "2026-12-31"))
    }

    @Test
    fun aCalendarPeriodStepsToItsNeighboursAcrossYearBoundaries() {
        val january = CivilDay.parse("2026-01-15")!!
        assertEquals("2025-12-01", january.previousPeriod(StatsCalendarKind.Month).toString())
        assertEquals("2026-02-01", january.nextPeriod(StatsCalendarKind.Month).toString())
        assertEquals("2025-01-01", january.previousPeriod(StatsCalendarKind.Year).toString())
        assertEquals("2027-01-01", january.nextPeriod(StatsCalendarKind.Year).toString())

        // A 31-day month and a 28-day one still step by whole months.
        val march = CivilDay.parse("2026-03-31")!!
        assertEquals("2026-02-01", march.previousPeriod(StatsCalendarKind.Month).toString())
        assertEquals("2026-04-01", march.nextPeriod(StatsCalendarKind.Month).toString())
        val december = CivilDay.parse("2026-12-05")!!
        assertEquals("2026-11-01", december.previousPeriod(StatsCalendarKind.Month).toString())
        assertEquals("2027-01-01", december.nextPeriod(StatsCalendarKind.Month).toString())
    }

    @Test
    fun theCalendarNamesItsPeriodAndCountsItsDaysAndFigures() {
        val calendar = StatsCalendar(
            kind = StatsCalendarKind.Month,
            firstDay = "2026-12-01",
            lastDay = "2026-12-31",
            hasOlder = true,
            hasNewer = false,
            lead = 1,
            days = listOf(
                day("2026-12-01", secs = 2700, minutes = 45, pages = 30, met = true),
                day("2026-12-02", secs = 20),
            ),
            books = emptyList(),
            bookId = null,
        )
        assertEquals("December 2026", strings.calendarTitle(calendar))
        assertEquals("45 min · 2 days", strings.calendarTotal(calendar.days))

        assertEquals("1 Dec 2026 · 45 min, Goal met", strings.calendarDayLabel(calendar.days[0], StatsCalendarUnit.Time))
        assertEquals("1 Dec 2026 · 30 pages, Goal met", strings.calendarDayLabel(calendar.days[0], StatsCalendarUnit.Pages))
        assertEquals("2 Dec 2026 · 0 min", strings.calendarDayLabel(calendar.days[1], StatsCalendarUnit.Time))

        val summary = StatsDay(
            day = "2026-12-01",
            totals = totals(minutes = 45, pages = 32),
            sessions = listOf(
                StatsSession("a", "Dune", "09:05", "09:35", totals(minutes = 30, pages = 20)),
            ),
            books = emptyList(),
            bookId = null,
        )
        assertEquals("45 min · 32 pages · 1 session", strings.daySummary(summary))
        assertEquals("09:05 – 09:35", strings.sessionTimes("09:05", "09:35"))
    }

    private fun day(text: String, secs: Long = 0, minutes: Long = 0, pages: Long = 0, met: Boolean = false) =
        StatsCalendarDay(
            day = text,
            weekday = 0,
            totals = totals(secs = secs, minutes = minutes, pages = pages),
            shade = if (secs > 0 || minutes > 0 || pages > 0) 1 else 0,
            goalMet = met,
        )

    private fun totals(secs: Long = 0, minutes: Long = 0, pages: Long = 0) = StatsTotals(secs, minutes, pages, null)

    private fun overview(
        span: StatsSpan,
        total: StatsTotals = totals(),
        previous: StatsTotals = totals(),
        previousSessions: Int = 0,
        previousCovered: Boolean = false,
        daysRead: Int = 0,
        sessions: Int = 0,
    ) = StatsOverview(
        span = span,
        firstDay = "2026-12-14",
        lastDay = "2026-12-20",
        hasOlder = false,
        hasNewer = false,
        totals = total,
        daysRead = daysRead,
        booksFinished = 0,
        secsPerReadingDay = 0,
        bars = emptyList(),
        previous = previous,
        previousSessions = previousSessions,
        previousCovered = previousCovered,
        habits = StatsHabits(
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
        ),
        currentStreak = 0,
        longestStreak = 0,
        week = totals(),
        weekDaysRead = 0,
        today = totals(),
        // The shown week is over unless a test moves the day into it.
        todayDay = "2026-12-20",
        goal = StatsGoal(StatsGoalKind.Time, 30, 0),
        goalMetToday = false,
        empty = false,
    )

    private class TestStrings : Strings {
        override val code = "en"
        override val name = "English"

        override fun t(id: String): String = when (id) {
            "stats-compare-up" -> "↑ {percent}% vs. {period}"
            "stats-compare-down" -> "↓ {percent}% vs. {period}"
            "stats-compare-same" -> "Unchanged vs. {period}"
            "stats-compare-last-week" -> "last week"
            "stats-compare-last-month" -> "last month"
            "stats-compare-last-year" -> "last year"
            "stats-compare-point-week" -> "same point last week"
            "stats-compare-point-month" -> "same point last month"
            "stats-compare-point-year" -> "same point last year"
            "stats-bar-range" -> "{d1}–{d2}"
            "stats-month-short-1" -> "Jan"
            "stats-month-short-12" -> "Dec"
            "stats-month-long-12" -> "December"
            "stats-weekday-narrow-1" -> "M"
            "stats-period-month" -> "{month} {year}"
            "stats-date" -> "{day} {month} {year}"
            "stats-calendar-total" -> "{time} · {days}"
            "stats-day-summary" -> "{duration} · {pages} · {sessions}"
            "stats-session-times" -> "{start} – {end}"
            "stats-duration-min" -> "{minutes} min"
            "stats-duration-hours" -> "{hours} h"
            "stats-duration-hours-min" -> "{hours} h {minutes} min"
            "stats-goal-met" -> "Goal met"
            else -> id
        }

        override fun fmt(id: String, args: Map<String, String>): String =
            args.entries.fold(t(id)) { text, (key, value) -> text.replace("{$key}", value) }

        override fun count(id: String, count: Long): String = when (id) {
            "stats-reading-days" -> if (count == 1L) "1 reading day" else "$count reading days"
            "stats-days" -> if (count == 1L) "1 day" else "$count days"
            "stats-pages" -> if (count == 1L) "1 page" else "$count pages"
            "stats-sessions" -> if (count == 1L) "1 session" else "$count sessions"
            else -> t(id)
        }
    }
}
