//! Selection with handles for the phone reader: the core
//! `Selecting` state machine driven by Kotlin's long press and handle drags,
//! snapshots as flat records, clearing with the page and layout, and the
//! highlight/hit-test helpers around the annotations state.
//!
//! `Selecting::fit` leaves "not while a touch holds the selection" to the app:
//! `SelectionState::touch_holds` records that for it.

use verso_core::document::thread::SelectionRequest;
use verso_core::document::{Selection, TextRange};
use verso_core::geom::{Point, Rect};
use verso_core::reader::selection::{Received, Selecting};

use super::types::{
    HighlightColor, HighlightStyle, ReaderEvent, ReaderSelection, SelectionHandle, SelectionHandleGeometry,
    SelectionRect,
};
use super::{Phase, Session};

#[derive(Default)]
pub(super) struct SelectionState {
    selecting: Selecting,
    /// The layout generation and page whose coordinates the selected rects use.
    generation: Option<u64>,
    page: Option<usize>,
    /// A handle drag began with this handle and hasn't ended.
    held: Option<SelectionHandle>,
    /// Selection forced a fallback from two facing pages to one.
    fallback: bool,
    /// The finger lifted while a two-page selection request was still in flight.
    fallback_on_reply: bool,
    /// Range to select again once the single-page fallback layout arrives.
    pending_restore: Option<TextRange>,
}

impl SelectionState {
    fn selected(&self) -> Option<&Selection> {
        self.selecting.selected.as_ref()
    }

    pub(super) fn busy(&self) -> bool {
        self.selecting.busy()
    }

    pub(super) fn active(&self) -> bool {
        self.selecting.active() || self.pending_restore.is_some()
    }

    pub(super) fn suppressed(&self) -> bool {
        self.fallback || self.pending_restore.is_some()
    }

    pub(super) fn has_pending_restore(&self) -> bool {
        self.pending_restore.is_some()
    }

    /// A touch holds the selection: a handle drag, or a drag extending the
    /// word. `Selecting::fit` leaves this check to the app.
    fn touch_holds(&self) -> bool {
        self.held.is_some() || self.selecting.dragging()
    }

    fn clear(&mut self) {
        self.selecting.clear();
        self.generation = None;
        self.page = None;
        self.held = None;
        self.fallback = false;
        self.fallback_on_reply = false;
        self.pending_restore = None;
    }
}

fn handle_geometry(selection: &Selection, handle: SelectionHandle) -> SelectionHandleGeometry {
    let start = handle == SelectionHandle::Start;
    let rtl = if start { selection.start_rtl } else { selection.end_rtl };
    let visible = if start { selection.start_visible } else { selection.end_visible };
    let rect = if start { selection.rects.first() } else { selection.rects.last() };
    let Some(rect) = rect else {
        return SelectionHandleGeometry {
            anchor_x: 0,
            anchor_y: 0,
            edge_x: 0,
            edge_y: 0,
            above: start,
            visible: false,
            rtl,
        };
    };
    let (edge_x, anchor_x) = match (start, rtl) {
        (true, true) => (rect.right(), rect.right() - 1),
        (true, false) => (rect.x, rect.x + 1),
        (false, true) => (rect.x, rect.x + 1),
        (false, false) => (rect.right(), rect.right() - 1),
    };
    let (edge_y, anchor_y) = if start { (rect.y, rect.center().y) } else { (rect.bottom(), rect.center().y) };
    SelectionHandleGeometry {
        anchor_x,
        anchor_y,
        edge_x,
        edge_y,
        above: start,
        visible: visible && !rect.is_empty(),
        rtl,
    }
}

impl Session {
    /// Takes the released passage once the phone's touch handling consumed
    /// it, for the session tests.
    #[cfg(test)]
    pub(super) fn take_released_for_test(&mut self) -> Option<String> {
        self.selection.selecting.take_released()
    }

    /// The page the selection may run on: the displayed current-generation
    /// page of a reflowable book, and not while a layout is under way.
    pub(super) fn selection_context(&self) -> Option<SelectionRequest> {
        if self.phase != Phase::Open || self.laying_out || self.fixed || self.pdf.is_some() {
            return None;
        }
        self.shown.as_ref().filter(|page| page.generation == self.cache.generation).map(|page| SelectionRequest {
            generation: page.generation,
            page: page.number,
            id: 0,
        })
    }

    /// The selection as Kotlin sees it, without waiting for the engine.
    pub(super) fn selection_snapshot(&self) -> Option<ReaderSelection> {
        let selection = self.selection.selected()?;
        let page = self.selection.page.unwrap_or(selection.start_page) as u32;
        let generation = self.selection.generation.unwrap_or(self.cache.generation);
        let rects = selection.rects.iter().map(|r| SelectionRect { x: r.x, y: r.y, width: r.w, height: r.h }).collect();
        let can_save = self.phase == Phase::Open
            && self.annotations.can_save()
            && !self.selection.busy()
            && !self.selection.touch_holds()
            && !selection.text.is_empty()
            && !selection.range.start.0.is_empty()
            && !selection.range.end.0.is_empty();
        Some(ReaderSelection {
            generation,
            page,
            text: selection.text.clone(),
            rects,
            start_visible: selection.start_visible,
            end_visible: selection.end_visible,
            start_rtl: selection.start_rtl,
            end_rtl: selection.end_rtl,
            start_position: selection.range.start.0.clone(),
            end_position: selection.range.end.0.clone(),
            start_page: selection.start_page as u32,
            start_handle: handle_geometry(selection, SelectionHandle::Start),
            end_handle: handle_geometry(selection, SelectionHandle::End),
            can_save,
        })
    }

    pub(super) fn emit_selection(&mut self) {
        let selection = self.selection_snapshot();
        self.events.push(ReaderEvent::Selection { selection });
    }

    /// Clears the active selection (the public `clear_selection`), restoring
    /// facing pages when selection had forced a single-page layout.
    pub(super) fn clear_selection(&mut self) -> bool {
        let cleared = self.clear_selection_state();
        if self.phase == Phase::Open && self.two_pages() != self.layout_two_pages {
            self.relayout();
        }
        cleared
    }

    /// Drops the selection (and any request in flight) and tells Kotlin when
    /// there was one. True when one was active.
    pub(super) fn clear_selection_state(&mut self) -> bool {
        let active = self.selection.active();
        self.selection.clear();
        if active {
            self.events.push(ReaderEvent::Selection { selection: None });
        }
        active
    }

    /// Long-press word select at `(x, y)` on the displayed page. The touch
    /// holds the selection until `end_handle_drag`, so a drag can extend it
    /// and nothing saves it under the finger.
    pub(super) fn start_selection(&mut self, x: i32, y: i32) -> bool {
        let Some(context) = self.selection_context() else {
            self.clear_selection_state();
            return false;
        };
        let before = self.selection_snapshot();
        let selecting = &mut self.selection.selecting;
        let thread = &self.thread;
        thread.with_worker(|worker| selecting.word(Point::new(x, y), context, worker));
        self.selection.generation = None;
        self.selection.page = None;
        self.selection.held = None;
        if self.selection_snapshot() != before {
            self.emit_selection();
        }
        true
    }

    /// Starts dragging `handle` of the active selection.
    pub(super) fn begin_handle_drag(&mut self, handle: SelectionHandle) -> bool {
        if self.selection_context().is_none() {
            self.clear_selection_state();
            return false;
        }
        let Some((visible, has_rects)) = self.selection.selected().map(|selected| {
            let visible = if handle == SelectionHandle::Start { selected.start_visible } else { selected.end_visible };
            (visible, !selected.rects.is_empty())
        }) else {
            return false;
        };
        if !visible || !has_rects {
            return false;
        }
        let before = self.selection_snapshot();
        let index = if handle == SelectionHandle::Start { 0 } else { 1 };
        self.selection.selecting.grab(index);
        self.selection.held = Some(handle);
        if self.selection_snapshot() != before {
            self.emit_selection();
        }
        true
    }

    /// Moves the dragged end to `(x, y)`. `Selecting::focus` keeps at most one
    /// focus point queued while a request is in flight, coalescing touch moves.
    pub(super) fn drag_selection(&mut self, x: i32, y: i32) -> bool {
        let Some(context) = self.selection_context() else {
            self.clear_selection_state();
            return false;
        };
        if !self.selection.active() {
            return false;
        }
        let p = Point::new(x, y);
        let held = self.selection.held;
        let selecting = &mut self.selection.selecting;
        let thread = &self.thread;
        if held.is_some() || selecting.dragging() {
            thread.with_worker(|worker| selecting.focus(p, context, worker));
        } else {
            // A drag on the selection without a grabbed handle extends from
            // the word the selection started on, as the Kindle's drag_from.
            thread.with_worker(|worker| selecting.drag_from(p, context, worker));
        }
        true
    }

    /// Ends the touch holding the selection (a handle drag or the long-press
    /// extension): `Selecting::release` asks for the final quotation once its
    /// last reply arrives. The release is consumed once here when no reply is
    /// pending, otherwise when the final reply is received.
    pub(super) fn end_handle_drag(&mut self) -> bool {
        if self.selection.held.is_none() && !self.selection.selecting.dragging() {
            return false;
        }
        let Some(context) = self.selection_context() else {
            self.clear_selection_state();
            return false;
        };
        let before = self.selection_snapshot();
        let selecting = &mut self.selection.selecting;
        let thread = &self.thread;
        thread.with_worker(|worker| selecting.release(None, context, worker));
        let _ = selecting.take_released();
        self.selection.held = None;
        if self.layout_two_pages {
            if !self.selection.busy() {
                if let Some(range) = self.selection.selected().map(|s| s.range.clone()) {
                    self.enter_selection_fallback(range);
                    return true;
                }
            } else {
                self.selection.fallback_on_reply = true;
            }
        }
        if self.selection_snapshot() != before {
            self.emit_selection();
        }
        true
    }

    /// Drops facing pages to a single page anchored on the selected passage,
    /// and re-selects `range` once that layout arrives.
    fn enter_selection_fallback(&mut self, range: TextRange) {
        self.selection.selecting.clear();
        self.selection.generation = None;
        self.selection.page = None;
        self.selection.held = None;
        self.selection.fallback = true;
        self.selection.fallback_on_reply = false;
        self.selection.pending_restore = Some(range.clone());
        self.anchor = range.start;
        self.anchor_held = None;
        self.relayout_with(false, true);
    }

    /// Re-selects a passage carried across a two-to-one selection fallback.
    pub(super) fn restore_pending_selection(&mut self) {
        if self.phase != Phase::Open || self.laying_out {
            return;
        }
        let Some(range) = self.selection.pending_restore.take() else { return };
        let Some(context) = self.selection_context() else { return };
        let selecting = &mut self.selection.selecting;
        let thread = &self.thread;
        thread.with_worker(|worker| selecting.select_range(range, context, worker));
    }

    /// Handles the book thread's answer to a selection request. Replies for
    /// an old request, layout or page are dropped by `Selecting::receive`.
    pub(super) fn receive_selection(&mut self, request: SelectionRequest, result: Result<Option<Selection>, String>) {
        let context = self.selection_context();
        let before = self.selection_snapshot();
        let selecting = &mut self.selection.selecting;
        let thread = &self.thread;
        let received = thread.with_worker(|worker| selecting.receive(request, result, context, worker));
        let _ = selecting.take_released();
        match received {
            Received::Stale => return,
            Received::Selected => {
                self.selection.generation = Some(request.generation);
                self.selection.page = Some(request.page);
            }
            Received::Blank | Received::Failed(_) => {}
        }
        if self.selection.selected().is_none() {
            self.selection.generation = None;
            self.selection.page = None;
        }
        if self.selection.fallback_on_reply && !self.selection.busy() {
            self.selection.fallback_on_reply = false;
            if self.layout_two_pages
                && let Some(range) = self.selection.selected().map(|s| s.range.clone())
            {
                self.enter_selection_fallback(range);
                return;
            }
        }
        let after = self.selection_snapshot();
        if after != before {
            self.events.push(ReaderEvent::Selection { selection: after });
        }
        if self.selection.selected().is_none() && !self.selection.busy() && self.selection.fallback {
            self.selection.fallback = false;
            if self.phase == Phase::Open && self.two_pages() != self.layout_two_pages {
                self.relayout();
            }
        }
    }

    /// Saves the active selection as a highlight and clears it on success.
    pub(super) fn highlight_selection(
        &mut self,
        style: HighlightStyle,
        color: HighlightColor,
        note: Option<String>,
    ) -> Option<String> {
        if self.phase != Phase::Open || self.selection.busy() || self.selection.touch_holds() {
            return None;
        }
        let selection = self.selection.selected()?.clone();
        if selection.text.is_empty() || selection.range.start.0.is_empty() || selection.range.end.0.is_empty() {
            return None;
        }
        let id = self.create_highlight_from_selection(&selection, style, color, note)?;
        self.clear_selection_state();
        if self.phase == Phase::Open && self.two_pages() != self.layout_two_pages {
            self.relayout();
        }
        Some(id)
    }

    /// The id of the painted highlight under `(x, y)` on the displayed page.
    pub(super) fn annotation_at(&self, x: i32, y: i32) -> Option<String> {
        if self.phase != Phase::Open {
            return None;
        }
        let p = Point::new(x, y);
        let page = self.shown.as_ref().filter(|page| page.generation == self.cache.generation)?;
        if !self.annotations.paints_current(page.annotation_revision) {
            return None;
        }
        for (number, rects) in &page.annotations {
            if rects.iter().any(|rect: &Rect| rect.contains(p))
                && let Some(id) = self
                    .annotations
                    .highlight(*number)
                    .and_then(|index| self.annotations.collection.records.get(index))
                    .map(|record| record.id.clone())
            {
                return Some(id);
            }
        }
        None
    }
}
