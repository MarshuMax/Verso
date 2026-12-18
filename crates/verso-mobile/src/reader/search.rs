//! Book search on the phone: the core `Search` state machine, batch
//! snapshots on `drain`, cancellation and stale-reply drops, and opening a
//! hit at its text position.
//!
//! A search asked for while a layout is under way waits for that layout's
//! first page, so the book thread receives `Layout` before `Search`. A
//! relayout or close resets the search and advances its id, so replies from
//! the old search or layout never reach Kotlin.

use verso_core::document::thread::SearchRequest;
use verso_core::document::{SearchBatch, SearchStatus};
use verso_core::reader::chapter_title;
use verso_core::reader::search::Search;

use super::types::{ReaderEvent, SearchMatch, SearchSnapshot};
use super::{Phase, Session};

#[derive(Default)]
pub(super) struct SearchState {
    core: Search,
    next_id: u64,
    /// The id of the current search (also one past the last after a clear).
    id: u64,
    /// A query waiting for a layout's first page.
    pending: Option<String>,
}

impl SearchState {
    fn active(&self) -> bool {
        self.pending.is_some() || !self.core.query.is_empty() || self.core.status.is_some()
    }

    fn query(&self) -> String {
        self.pending.clone().unwrap_or_else(|| self.core.query.clone())
    }
}

impl Session {
    /// Starts a new search, replacing any running one; false when closed or
    /// the query is blank (which clears the search).
    pub(super) fn search(&mut self, query: String) -> bool {
        if self.phase != Phase::Open {
            return false;
        }
        let query = query.split_whitespace().collect::<Vec<_>>().join(" ");
        if query.is_empty() {
            self.clear_search_state(true);
            return false;
        }
        self.search.next_id += 1;
        self.search.id = self.search.next_id;
        if !self.laid_out() {
            // The thread must see Layout before Search; start once that page arrives.
            self.cancel_core_search();
            self.search.core.clear();
            self.search.pending = Some(query);
        } else {
            self.search.pending = None;
            self.start_core_search(&query);
        }
        let snapshot = self.search_snapshot();
        self.push_search_event(snapshot);
        true
    }

    /// Stops any running search and clears its results; true when there was
    /// a search to clear. Emits a cleared snapshot with a fresh id.
    pub(super) fn clear_search(&mut self) -> bool {
        self.clear_search_state(true)
    }

    /// Clears the search on a relayout, telling Kotlin when there was one.
    pub(super) fn reset_search_for_layout(&mut self) {
        self.clear_search_state(true);
    }

    /// Clears the search on close without adding an event.
    pub(super) fn reset_search_for_close(&mut self) {
        self.clear_search_state(false);
    }

    fn clear_search_state(&mut self, emit: bool) -> bool {
        let active = self.search.active();
        self.cancel_core_search();
        self.search.core.clear();
        self.search.pending = None;
        if active {
            self.search.next_id += 1;
            self.search.id = self.search.next_id;
            if emit && self.phase == Phase::Open {
                let snapshot = self.cleared_snapshot();
                self.push_search_event(snapshot);
            }
        }
        active
    }

    fn cancel_core_search(&mut self) {
        if !self.search.core.running() {
            return;
        }
        let Session { thread, search, .. } = self;
        thread.with_worker(|worker| search.core.cancel(worker));
    }

    fn start_core_search(&mut self, query: &str) {
        let generation = self.cache.generation;
        let Session { thread, search, .. } = self;
        thread.with_worker(|worker| search.core.start(query, generation, worker));
    }

    /// A query asked during a layout starts once its first page is drawn.
    pub(super) fn start_pending_search(&mut self) {
        if self.phase != Phase::Open || self.laying_out {
            return;
        }
        let Some(query) = self.search.pending.take() else { return };
        self.start_core_search(&query);
    }

    /// A search batch arrived from the book thread. Only the current search's
    /// reply is accepted; the rest are dropped.
    pub(super) fn receive_search(&mut self, request: SearchRequest, result: Result<SearchBatch, String>) {
        if self.phase != Phase::Open || !self.search.core.receive(request, result) {
            return;
        }
        let snapshot = self.search_snapshot();
        self.push_search_event(snapshot);
    }

    /// Replaces any queued snapshot for the same search `id`, so multiple
    /// batches arriving before `drain()` don't queue duplicate cumulative lists.
    fn push_search_event(&mut self, snapshot: SearchSnapshot) {
        if let Some(ReaderEvent::Search { search }) = self
            .events
            .iter_mut()
            .rev()
            .find(|event| matches!(event, ReaderEvent::Search { search } if search.id == snapshot.id))
        {
            *search = snapshot;
        } else {
            self.events.push(ReaderEvent::Search { search: snapshot });
        }
    }

    /// Jumps to match `index` of search `search_id`, with the way back.
    pub(super) fn go_to_search_hit(&mut self, search_id: u64, index: u32) -> bool {
        if self.phase != Phase::Open || !self.laid_out() || self.search.id != search_id {
            return false;
        }
        if self.search.core.stale(self.cache.generation) {
            return false;
        }
        let Some(hit) = self.search.core.hits.get(index as usize).cloned() else {
            return false;
        };
        self.jump_away(hit.range.start);
        true
    }

    fn search_snapshot(&self) -> SearchSnapshot {
        let core = &self.search.core;
        let pending = self.search.pending.is_some();
        let ending =
            matches!(core.status, Some(SearchStatus::Finished | SearchStatus::Limited)) || core.error.is_some();
        SearchSnapshot {
            id: self.search.id,
            generation: self.cache.generation,
            query: self.search.query(),
            matches: core
                .hits
                .iter()
                .map(|hit| SearchMatch {
                    page: hit.page as u32,
                    chapter: chapter_title(&self.toc, hit.page).map(|name| name.into_owned()).unwrap_or_default(),
                    before: hit.before.clone(),
                    matched: hit.matched.clone(),
                    after: hit.after.clone(),
                    start_position: hit.range.start.0.clone(),
                    end_position: hit.range.end.0.clone(),
                })
                .collect(),
            searching: pending || core.running(),
            done: !pending && (ending || core.status.is_none()),
            limited: core.status == Some(SearchStatus::Limited),
            searched_pages: core.searched_pages as u32,
            pages: core.pages as u32,
            error: core.error.clone(),
        }
    }

    fn cleared_snapshot(&self) -> SearchSnapshot {
        SearchSnapshot {
            id: self.search.id,
            generation: self.cache.generation,
            query: String::new(),
            matches: Vec::new(),
            searching: false,
            done: true,
            limited: false,
            searched_pages: 0,
            pages: 0,
            error: None,
        }
    }
}
