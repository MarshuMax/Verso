//! Flat records and enums for the stats object. Days cross the bridge as
//! `YYYY-MM-DD` local days; Kotlin words and formats them.

use verso_core::stats::Totals;
use verso_core::stats::aggregate::{self, Bar, BookLine, Span};
use verso_core::stats::goal::GoalKind;

/// How long an overview period runs.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum StatsSpan {
    Week,
    Month,
    Year,
    AllTime,
}

impl From<StatsSpan> for Span {
    fn from(span: StatsSpan) -> Self {
        match span {
            StatsSpan::Week => Span::Week,
            StatsSpan::Month => Span::Month,
            StatsSpan::Year => Span::Year,
            StatsSpan::AllTime => Span::AllTime,
        }
    }
}

/// What the daily goal counts.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, uniffi::Enum)]
pub enum StatsGoalKind {
    #[default]
    Time,
    Pages,
}

impl From<StatsGoalKind> for GoalKind {
    fn from(kind: StatsGoalKind) -> Self {
        match kind {
            StatsGoalKind::Time => GoalKind::Time,
            StatsGoalKind::Pages => GoalKind::Pages,
        }
    }
}

impl From<GoalKind> for StatsGoalKind {
    fn from(kind: GoalKind) -> Self {
        match kind {
            GoalKind::Time => StatsGoalKind::Time,
            GoalKind::Pages => StatsGoalKind::Pages,
        }
    }
}

/// The daily reading goal as saved: both values are kept, `kind` says which
/// one counts, and a counting value of 0 means no goal.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, uniffi::Record)]
pub struct StatsGoal {
    pub kind: StatsGoalKind,
    pub minutes: u32,
    pub pages: u32,
}

/// What was read, summed.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, uniffi::Record)]
pub struct StatsTotals {
    pub secs: u64,
    /// The minutes every view shows: `secs` rounded to the nearest minute.
    pub minutes: u64,
    pub pages: u64,
    /// Words a minute from timed forward turns; none until there is enough.
    pub words_per_min: Option<u32>,
}

impl From<Totals> for StatsTotals {
    fn from(totals: Totals) -> Self {
        Self {
            secs: totals.secs,
            minutes: aggregate::mins(totals.secs),
            pages: totals.pages,
            words_per_min: totals.words_per_min(),
        }
    }
}

/// One bar of the period's chart: a day, a calendar week, a month or a year.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct StatsBar {
    pub first_day: String,
    pub last_day: String,
    pub totals: StatsTotals,
}

impl From<&Bar> for StatsBar {
    fn from(bar: &Bar) -> Self {
        Self { first_day: bar.first.to_string(), last_day: bar.last.to_string(), totals: bar.totals.into() }
    }
}

/// A period's summary, its chart, the streaks and today.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct StatsOverview {
    pub span: StatsSpan,
    pub first_day: String,
    pub last_day: String,
    /// An earlier period holds reading (or a finish).
    pub has_older: bool,
    /// A later period exists, up to the current one.
    pub has_newer: bool,
    pub totals: StatsTotals,
    pub days_read: u32,
    pub books_finished: u32,
    /// The average time on a day read, not on every day of the period.
    pub secs_per_reading_day: u64,
    pub bars: Vec<StatsBar>,
    pub current_streak: u32,
    pub longest_streak: u32,
    pub today: StatsTotals,
    pub goal: StatsGoal,
    /// Today reached the goal in its measure; false with no goal.
    pub goal_met_today: bool,
    /// Nothing read and nothing finished yet.
    pub empty: bool,
}

/// Reading for Home's weekly card: the current Monday-first week and today.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct StatsHome {
    pub goal: StatsGoal,
    /// 0 for Monday through 6 for Sunday.
    pub today_index: u32,
    pub today: StatsTotals,
    /// The current Monday-to-Sunday week's totals.
    pub week: StatsTotals,
    pub days_read: u32,
    /// Monday through Sunday, one total for each day.
    pub days: Vec<StatsTotals>,
    /// Any reading session has been recorded.
    pub has_reading: bool,
}

/// One book's reading, from the sessions on disk.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct StatsBook {
    pub book_id: String,
    /// Empty when no record names the book.
    pub title: String,
    pub authors: String,
    pub totals: StatsTotals,
    pub sessions: u32,
    pub days_read: u32,
    pub first_read_day: Option<String>,
    pub last_read_day: Option<String>,
    /// Oldest first; empty when it was finished on a day nobody knows.
    pub finished_days: Vec<String>,
    pub finished: bool,
}

impl From<&BookLine> for StatsBook {
    fn from(line: &BookLine) -> Self {
        Self {
            book_id: line.id.clone(),
            title: line.title.clone(),
            authors: line.authors.clone(),
            totals: line.totals.into(),
            sessions: line.sessions,
            days_read: line.days_read,
            first_read_day: line.first_read.map(|day| day.to_string()),
            last_read_day: line.last_read.map(|day| day.to_string()),
            finished_days: line.finished_dates.iter().map(ToString::to_string).collect(),
            finished: line.finished,
        }
    }
}

/// Which books the per-book list holds.
#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum StatsBookFilter {
    /// Books read or finished, most time first.
    All,
    /// Books finished, latest finish first.
    Finished,
}

/// What `Stats::drain` returns.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum StatsEvent {
    Overview {
        request_id: u64,
        overview: StatsOverview,
    },
    Books {
        request_id: u64,
        books: Vec<StatsBook>,
    },
    /// `None`: the book has no reading and no finish on record.
    Book {
        request_id: u64,
        book: Option<StatsBook>,
    },
    /// Home's weekly card.
    Home {
        request_id: u64,
        home: StatsHome,
    },
    /// The stats thread died; ask again after `App::stats()` reopens it.
    WorkerGone,
}
