package app.versoreader.shared.stats

import app.versoreader.shared.core.StatsBar
import app.versoreader.shared.core.StatsCalendar
import app.versoreader.shared.core.StatsCalendarDay
import app.versoreader.shared.core.StatsCalendarKind
import app.versoreader.shared.core.StatsDay
import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.StatsTotals
import app.versoreader.shared.core.Strings
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the chart and its figure count: the goal's two kinds, or whole sessions. */
enum class StatsMetric { Time, Pages, Sessions }

/** The chip's text: Time, Pages or Sessions. */
internal val StatsMetric.labelId: String
    get() = when (this) {
        StatsMetric.Time -> "stats-goal-kind-time"
        StatsMetric.Pages -> "stats-goal-kind-pages"
        StatsMetric.Sessions -> "stats-sessions-label"
    }

/** The chart figure of one total, in the metric's measure. */
internal fun StatsTotals.amount(metric: StatsMetric): Long = when (metric) {
    StatsMetric.Time -> minutes
    StatsMetric.Pages -> pages
    StatsMetric.Sessions -> 0
}

/** The chart figure of one bar, in the metric's measure. */
internal fun StatsBar.amount(metric: StatsMetric): Long = when (metric) {
    StatsMetric.Time -> totals.minutes
    StatsMetric.Pages -> totals.pages
    StatsMetric.Sessions -> sessions.toLong()
}

/** The period's figure in the metric's measure; sessions come from its habit count. */
internal fun StatsOverview.amount(metric: StatsMetric): Long = when (metric) {
    StatsMetric.Sessions -> habits.sessions.toLong()
    else -> totals.amount(metric)
}

/** A measure's amount as its figure text: a duration, pages or sessions. */
internal fun Strings.amountText(metric: StatsMetric, amount: Long): String = when (metric) {
    StatsMetric.Time -> duration(amount)
    StatsMetric.Pages -> count("stats-pages", amount)
    StatsMetric.Sessions -> count("stats-sessions", amount)
}

/** A local day, parsed from the `YYYY-MM-DD` text that crosses the bridge. */
internal data class CivilDay(val year: Int, val month: Int, val day: Int) {
    /** Days since 1970-01-01, for stepping a day at a time. */
    val epochDay: Long
        get() {
            val y = if (month <= 2) year - 1 else year
            val era = y.floorDiv(400)
            val yoe = y - era * 400
            val mp = (month + 9) % 12
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146097L + doe - 719468L
        }

    /** 1 for Monday to 7 for Sunday. */
    val weekday: Int
        get() = (epochDay + 3).mod(7) + 1

    fun plusDays(days: Long): CivilDay = fromEpochDay(epochDay + days)

    override fun toString(): String = "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        fun parse(text: String): CivilDay? {
            val parts = text.split('-')
            if (parts.size != 3) return null
            val year = parts[0].toIntOrNull() ?: return null
            val month = parts[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val day = parts[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
            return CivilDay(year, month, day)
        }

        fun fromEpochDay(days: Long): CivilDay {
            val z = days + 719468
            val era = z.floorDiv(146097)
            val doe = z - era * 146097
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
            val y = yoe + era * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val d = doy - (153 * mp + 2) / 5 + 1
            val m = if (mp < 10) mp + 3 else mp - 9
            return CivilDay((if (m <= 2) y + 1 else y).toInt(), m.toInt(), d.toInt())
        }
    }
}

/** Minutes as "25 min", "2 h" or "2 h 5 min". */
internal fun Strings.duration(minutes: Long): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0L -> fmt("stats-duration-min", mapOf("minutes" to rest.toString()))
        rest == 0L -> fmt("stats-duration-hours", mapOf("hours" to hours.toString()))
        else -> fmt("stats-duration-hours-min", mapOf("hours" to hours.toString(), "minutes" to rest.toString()))
    }
}

/** A day as "12 Mar 2026"; the text itself when it can't be read. */
internal fun Strings.date(text: String): String {
    val day = CivilDay.parse(text) ?: return text
    return fmt(
        "stats-date",
        mapOf("day" to day.day.toString(), "month" to t("stats-month-short-${day.month}"), "year" to day.year.toString()),
    )
}

/** A day as "12 Mar", without the year, for a range that already states it once. */
internal fun Strings.shortDate(text: String): String {
    val day = CivilDay.parse(text) ?: return text
    return fmt(
        "stats-date-short",
        mapOf("day" to day.day.toString(), "month" to t("stats-month-short-${day.month}")),
    )
}

/** The period's title: a week's days, a month, a year or the years of all time. */
internal fun Strings.periodTitle(overview: StatsOverview): String {
    val first = CivilDay.parse(overview.firstDay) ?: return overview.firstDay
    val last = CivilDay.parse(overview.lastDay) ?: return overview.lastDay
    return when (overview.span) {
        StatsSpan.Week -> fmt(
            "stats-period-week",
            mapOf(
                "d1" to first.day.toString(),
                "m1" to t("stats-month-short-${first.month}"),
                "d2" to last.day.toString(),
                "m2" to t("stats-month-short-${last.month}"),
                "year" to last.year.toString(),
            ),
        )
        StatsSpan.Month -> fmt(
            "stats-period-month",
            mapOf("month" to t("stats-month-long-${first.month}"), "year" to first.year.toString()),
        )
        StatsSpan.Year -> first.year.toString()
        StatsSpan.AllTime ->
            if (first.year == last.year) first.year.toString()
            else fmt("stats-period-range", mapOf("y1" to first.year.toString(), "y2" to last.year.toString()))
    }
}

/** The label under a chart bar: a weekday's letter, a week's dates, a month or a year. */
internal fun Strings.barLabel(span: StatsSpan, firstDay: String, lastDay: String): String {
    val first = CivilDay.parse(firstDay) ?: return ""
    val last = CivilDay.parse(lastDay) ?: return ""
    return when (span) {
        StatsSpan.Week -> t("stats-weekday-narrow-${first.weekday}")
        StatsSpan.Month -> fmt("stats-bar-range", mapOf("d1" to first.day.toString(), "d2" to last.day.toString()))
        StatsSpan.Year -> t("stats-month-short-${first.month}")
        StatsSpan.AllTime -> first.year.toString()
    }
}

/**
 * The line under the card's figure: the change against the previous period,
 * or the days read when there is nothing like for like to compare with.
 * A previous amount of zero never becomes a percentage, so nothing is
 * compared with nothing.
 */
internal fun Strings.comparison(overview: StatsOverview, metric: StatsMetric): String {
    val daysRead = count("stats-reading-days", overview.daysRead.toLong())
    if (overview.span == StatsSpan.AllTime || !overview.previousCovered) return daysRead
    val previous = when (metric) {
        StatsMetric.Sessions -> overview.previousSessions.toLong()
        else -> overview.previous.amount(metric)
    }
    if (previous <= 0) return daysRead
    val amount = overview.amount(metric)
    val percent = ((amount - previous) * 100.0 / previous).roundToInt()
    val running = overview.lastDay > overview.todayDay
    val period = t(comparePeriodId(overview.span, running))
    val id = when {
        percent > 0 -> "stats-compare-up"
        percent < 0 -> "stats-compare-down"
        else -> "stats-compare-same"
    }
    return fmt(id, mapOf("percent" to abs(percent).toString(), "period" to period))
}

/** "last week" for a finished period, "same point last week" while one is running. */
private fun comparePeriodId(span: StatsSpan, running: Boolean): String = when (span) {
    StatsSpan.Week -> if (running) "stats-compare-point-week" else "stats-compare-last-week"
    StatsSpan.Month -> if (running) "stats-compare-point-month" else "stats-compare-last-month"
    StatsSpan.Year -> if (running) "stats-compare-point-year" else "stats-compare-last-year"
    StatsSpan.AllTime -> "stats-compare-last-week"
}

/** What the calendar counts, as the prototype's Min/Pages chips. */
enum class StatsCalendarUnit(val labelId: String) {
    Time("stats-calendar-unit-min"),
    Pages("stats-goal-kind-pages"),
}

/** The calendar's Month/Year chip, as the overview's span chips say them. */
internal val StatsCalendarKind.labelId: String
    get() = when (this) {
        StatsCalendarKind.Month -> "stats-span-month"
        StatsCalendarKind.Year -> "stats-span-year"
    }

/** How the day sheet groups its rows. */
enum class StatsDayGroup { Sessions, Books }

/** A day's figure in the calendar's measure. */
internal fun StatsTotals.calendarAmount(unit: StatsCalendarUnit): Long =
    if (unit == StatsCalendarUnit.Time) minutes else pages

/** The calendar's title: a month and its year, or a whole year. */
internal fun Strings.calendarTitle(calendar: StatsCalendar): String {
    val first = CivilDay.parse(calendar.firstDay) ?: return calendar.firstDay
    return when (calendar.kind) {
        StatsCalendarKind.Month -> fmt(
            "stats-period-month",
            mapOf("month" to t("stats-month-long-${first.month}"), "year" to first.year.toString()),
        )
        StatsCalendarKind.Year -> first.year.toString()
    }
}

/**
 * The shown month or year: "3 h 20 min · 12 days", days counted as days read.
 * Time, as the prototype's line is, whatever measure the cells show.
 */
internal fun Strings.calendarTotal(days: List<StatsCalendarDay>): String {
    val minutes = days.sumOf { it.totals.minutes }
    val read = days.count { it.totals.secs > 0 }
    return fmt(
        "stats-calendar-total",
        mapOf("time" to duration(minutes), "days" to count("stats-days", read.toLong())),
    )
}

/** One calendar day for a screen reader: its date, its figure, and a met goal. */
internal fun Strings.calendarDayLabel(day: StatsCalendarDay, unit: StatsCalendarUnit): String {
    val amount = day.totals.calendarAmount(unit)
    val figure = if (unit == StatsCalendarUnit.Time) duration(amount) else count("stats-pages", amount)
    val goal = if (day.goalMet) ", ${t("stats-goal-met")}" else ""
    return "${date(day.day)} · $figure$goal"
}

/** A day sheet's totals: "45 min · 32 pages · 2 sessions". */
internal fun Strings.daySummary(day: StatsDay): String = fmt(
    "stats-day-summary",
    mapOf(
        "duration" to duration(day.totals.minutes),
        "pages" to count("stats-pages", day.totals.pages),
        "sessions" to count("stats-sessions", day.sessions.size.toLong()),
    ),
)

/** A session's clock range: "09:05 – 09:35". */
internal fun Strings.sessionTimes(start: String, end: String): String =
    fmt("stats-session-times", mapOf("start" to start, "end" to end))

/** The first day of this day's month. */
internal fun CivilDay.firstOfMonth(): CivilDay = CivilDay(year, month, 1)

/**
 * The first day of the month or year before the one holding this day. A step
 * across a year boundary lands on the previous December or January.
 */
internal fun CivilDay.previousPeriod(kind: StatsCalendarKind): CivilDay = when (kind) {
    StatsCalendarKind.Month -> firstOfMonth().plusDays(-1).firstOfMonth()
    StatsCalendarKind.Year -> CivilDay(year - 1, 1, 1)
}

/** The first day of the month or year after the one holding this day. */
internal fun CivilDay.nextPeriod(kind: StatsCalendarKind): CivilDay = when (kind) {
    StatsCalendarKind.Month -> if (month == 12) CivilDay(year + 1, 1, 1) else CivilDay(year, month + 1, 1)
    StatsCalendarKind.Year -> CivilDay(year + 1, 1, 1)
}
