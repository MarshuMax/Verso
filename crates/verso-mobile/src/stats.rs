//! The phone stats object: reading summaries, per-book totals and the daily
//! goal over the core's statistics files.
//!
//! Reading itself is recorded by the reader session (`presented` feeds the
//! core's tracker, `verso-position` writes `stats/`); this object only reads
//! it back. Loading the yearly files is disk work, so each request goes to one
//! background thread and its result comes back through `drain`: a newer
//! overview, book list, book or Home request supersedes an older one of its kind.
//! Open sittings reach the files when the reader flushes (leaving the book,
//! backgrounding) or at a checkpoint, as on the Kindle.
//!
//! The goal is saved in the phone settings file under the Kindle's key names.
//! Children: `types` (flat records and enums).

#[cfg(test)]
pub(crate) mod tests;
mod types;

use std::path::PathBuf;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

use verso_core::stats::Day;
use verso_core::stats::aggregate::{Filter, Goal, History, Period, Span};

use crate::bridge::{self, Bridge, Lane, Waker};
use crate::error::MobileError;
use crate::jobs::JobWorker;
use crate::settings::{SavedSettings, settings_error};

pub use types::{
    StatsBar, StatsBook, StatsBookFilter, StatsEvent, StatsGoal, StatsGoalKind, StatsHome, StatsOverview, StatsSpan,
    StatsTotals,
};

/// The longest daily goal, in minutes (8 hours) and in pages, as on the Kindle.
pub(crate) const MAX_GOAL_MINS: u32 = 8 * 60;
pub(crate) const MAX_GOAL_PAGES: u32 = 1000;

enum Job {
    #[cfg(test)]
    Die,
    Overview {
        request_id: u64,
        generation: u64,
        span: StatsSpan,
        periods_back: u32,
    },
    Books {
        request_id: u64,
        generation: u64,
        filter: StatsBookFilter,
    },
    Book {
        request_id: u64,
        generation: u64,
        book_id: String,
    },
    Home {
        request_id: u64,
        generation: u64,
    },
}

/// The stats object for one [`App`](crate::App).
#[derive(uniffi::Object)]
pub struct Stats {
    bridge: Arc<Bridge<StatsEvent>>,
    jobs: JobWorker<Job>,
    settings: Arc<SavedSettings>,
    next_request: AtomicU64,
    closed: AtomicBool,
}

impl Stats {
    pub(crate) fn open(
        data: PathBuf,
        settings: Arc<SavedSettings>,
        waker: Arc<dyn Waker>,
    ) -> Result<Arc<Self>, MobileError> {
        let bridge = Arc::new(Bridge::new(waker));
        let jobs = {
            let (bridge, settings) = (bridge.clone(), settings.clone());
            JobWorker::spawn("verso-mobile-stats", bridge.clone(), StatsEvent::WorkerGone, move |job| {
                let history = History::load(&data, Day::today());
                match job {
                    #[cfg(test)]
                    Job::Die => panic!("stats thread killed by a test"),
                    Job::Overview { request_id, generation, span, periods_back } => {
                        let overview = overview(&history, span, periods_back, saved_goal(&settings));
                        bridge.post(Lane::Query, generation, StatsEvent::Overview { request_id, overview });
                    }
                    Job::Books { request_id, generation, filter } => {
                        let filter = match filter {
                            StatsBookFilter::All => Filter::All,
                            StatsBookFilter::Finished => Filter::Finished,
                        };
                        let books = history.books(filter).into_iter().map(Into::into).collect();
                        bridge.post(Lane::Snapshot, generation, StatsEvent::Books { request_id, books });
                    }
                    Job::Book { request_id, generation, book_id } => {
                        let book = history.book(&book_id).map(Into::into);
                        bridge.post(Lane::Details, generation, StatsEvent::Book { request_id, book });
                    }
                    Job::Home { request_id, generation } => {
                        let home = home_summary(&history, saved_goal(&settings));
                        bridge.post(Lane::Home, generation, StatsEvent::Home { request_id, home });
                    }
                }
            })
            .map_err(|e| MobileError::Io { message: format!("starting the stats thread: {e}") })?
        };
        Ok(Arc::new(Self { bridge, jobs, settings, next_request: AtomicU64::new(0), closed: AtomicBool::new(false) }))
    }

    #[cfg(test)]
    fn kill_for_test(&self) {
        self.jobs.send(Job::Die).unwrap();
    }

    pub(crate) fn is_closed(&self) -> bool {
        self.closed.load(Ordering::SeqCst)
    }

    fn guarded<T>(&self, what: &str, f: impl FnOnce() -> Result<T, MobileError>) -> Result<T, MobileError> {
        if self.closed.load(Ordering::SeqCst) {
            return Err(MobileError::Closed);
        }
        let result = bridge::call(what, f);
        // A dead job thread never recovers, so the app opens a fresh object.
        if matches!(result, Err(MobileError::Panicked { .. } | MobileError::WorkerGone)) {
            self.closed.store(true, Ordering::SeqCst);
        }
        result
    }

    fn request_id(&self) -> u64 {
        self.next_request.fetch_add(1, Ordering::SeqCst) + 1
    }
}

#[uniffi::export]
impl Stats {
    /// Starts loading the overview of the period `periods_back` before the
    /// current one of `span` (0 is the current one; going back stops at the
    /// earliest period with reading). The result arrives in `drain` with the
    /// returned id; a newer overview request replaces it.
    pub fn overview(&self, span: StatsSpan, periods_back: u32) -> Result<u64, MobileError> {
        self.guarded("Stats::overview", || {
            let request_id = self.request_id();
            let generation = self.bridge.issue(Lane::Query);
            self.jobs.send(Job::Overview { request_id, generation, span, periods_back })?;
            Ok(request_id)
        })
    }

    /// Starts loading Home's weekly card from the current local week.
    pub fn home(&self) -> Result<u64, MobileError> {
        self.guarded("Stats::home", || {
            let request_id = self.request_id();
            let generation = self.bridge.issue(Lane::Home);
            self.jobs.send(Job::Home { request_id, generation })?;
            Ok(request_id)
        })
    }

    /// Starts loading the books with reading or a finish on record.
    pub fn books(&self, filter: StatsBookFilter) -> Result<u64, MobileError> {
        self.guarded("Stats::books", || {
            let request_id = self.request_id();
            let generation = self.bridge.issue(Lane::Snapshot);
            self.jobs.send(Job::Books { request_id, generation, filter })?;
            Ok(request_id)
        })
    }

    /// Starts loading one book's reading.
    pub fn book(&self, book_id: String) -> Result<u64, MobileError> {
        self.guarded("Stats::book", || {
            let request_id = self.request_id();
            let generation = self.bridge.issue(Lane::Details);
            self.jobs.send(Job::Book { request_id, generation, book_id })?;
            Ok(request_id)
        })
    }

    /// Takes the ready results.
    pub fn drain(&self) -> Result<Vec<StatsEvent>, MobileError> {
        self.guarded("Stats::drain", || {
            let events = self.bridge.drain();
            if events.contains(&StatsEvent::WorkerGone) {
                self.closed.store(true, Ordering::SeqCst);
            }
            Ok(events)
        })
    }

    /// The saved daily goal.
    pub fn goal(&self) -> Result<StatsGoal, MobileError> {
        self.guarded("Stats::goal", || Ok(saved_goal(&self.settings)))
    }

    /// Saves the daily goal, capped at 8 hours or 1000 pages, and returns it
    /// as saved.
    pub fn set_goal(&self, goal: StatsGoal) -> Result<StatsGoal, MobileError> {
        self.guarded("Stats::set_goal", || {
            self.settings
                .update(|file| {
                    file.daily_goal_kind = goal.kind.into();
                    file.daily_reading_goal_mins = goal.minutes;
                    file.daily_reading_goal_pages = goal.pages;
                })
                .map_err(settings_error)?;
            Ok(saved_goal(&self.settings))
        })
    }
}

fn saved_goal(settings: &SavedSettings) -> StatsGoal {
    let file = settings.get();
    StatsGoal {
        kind: file.daily_goal_kind.into(),
        minutes: file.daily_reading_goal_mins,
        pages: file.daily_reading_goal_pages,
    }
}

fn core_goal(goal: StatsGoal) -> Goal {
    Goal::chosen(goal.kind.into(), goal.minutes, goal.pages)
}

fn home_summary(history: &History, goal: StatsGoal) -> StatsHome {
    let period = history.period(Span::Week);
    let summary = history.summary(period);
    let days = history.bars(period).iter().map(|bar| bar.totals.into()).collect();
    StatsHome {
        goal,
        today_index: (history.today().0 - period.first.0).clamp(0, 6) as u32,
        today: history.totals_on(history.today()).into(),
        week: summary.totals.into(),
        days_read: summary.days_read,
        days,
        has_reading: history.has_reading(),
    }
}

fn overview(history: &History, span: StatsSpan, periods_back: u32, goal: StatsGoal) -> StatsOverview {
    let mut period: Period = history.period(span.into());
    for _ in 0..periods_back {
        match history.step(period, false) {
            Some(older) => period = older,
            None => break,
        }
    }
    let summary = history.summary(period);
    let streaks = history.streaks(core_goal(goal));
    let today = history.totals_on(history.today());
    StatsOverview {
        span,
        first_day: period.first.to_string(),
        last_day: period.last.to_string(),
        has_older: history.step(period, false).is_some(),
        has_newer: history.step(period, true).is_some(),
        totals: summary.totals.into(),
        days_read: summary.days_read,
        books_finished: summary.books_finished,
        secs_per_reading_day: summary.secs_per_reading_day(),
        bars: history.bars(period).iter().map(Into::into).collect(),
        current_streak: streaks.current,
        longest_streak: streaks.longest,
        today: today.into(),
        goal,
        goal_met_today: core_goal(goal).met(&today),
        empty: history.is_empty(),
    }
}
