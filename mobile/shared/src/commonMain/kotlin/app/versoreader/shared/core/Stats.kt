package app.versoreader.shared.core

/** How long an overview period runs. */
enum class StatsSpan { Week, Month, Year, AllTime }

/** What the daily goal counts. */
enum class StatsGoalKind { Time, Pages }

/** Which books the per-book list holds. */
enum class StatsBookFilter { All, Finished }

/** The longest daily goal, as the core caps it: 8 hours, or 1000 pages. */
const val MAX_GOAL_MINUTES = 8 * 60
const val MAX_GOAL_PAGES = 1000

/** The daily goal: both values are kept, [kind] says which counts, and a counting value of 0 means no goal. */
data class StatsGoal(val kind: StatsGoalKind, val minutes: Int, val pages: Int) {
    /** The value of the kind that counts. */
    val target: Int get() = if (kind == StatsGoalKind.Time) minutes else pages
}

/** What was read, summed. */
data class StatsTotals(
    val secs: Long,
    /** The minutes every view shows: [secs] rounded to the nearest minute. */
    val minutes: Long,
    val pages: Long,
    /** Words a minute; null until there is enough to tell. */
    val wordsPerMin: Int?,
)

/** One bar of the chart: a day, a calendar week, a month or a year. Days are `YYYY-MM-DD`. */
data class StatsBar(val firstDay: String, val lastDay: String, val totals: StatsTotals)

/** A period's summary, its chart, the streaks and today. Days are `YYYY-MM-DD` local days. */
data class StatsOverview(
    val span: StatsSpan,
    val firstDay: String,
    val lastDay: String,
    val hasOlder: Boolean,
    val hasNewer: Boolean,
    val totals: StatsTotals,
    val daysRead: Int,
    val booksFinished: Int,
    /** The average time on a day read, not on every day of the period. */
    val secsPerReadingDay: Long,
    val bars: List<StatsBar>,
    val currentStreak: Int,
    val longestStreak: Int,
    val today: StatsTotals,
    val goal: StatsGoal,
    val goalMetToday: Boolean,
    /** Nothing read and nothing finished yet. */
    val empty: Boolean,
)

/** Reading for Home's weekly card: the current Monday-first week and today. */
data class StatsHome(
    val goal: StatsGoal,
    /** 0 for Monday through 6 for Sunday. */
    val todayIndex: Int,
    val today: StatsTotals,
    /** The current Monday-to-Sunday week's totals. */
    val week: StatsTotals,
    val daysRead: Int,
    /** Monday through Sunday, one total for each day. */
    val days: List<StatsTotals>,
    /** Any reading session has been recorded. */
    val hasReading: Boolean,
)

/** One book's reading. */
data class StatsBook(
    val bookId: String,
    /** Empty when no record names the book. */
    val title: String,
    val authors: String,
    val totals: StatsTotals,
    val sessions: Int,
    val daysRead: Int,
    val firstReadDay: String?,
    val lastReadDay: String?,
    /** Oldest first; empty when it was finished on a day nobody knows. */
    val finishedDays: List<String>,
    val finished: Boolean,
)

/** Results of the stats requests, as drained. */
sealed interface StatsEvent {
    data class Overview(val requestId: Long, val overview: StatsOverview) : StatsEvent
    data class Books(val requestId: Long, val books: List<StatsBook>) : StatsEvent
    data class Home(val requestId: Long, val home: StatsHome) : StatsEvent

    /** The stats thread died; the core reopens the object on the next request. */
    data object WorkerGone : StatsEvent
}
