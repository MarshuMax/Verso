//! Host tests for the stats object: the daily goal and an empty history. A
//! real reading session showing up in the summary is tested next to the
//! reader's own stats test (`reader/tests.rs`), which can drive its clock.

use std::time::{Duration, Instant};

use verso_core::stats::store::{Books, ReadingSession};

use super::*;
use crate::library::tests::{TestWaker, test_app};

pub(crate) fn wait_stats(stats: &Stats, mut found: impl FnMut(&StatsEvent) -> bool) -> Vec<StatsEvent> {
    let deadline = Instant::now() + Duration::from_secs(10);
    let mut all = Vec::new();
    loop {
        all.extend(stats.drain().expect("drain"));
        if all.iter().any(&mut found) {
            return all;
        }
        assert!(Instant::now() < deadline, "timed out waiting for a stats event; got {all:?}");
        std::thread::sleep(Duration::from_millis(5));
    }
}

#[test]
fn the_goal_is_saved_capped_and_keeps_the_other_kinds_value() {
    let (dir, app) = test_app(TestWaker::new());
    let stats = app.stats().unwrap();
    assert_eq!(stats.goal().unwrap(), StatsGoal::default());
    let saved = stats.set_goal(StatsGoal { kind: StatsGoalKind::Pages, minutes: 30, pages: 5000 }).unwrap();
    assert_eq!(saved, StatsGoal { kind: StatsGoalKind::Pages, minutes: 30, pages: MAX_GOAL_PAGES });
    // Phone settings saved from the Settings screen leave the goal alone.
    let settings = app.settings().unwrap();
    app.update_settings(settings).unwrap();
    assert_eq!(stats.goal().unwrap(), saved);
    let file = std::fs::read_to_string(dir.path().join("files/verso/settings.json")).unwrap();
    assert!(file.contains("\"daily_goal_kind\":\"pages\""), "{file}");
}

#[test]
fn an_empty_history_answers_with_zeros_and_no_older_period() {
    let (_dir, app) = test_app(TestWaker::new());
    let stats = app.stats().unwrap();
    let id = stats.overview(StatsSpan::Week, 3).unwrap();
    let events = wait_stats(&stats, |event| matches!(event, StatsEvent::Overview { .. }));
    let Some(StatsEvent::Overview { request_id, overview }) = events.into_iter().next() else { unreachable!() };
    assert_eq!(request_id, id);
    assert!(overview.empty && !overview.has_older);
    assert_eq!((overview.totals.secs, overview.days_read, overview.current_streak), (0, 0, 0));
    assert_eq!(overview.bars.len(), 7);

    let id = stats.home().unwrap();
    let events = wait_stats(&stats, |event| matches!(event, StatsEvent::Home { .. }));
    let Some(StatsEvent::Home { request_id, home }) = events.into_iter().next() else { unreachable!() };
    assert_eq!(request_id, id);
    assert_eq!(home.days.len(), 7);
    assert!(!home.has_reading);
    assert!(home.today_index < 7);
    assert_eq!((home.week.secs, home.today.secs, home.days_read), (0, 0, 0));
}

#[test]
fn the_home_week_runs_monday_to_sunday_and_keeps_its_goal() {
    fn session(date: &str, mins: u64) -> ReadingSession {
        ReadingSession { date: date.into(), secs: mins * 60, pages: mins, ..Default::default() }
    }
    let sessions = vec![session("2026-12-14", 20), session("2026-12-15", 15), session("2026-12-16", 30)];
    let goal = StatsGoal { kind: StatsGoalKind::Time, minutes: 30, pages: 0 };
    let wednesday = Day::parse("2026-12-16").unwrap();
    let history = History::new(sessions, Books::default(), Some(wednesday));
    let home = home_summary(&history, goal);
    assert_eq!(home.goal, goal);
    assert_eq!(home.today_index, 2);
    assert_eq!(home.today.minutes, 30);
    assert_eq!(home.week.minutes, 65);
    assert_eq!(home.days_read, 3);
    assert_eq!(home.days.iter().map(|day| day.minutes).collect::<Vec<_>>(), vec![20, 15, 30, 0, 0, 0, 0]);
    assert!(home.has_reading);

    let sunday = Day::parse("2026-12-20").unwrap();
    let sunday_history = History::new(history_sessions(), Books::default(), Some(sunday));
    let sunday_home = home_summary(&sunday_history, goal);
    assert_eq!(sunday_home.today_index, 6);
    assert_eq!(sunday_home.today.minutes, 0);
    assert_eq!(sunday_home.week.minutes, 65);

    let empty = home_summary(&History::new(vec![], Books::default(), Some(wednesday)), goal);
    assert!(!empty.has_reading && empty.week.minutes == 0 && empty.days_read == 0);
}

fn history_sessions() -> Vec<ReadingSession> {
    [("2026-12-14", 20), ("2026-12-15", 15), ("2026-12-16", 30)]
        .into_iter()
        .map(|(date, mins)| ReadingSession { date: date.into(), secs: mins * 60, pages: mins, ..Default::default() })
        .collect()
}

#[test]
fn a_dead_stats_thread_is_replaced_by_a_working_object() {
    let (_dir, app) = test_app(TestWaker::new());
    let first = app.stats().unwrap();
    first.kill_for_test();
    wait_stats(&first, |event| matches!(event, StatsEvent::WorkerGone));
    assert!(first.is_closed());
    assert!(matches!(first.overview(StatsSpan::Week, 0), Err(MobileError::Closed)));
    let fresh = app.stats().unwrap();
    assert!(!Arc::ptr_eq(&first, &fresh));
    fresh.overview(StatsSpan::Week, 0).unwrap();
    wait_stats(&fresh, |event| matches!(event, StatsEvent::Overview { .. }));
}
