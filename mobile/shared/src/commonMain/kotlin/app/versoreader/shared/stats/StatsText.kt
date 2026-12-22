package app.versoreader.shared.stats

import app.versoreader.shared.core.StatsOverview
import app.versoreader.shared.core.StatsSpan
import app.versoreader.shared.core.Strings

/** A local day, parsed from the `YYYY-MM-DD` text that crosses the bridge. */
internal data class CivilDay(val year: Int, val month: Int, val day: Int) {
    /** 1 for Monday to 7 for Sunday. */
    val weekday: Int
        get() {
            val y = if (month <= 2) year - 1 else year
            val era = y.floorDiv(400)
            val yoe = y - era * 400
            val mp = (month + 9) % 12
            val doy = (153 * mp + 2) / 5 + day - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            val days = era * 146097 + doe - 719468
            // 1970-01-01 was a Thursday.
            return (days + 3).mod(7) + 1
        }

    companion object {
        fun parse(text: String): CivilDay? {
            val parts = text.split('-')
            if (parts.size != 3) return null
            val year = parts[0].toIntOrNull() ?: return null
            val month = parts[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
            val day = parts[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
            return CivilDay(year, month, day)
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

/** The label under a chart bar: a weekday, a week's first day, a month or a year. */
internal fun Strings.barLabel(span: StatsSpan, firstDay: String): String {
    val day = CivilDay.parse(firstDay) ?: return ""
    return when (span) {
        StatsSpan.Week -> t("stats-weekday-short-${day.weekday}")
        StatsSpan.Month -> day.day.toString()
        StatsSpan.Year -> t("stats-month-short-${day.month}")
        StatsSpan.AllTime -> day.year.toString()
    }
}
