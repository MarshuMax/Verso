//! Fixed-page zoom, pan, overlapping-region stepping and Continuous scrolling
//! (PDFs and comics).
//!
//! Pan coordinates are stored as fractions of available travel (`0..=1`) so
//! rotating the screen keeps the same edge in view. In Continuous mode, `pan.1`
//! is the fractional vertical offset within the leading page's slot (`tall + gap`)
//! and only a bounded window `[lo..=hi]` around the leading page is kept or
//! rendered. Every stop grid spaces stops evenly edge to edge with at least 15%
//! overlap (`pdf::fixed_stops`). No panel detection is run on mobile.

use std::sync::Arc;

use verso_core::document::pdf::{self, ContinuousFrame, FixedFrame, FixedPageMetrics, PdfView, View};
use verso_core::document::thread::{Command, Page, PixelBuf};
use verso_core::gfx::ColorMode;
use verso_core::stats::tracker::Moment;
use verso_core::store::FixedOffset;
use verso_core::store::position::Status;

use super::types::{FixedViewport, ReaderEvent};
use super::{Phase, Session};
use crate::settings::{FixedFit, FixedLayout};

/// Forward pull past the end of the last page (in dp) required after settling
/// at the end to open Finish in Continuous mode.
const END_PULL_DP: f32 = 80.0;

/// How the reader last moved forward in a fixed-page book.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(super) enum Advance {
    /// By a turn, a step at a time.
    Step,
    /// By scrolling, which ends at the page's bottom whatever its width.
    Scroll,
}

/// Ephemeral zoom/pan/region/continuous state for the open fixed-page book.
#[derive(Default)]
pub(super) struct FixedState {
    /// Fractional pan position across available travel (`0..=1`). In Continuous
    /// mode, `pan.1` is the fractional offset within the leading page's slot.
    pub(super) pan: (f32, f32),
    /// True once `pan` has been initialized for this session or rotation.
    pub(super) pan_set: bool,
    /// When turning pages from `step_fixed`, rotating, or restoring a saved
    /// continuous offset, keep `pan` instead of resetting on `announce`.
    pub(super) keep_pan_on_announce: bool,
    /// Last offset written to `verso-position` (or restored on open), so
    /// scrolling within the same leading page triggers a position save.
    pub(super) saved_offset: Option<FixedOffset>,
    /// Monotonic counter for `Command::FixedRegion` / `Command::FixedContinuous`.
    next_request: u64,
    /// Latest in-flight request: `(generation, request_id, page, emit_page)`.
    active_request: Option<(u64, u64, usize, bool)>,
    /// Latest viewport geometry: `(generation, page, frame)`.
    frame: Option<(u64, usize, FixedFrame)>,
    /// Latest crisp rendered viewport pixels: `(generation, page, pixels)`.
    region: Option<(u64, usize, PixelBuf)>,
    /// Continuous mode bounded window bounds and metrics (`<= MAX_CONTINUOUS_WINDOW`).
    window_lo: usize,
    window_hi: usize,
    window_metrics: Vec<FixedPageMetrics>,
    viewport_h: i32,
    slot_height: f32,
    max_pan_y: f32,
    /// True when the Continuous viewport has reached the end of the last page.
    at_end: bool,
    /// The last move, if it was forward and hasn't finished the book yet.
    pub(super) advance: Option<Advance>,
    /// True only after settling at `at_end`, so a separate forward pull opens Finish.
    end_armed: bool,
    /// Accumulated forward overscroll pixels during an armed pull at the end.
    end_pull: f32,
    /// Vertical scroll past the known window that `verso-book` hasn't resolved
    /// yet. Every request carries all of it, as only the latest one is answered.
    pub(super) pending_overflow_y: f32,
    /// The `FixedRegion` that moved `verso-book` to another fit or zoom: pages
    /// arriving before its reply were drawn at the old one.
    resync: Option<u64>,
    /// The page shown when the fit or zoom changed. Its cached page has the old
    /// one, but presenting it still needs it, so it goes with the next page.
    outdated_page: Option<usize>,
}

impl FixedState {
    /// Restores a persisted continuous offset on open so `fixed_page_announced`
    /// preserves it instead of resetting to `(entry_x, 0.0)`.
    pub(super) fn restore_saved_offset(&mut self, offset: FixedOffset) {
        let o = offset.clamped();
        self.pan = (o.x, o.y);
        self.pan_set = true;
        self.keep_pan_on_announce = true;
        self.saved_offset = Some(o);
    }

    pub(super) fn current_offset(&self) -> FixedOffset {
        FixedOffset { x: self.pan.0, y: self.pan.1 }.clamped()
    }

    pub(super) fn offset_dirty(&self) -> bool {
        let current = self.current_offset();
        match self.saved_offset {
            Some(saved) => (saved.x - current.x).abs() > 1e-4 || (saved.y - current.y).abs() > 1e-4,
            None => true,
        }
    }

    pub(super) fn mark_offset_saved(&mut self, offset: Option<FixedOffset>) {
        self.saved_offset = offset;
    }

    /// Whether `verso-book` hasn't answered the latest fit or zoom change.
    pub(super) fn resyncing(&self) -> bool {
        self.resync.is_some()
    }

    /// Ends the wait for `verso-book` to draw at the new fit or zoom.
    pub(super) fn end_resync(&mut self) {
        self.resync = None;
    }

    /// Drops cached pixels and geometry from a previous layout generation.
    pub(super) fn clear_for_layout(&mut self, keep_pan: bool) {
        self.resync = None;
        self.outdated_page = None;
        self.pending_overflow_y = 0.0;
        self.active_request = None;
        self.frame = None;
        self.region = None;
        self.window_metrics.clear();
        self.at_end = false;
        self.end_armed = false;
        self.end_pull = 0.0;
        if keep_pan {
            self.keep_pan_on_announce = self.pan_set;
        } else {
            self.pan_set = false;
            self.keep_pan_on_announce = false;
            self.saved_offset = None;
        }
    }

    /// Drops cached pixels for a page change while optionally keeping `pan`.
    pub(super) fn clear_for_page(&mut self, keep_pan: bool) {
        self.pending_overflow_y = 0.0;
        self.active_request = None;
        self.frame = None;
        self.region = None;
        self.window_metrics.clear();
        self.at_end = false;
        self.end_armed = false;
        self.end_pull = 0.0;
        if keep_pan {
            self.keep_pan_on_announce = true;
        } else {
            self.pan_set = false;
            self.keep_pan_on_announce = false;
        }
    }

    #[cfg(test)]
    pub(super) fn drawn(&self) -> bool {
        self.active_request.is_none()
    }

    #[cfg(test)]
    pub(super) fn forget_window(&mut self) {
        self.window_metrics.clear();
    }

    pub(super) fn region_pixels(&self, generation: u64, page: usize) -> Option<&[u8]> {
        let (g, p, pixels) = self.region.as_ref()?;
        (*g == generation && *p == page).then_some(pixels.as_ref())
    }
}

impl Session {
    pub(super) fn is_fixed_continuous(&self) -> bool {
        if !self.fixed {
            return false;
        }
        match &self.pdf {
            Some(v) => v.continuous,
            None => self.applied.fixed_view.layout == FixedLayout::Continuous,
        }
    }

    fn continuous_gap_px(&self) -> f32 {
        (pdf::CONTINUOUS_GAP_DP * self.screen.dpi.max(1) as f32 / 160.0).round().max(1.0)
    }

    fn end_pull_threshold_px(&self) -> f32 {
        (END_PULL_DP * self.screen.dpi.max(1) as f32 / 160.0).max(24.0)
    }

    /// Synthesizes page metadata for `presented` in Continuous mode when the
    /// leading page was rendered via `Command::FixedContinuous` rather than
    /// `Command::Page`. Holds an empty pixel buffer because pixels are served
    /// from `fixed_state.region`.
    pub(super) fn continuous_shown_page(&self, generation: u64, number: usize) -> Arc<Page> {
        let number = number.min(self.pages.saturating_sub(1));
        Arc::new(Page {
            generation,
            number,
            part: 0,
            parts: 1,
            color: ColorMode::Color32,
            pixels: Vec::new().into(),
            position: pdf::position(number, 0),
            progress: pdf::page_progress(number, self.pages),
            offset: None,
            images: false,
            panels: false,
            grid: false,
            part_at: None,
            annotation_revision: 0,
            contrast: 0,
            hinting: Default::default(),
            dark: false,
            annotations: Vec::new(),
            painted: Vec::new(),
            links: Vec::new(),
            image_rects: Vec::new(),
        })
    }

    fn active_fixed_mode(&self) -> (View, u16) {
        match &self.pdf {
            Some(v) => (v.view, v.effective_zoom_percent()),
            None => {
                let d = self.applied.fixed_view;
                let view = match d.fit {
                    FixedFit::Page => View::Page,
                    FixedFit::Width => View::Width,
                    FixedFit::Zoom => View::Zoom,
                };
                (view, PdfView::ZOOM_PERCENT.clamp(d.zoom as i32) as u16)
            }
        }
    }

    fn current_fixed_frame(&self) -> Option<FixedFrame> {
        let (g, p, frame) = self.fixed_state.frame?;
        (g == self.cache.generation && p == self.target.0).then_some(frame)
    }

    /// Called after a fixed page is announced in `Session::announce`.
    pub(super) fn fixed_page_announced(&mut self) {
        if !self.fixed {
            return;
        }
        let keep = std::mem::take(&mut self.fixed_state.keep_pan_on_announce);
        if !keep || !self.fixed_state.pan_set {
            self.fixed_state.pan = pdf::fixed_entry_pan(true, self.turns_rtl());
            self.fixed_state.pan_set = true;
        }
        if self.is_fixed_continuous() {
            self.request_fixed_continuous(0.0, true);
        } else {
            let (view, _) = self.active_fixed_mode();
            let emit_page = view != View::Page;
            self.request_fixed_region(emit_page);
        }
    }

    /// Sends a bounded viewport-sized render request for the current page.
    pub(super) fn request_fixed_region(&mut self, emit_page: bool) {
        if !self.fixed || self.phase != Phase::Open || self.pages == 0 {
            return;
        }
        if self.is_fixed_continuous() {
            return self.request_fixed_continuous(0.0, emit_page);
        }
        let (view, zoom_percent) = self.active_fixed_mode();
        self.fixed_state.next_request += 1;
        let request_id = self.fixed_state.next_request;
        let generation = self.cache.generation;
        let page = self.target.0.min(self.pages - 1);
        let (pan_x, pan_y) = self.fixed_state.pan;
        self.fixed_state.active_request = Some((generation, request_id, page, emit_page));
        self.send(Command::FixedRegion {
            generation,
            request_id,
            page,
            view,
            zoom_percent,
            pan_x: pan_x.clamp(0.0, 1.0),
            pan_y: pan_y.clamp(0.0, 1.0),
            dark: false,
        });
    }

    /// Sends a coalesced Continuous viewport render request for the bounded
    /// window around `self.target.0`.
    fn request_fixed_continuous(&mut self, scroll_delta_y: f32, emit_page: bool) {
        if !self.fixed || self.phase != Phase::Open || self.pages == 0 {
            return;
        }
        let (view, zoom_percent) = self.active_fixed_mode();
        self.fixed_state.next_request += 1;
        let request_id = self.fixed_state.next_request;
        let generation = self.cache.generation;
        let leading = self.target.0.min(self.pages - 1);
        let (pan_x, pan_y) = self.fixed_state.pan;
        self.fixed_state.active_request = Some((generation, request_id, leading, emit_page));
        self.fixed_state.pending_overflow_y = scroll_delta_y;
        self.send(Command::FixedContinuous {
            generation,
            request_id,
            leading,
            view,
            zoom_percent,
            pan_x: pan_x.clamp(0.0, 1.0),
            pan_y: pan_y.clamp(0.0, 1.0),
            scroll_delta_y,
            gap_px: self.continuous_gap_px(),
            dark: false,
        });
    }

    /// Draws the pages beside this one again once `verso-book` draws at the new
    /// fit or zoom. Called for every region reply, also for a page left since:
    /// replies come in order, so later pages have the new view.
    pub(super) fn fixed_view_synced(&mut self, generation: u64, request_id: u64) {
        if generation == self.cache.generation && self.fixed_state.resync.is_some_and(|id| request_id >= id) {
            self.fixed_state.end_resync();
            self.prefetch_settled();
        }
    }

    /// Drops the page whose cached pixels predate a fit or zoom change, once
    /// another page is announced.
    pub(super) fn drop_outdated_page(&mut self, announced: usize) {
        if let Some(page) = self.fixed_state.outdated_page.take_if(|page| *page != announced) {
            self.cache.evict(|cached| cached.number == page);
        }
    }

    /// Handles a `Reply::FixedRegion`, rejecting stale generations, pages or
    /// superseded request IDs.
    pub(super) fn receive_fixed_region(
        &mut self,
        generation: u64,
        request_id: u64,
        page: usize,
        frame: FixedFrame,
        pixels: PixelBuf,
    ) {
        if !self.fixed || self.is_fixed_continuous() || generation != self.cache.generation || page != self.target.0 {
            return;
        }
        let Some((req_g, req_id, req_p, emit_page)) = self.fixed_state.active_request else {
            return;
        };
        if req_g != generation || req_id != request_id || req_p != page {
            return;
        }
        self.fixed_state.active_request = None;
        self.fixed_state.frame = Some((generation, page, frame));
        self.fixed_state.region = Some((generation, page, pixels));
        self.announce_fixed_viewport();
        if emit_page {
            self.next_revision += 1;
            self.revisions.insert((generation, page, 0), self.next_revision);
            let described = self.cache.get(page, 0).map(|cached| self.describe(&cached)).or_else(|| {
                self.shown.as_ref().filter(|s| s.generation == generation && s.number == page).map(|s| self.describe(s))
            });
            if let Some(page_desc) = described {
                self.events.push(ReaderEvent::Page { page: page_desc });
            }
        }
    }

    /// Handles a `Reply::FixedContinuous`, adopting the resolved leading page,
    /// offset and bounded window while rejecting stale generations or
    /// superseded request IDs.
    pub(super) fn receive_fixed_continuous(
        &mut self,
        generation: u64,
        request_id: u64,
        continuous: ContinuousFrame,
        pixels: PixelBuf,
    ) {
        if !self.fixed || !self.is_fixed_continuous() || generation != self.cache.generation {
            return;
        }
        let Some((req_g, req_id, _, emit_page)) = self.fixed_state.active_request else {
            return;
        };
        if req_g != generation || req_id != request_id {
            return;
        }
        self.fixed_state.active_request = None;
        self.fixed_state.pending_overflow_y = 0.0;
        let leading = continuous.leading.min(self.pages.saturating_sub(1));
        self.announced = Some((generation, leading, 0));
        self.target = (leading, 0);
        self.target_share = pdf::page_progress(leading, self.pages);
        self.anchor = pdf::position(leading, 0);
        self.anchor_progress = self.target_share;
        self.fixed_state.pan = (continuous.pan_x.clamp(0.0, 1.0), continuous.pan_y.clamp(0.0, 1.0));
        self.fixed_state.pan_set = true;
        self.fixed_state.frame = Some((generation, leading, continuous.frame));
        self.fixed_state.region = Some((generation, leading, pixels));
        self.fixed_state.window_lo = continuous.window_lo;
        self.fixed_state.window_hi = continuous.window_hi;
        self.fixed_state.window_metrics = continuous.window_metrics;
        self.fixed_state.viewport_h = continuous.viewport_h;
        self.fixed_state.slot_height = continuous.slot_height;
        self.fixed_state.max_pan_y = continuous.max_pan_y;
        self.fixed_state.at_end = continuous.at_end;
        if !continuous.at_end {
            self.fixed_state.end_armed = false;
            self.fixed_state.end_pull = 0.0;
        }
        self.announce_fixed_viewport();
        if emit_page {
            self.next_revision += 1;
            self.revisions.insert((generation, leading, 0), self.next_revision);
            let page_meta = self.continuous_shown_page(generation, leading);
            let page_desc = self.describe(&page_meta);
            self.events.push(ReaderEvent::Page { page: page_desc });
            self.emit_chrome_for(&page_meta);
        }
    }

    pub(super) fn fixed_viewport(&self) -> Option<FixedViewport> {
        if !self.fixed {
            return None;
        }
        let frame = self.current_fixed_frame()?;
        let continuous = self.is_fixed_continuous();
        let (view_index, view_count) = if continuous {
            pdf::continuous_stop_index(frame.cols, frame.rows, self.fixed_state.pan, self.turns_rtl())
        } else {
            pdf::fixed_stop_index(frame.cols, frame.rows, self.fixed_state.pan, self.turns_rtl())
        };
        let (_, zoom) = self.active_fixed_mode();
        Some(FixedViewport {
            generation: self.cache.generation,
            page: self.target.0 as u32,
            base_scale: frame.base,
            scale: frame.scale,
            page_width: frame.wide,
            page_height: frame.tall,
            travel_x: frame.dx,
            travel_y: frame.dy,
            pan_x: self.fixed_state.pan.0.clamp(0.0, 1.0),
            pan_y: self.fixed_state.pan.1.clamp(0.0, 1.0),
            cols: frame.cols as u32,
            rows: frame.rows as u32,
            view_index: view_index as u32,
            view_count: view_count as u32,
            zoom: u32::from(zoom),
            can_fit_width: frame.can_fit_width(self.screen.width as i32),
            draw_x: frame.at.x,
            draw_y: frame.at.y,
            draw_width: frame.src.w,
            draw_height: frame.src.h,
            continuous,
            slot_height: if continuous { self.fixed_state.slot_height } else { frame.tall },
            max_pan_y: if continuous { self.fixed_state.max_pan_y } else { 1.0 },
            window_lo: if continuous { self.fixed_state.window_lo as u32 } else { self.target.0 as u32 },
            window_hi: if continuous { self.fixed_state.window_hi as u32 } else { self.target.0 as u32 },
            at_end: continuous && self.fixed_state.at_end,
            end_armed: continuous && self.fixed_state.end_armed,
        })
    }

    pub(super) fn announce_fixed_viewport(&mut self) {
        if let Some(viewport) = self.fixed_viewport() {
            self.events.push(ReaderEvent::FixedViewport { viewport });
        }
    }

    /// Scrolls a Continuous fixed-page book by `(delta_x, delta_y)` viewport
    /// pixels (positive `delta_y` scrolls down/forward). Uses cached bounded
    /// window metrics for immediate exact stepping across mixed page sizes,
    /// delegating any multi-page overflow beyond `[window_lo..=window_hi]` to
    /// `verso-book`. Stops at the end; only a separate forward pull after
    /// `settle_fixed_scroll` goes past it.
    pub(super) fn scroll_fixed(&mut self, delta_x: f32, delta_y: f32, at: Moment) -> bool {
        if !self.is_fixed_continuous() || !self.laid_out() {
            return false;
        }
        let dx_px = if delta_x.is_finite() { delta_x } else { 0.0 };
        let dy_px = if delta_y.is_finite() { delta_y } else { 0.0 };
        // Goes on from where the request under way will land.
        let dy_total = self.fixed_state.pending_overflow_y + dy_px;
        let mut pan_x = self.fixed_state.pan.0.clamp(0.0, 1.0);
        if let Some(frame) = self.current_fixed_frame()
            && frame.dx > 0.5
        {
            pan_x = (pan_x + dx_px / frame.dx).clamp(0.0, 1.0);
        }

        let last = self.pages.saturating_sub(1);
        let vh = if self.fixed_state.viewport_h > 0 {
            self.fixed_state.viewport_h
        } else {
            self.screen.height.max(1) as i32
        };
        let window_lo = self.fixed_state.window_lo;
        let window_hi = self.fixed_state.window_hi;
        let metrics_for = |p: usize| -> Option<FixedPageMetrics> {
            self.fixed_state.window_metrics.iter().find(|m| m.page == p).copied()
        };

        let mut leading = self.target.0.min(last);
        let mut overflow_y = 0.0f32;
        let mut pan_y = self.fixed_state.pan.1.clamp(0.0, 1.0);
        let mut at_end = self.fixed_state.at_end;
        let mut overscroll = 0.0f32;

        if let Some(mut m) = metrics_for(leading) {
            let mut y = pan_y * m.slot + dy_total;
            while y >= m.slot && leading < last {
                if leading + 1 > window_hi {
                    overflow_y = y - m.slot;
                    y = m.slot;
                    break;
                }
                y -= m.slot;
                leading += 1;
                if let Some(next_m) = metrics_for(leading) {
                    m = next_m;
                } else {
                    overflow_y = y;
                    y = 0.0;
                    break;
                }
            }
            while y < 0.0 && leading > 0 {
                if leading - 1 < window_lo {
                    overflow_y = y;
                    y = 0.0;
                    break;
                }
                leading -= 1;
                if let Some(prev_m) = metrics_for(leading) {
                    m = prev_m;
                    y += m.slot;
                } else {
                    overflow_y = y;
                    y = 0.0;
                    break;
                }
            }
            if leading == 0 && y < 0.0 {
                y = 0.0;
            }
            if overflow_y == 0.0 && leading == last {
                let end = (m.tall - vh as f32).max(0.0);
                if y >= end {
                    overscroll = y - end;
                    y = end;
                    at_end = true;
                } else {
                    at_end = y >= end - 1.0;
                }
            } else if overflow_y == 0.0 {
                at_end = false;
            }
            pan_y = if m.slot > 0.0 { (y / m.slot).clamp(0.0, 1.0) } else { 0.0 };
        } else {
            overflow_y = dy_total;
        }

        // Pulling at the end moves nothing, so it isn't reading onto it.
        if dy_px < 0.0 {
            self.fixed_state.advance = None;
        } else if dy_px > 0.0 && !self.fixed_state.at_end {
            self.fixed_state.advance = Some(Advance::Scroll);
        }
        self.target = (leading, 0);
        self.fixed_state.pan = (pan_x, pan_y);
        self.fixed_state.pan_set = true;
        if !at_end || dy_px < 0.0 {
            self.fixed_state.at_end = at_end;
            self.fixed_state.end_armed = false;
            self.fixed_state.end_pull = 0.0;
        } else {
            self.fixed_state.at_end = true;
            if self.fixed_state.end_armed && overscroll > 0.0 {
                self.fixed_state.end_pull += overscroll;
                if self.fixed_state.end_pull >= self.end_pull_threshold_px() {
                    self.finish_fixed_end(at);
                    return true;
                }
            }
        }

        self.request_fixed_continuous(overflow_y, true);
        true
    }

    /// Marks the end of a Continuous scroll gesture, arming the separate-pull
    /// guard if and only if settled at the end of the last page.
    pub(super) fn settle_fixed_scroll(&mut self) {
        if !self.is_fixed_continuous() {
            return;
        }
        self.fixed_state.end_pull = 0.0;
        let armed = self.fixed_state.at_end && self.target.0 + 1 >= self.pages;
        if self.fixed_state.end_armed != armed {
            self.fixed_state.end_armed = armed;
            self.announce_fixed_viewport();
        }
    }

    /// A separate forward pull at the end of a Continuous fixed-page book went
    /// past it.
    fn finish_fixed_end(&mut self, at: Moment) {
        self.fixed_state.end_armed = false;
        self.fixed_state.end_pull = 0.0;
        self.announce_fixed_viewport();
        if self.ends_at(self.target.0) {
            self.reach_end(at.unix);
        }
    }

    /// Whether the end of the last page is drawn: its last step, and in
    /// Continuous its bottom (in the last column, when stepping).
    pub(super) fn fixed_end_drawn(&self) -> bool {
        let state = &self.fixed_state;
        if self.is_fixed_continuous() {
            return state.active_request.is_none()
                && state.at_end
                && (state.advance == Some(Advance::Scroll) || self.in_last_column());
        }
        // A whole page has one step, and its region brings no new `Page` event.
        self.active_fixed_mode().0 == View::Page
            || state.active_request.is_none() && self.current_fixed_frame().is_some() && !self.steps_within_page(true)
    }

    fn in_last_column(&self) -> bool {
        self.current_fixed_frame().is_none_or(|frame| {
            let (stop, _) = pdf::continuous_stop_index(frame.cols, frame.rows, self.fixed_state.pan, self.turns_rtl());
            (stop + 1).is_multiple_of(frame.cols.max(1))
        })
    }

    /// The status change for the page or step just presented; `moved_on`: it
    /// is a later page than the one before. A step whose region isn't drawn yet
    /// waits for its own presentation.
    pub(super) fn fixed_presented(&mut self, moved_on: bool, last: usize, now: u64) -> Option<Status> {
        self.fixed_state.advance?;
        let number = self.shown.as_ref()?.number;
        let at_end = number >= last;
        if at_end {
            if self.target.0 != number || !self.fixed_end_drawn() {
                return None;
            }
            // Judged once: the same page drawn again, after Undo say, isn't reading.
            self.fixed_state.advance = None;
        } else if !moved_on {
            return None;
        }
        self.status.turned_forward_onto(number, at_end, last, &self.book.id, now)
    }

    /// Steps to the previous or next overlapping region in reading order
    /// (respecting RTL), turning to the adjacent page entering at its far edge
    /// when crossing past the first or last stop.
    pub(super) fn step_fixed(&mut self, forward: bool, now: u64) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let advance = forward.then_some(Advance::Step);
        // Continuous stops at the last page's bottom, short of its last row of
        // stops: what is left there is the columns beside this one.
        let bottom = forward && self.is_fixed_continuous() && self.fixed_state.at_end;
        if bottom && self.in_last_column() {
            return self.advance_past_end(now);
        }
        let rtl = self.turns_rtl();
        let dir = if forward { 1 } else { -1 };
        let continuous = self.is_fixed_continuous();
        let step_result = if let Some(frame) = self.current_fixed_frame() {
            if continuous {
                pdf::continuous_step(frame.cols, frame.rows, self.fixed_state.pan, dir, rtl)
            } else {
                pdf::fixed_step(frame.cols, frame.rows, self.fixed_state.pan, dir, rtl)
            }
        } else {
            Err(pdf::fixed_entry_pan(forward, rtl))
        };
        match step_result {
            Ok((next_x, next_y, index, total)) => {
                let next_y = if bottom { self.fixed_state.pan.1 } else { next_y };
                self.fixed_state.pan = (next_x, next_y);
                self.fixed_state.pan_set = true;
                self.fixed_state.advance = advance;
                self.announce_fixed_viewport();
                self.request_fixed_region(true);
                if total > 1 {
                    self.events.push(ReaderEvent::FixedViewStep {
                        page: self.target.0 as u32 + 1,
                        view: index as u32 + 1,
                        views: total as u32,
                    });
                }
                true
            }
            Err(enter_pan) => {
                let next_page = if forward {
                    self.target.0.checked_add(1).filter(|&p| p < self.pages)
                } else {
                    self.target.0.checked_sub(1)
                };
                let Some(next_page) = next_page else {
                    return forward && self.advance_past_end(now);
                };
                self.fixed_state.pan = enter_pan;
                self.fixed_state.clear_for_page(true);
                self.fixed_state.pan_set = true;
                if continuous {
                    self.target = (next_page, 0);
                    self.anchor = pdf::position(next_page, 0);
                    self.fixed_state.advance = advance;
                    self.request_fixed_continuous(0.0, true);
                    true
                } else {
                    let moved = self.go_to(next_page, 0, true);
                    self.fixed_state.advance = advance.filter(|_| moved);
                    moved
                }
            }
        }
    }

    /// Whether a turn from here stays on this page, at another region.
    pub(super) fn steps_within_page(&self, forward: bool) -> bool {
        if forward && self.is_fixed_continuous() && self.fixed_state.at_end {
            return !self.in_last_column();
        }
        self.current_fixed_frame().is_some_and(|frame| {
            let step = if self.is_fixed_continuous() { pdf::continuous_step } else { pdf::fixed_step };
            step(frame.cols, frame.rows, self.fixed_state.pan, if forward { 1 } else { -1 }, self.turns_rtl()).is_ok()
        })
    }

    /// Updates fractional pan (`0..=1`) on the current page without changing
    /// fit/zoom or triggering a full relayout.
    pub(super) fn set_fixed_pan(&mut self, pan_x: f32, pan_y: f32) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let next = (
            if pan_x.is_finite() { pan_x.clamp(0.0, 1.0) } else { self.fixed_state.pan.0 },
            if pan_y.is_finite() { pan_y.clamp(0.0, 1.0) } else { self.fixed_state.pan.1 },
        );
        self.fixed_state.pan = next;
        self.fixed_state.pan_set = true;
        self.not_forward();
        self.announce_fixed_viewport();
        self.request_fixed_region(true);
        true
    }

    /// Changes fit/zoom and fractional pan together without tearing down the
    /// layout generation, persisting the per-book override and requesting a
    /// crisp viewport-sized render.
    pub(super) fn set_fixed_zoom_pan(&mut self, fit: FixedFit, zoom: u32, pan_x: f32, pan_y: f32) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let zoom_clamped = PdfView::ZOOM_PERCENT.clamp(zoom as i32) as u16;
        let view = match fit {
            FixedFit::Page => View::Page,
            FixedFit::Width => View::Width,
            FixedFit::Zoom => View::Zoom,
        };
        let before = self.active_fixed_mode();
        let mut next = self.pdf.clone().unwrap_or_default();
        next.view = view;
        next.zoom_percent = Some(zoom_clamped);
        next.customized = true;
        self.pdf_customized = true;
        self.pdf = Some(next.clone());
        self.saved_pdf = Some(next.clone());
        if let Some(writer) = &self.writer {
            writer.save_pdf_view(next);
        }
        let pan = (
            if pan_x.is_finite() { pan_x.clamp(0.0, 1.0) } else { self.fixed_state.pan.0 },
            if pan_y.is_finite() { pan_y.clamp(0.0, 1.0) } else { self.fixed_state.pan.1 },
        );
        self.fixed_state.pan = pan;
        self.fixed_state.pan_set = true;
        self.not_forward();
        self.announce_layout();
        self.request_fixed_region(true);
        if !self.is_fixed_continuous() && self.active_fixed_mode() != before {
            // The pages drawn ahead have the old fit.
            let shown = self.target.0;
            self.cache.evict(|page| page.number != shown);
            self.fixed_state.outdated_page = Some(shown);
            self.fixed_state.resync = Some(self.fixed_state.next_request);
        }
        true
    }

    /// Double-tap rule matching the prototype:
    /// - If zoomed past Page fit (`scale > base * 1.01`) → fit `Page`.
    /// - Else if the page has horizontal slack in Page fit → fit `Width`.
    /// - Else zoom ×2 centered at `(tap_x, tap_y)` viewport pixels.
    ///
    /// In Continuous mode, preserves the leading page's vertical offset `pan.1`.
    pub(super) fn double_tap_fixed(&mut self, tap_x: f32, tap_y: f32) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let Some(frame) = self.current_fixed_frame() else {
            return false;
        };
        let (_, zoom) = self.active_fixed_mode();
        let entry = pdf::fixed_entry_pan(true, self.turns_rtl());
        let keep_y = if self.is_fixed_continuous() { self.fixed_state.pan.1 } else { entry.1 };
        if frame.scale > frame.base * 1.01 {
            return self.set_fixed_zoom_pan(FixedFit::Page, u32::from(zoom), entry.0, keep_y);
        }
        if frame.can_fit_width(self.screen.width as i32) {
            return self.set_fixed_zoom_pan(FixedFit::Width, u32::from(zoom), entry.0, keep_y);
        }
        self.commit_fixed_pinch(tap_x, tap_y, tap_x, tap_y, 2.0)
    }

    /// Commits a pinch gesture keeping the content point at `(from_x, from_y)`
    /// positioned at `(to_x, to_y)` while scaling by `factor`, entering `Zoom`
    /// fit clamped to `100..=500%`.
    pub(super) fn commit_fixed_pinch(&mut self, from_x: f32, from_y: f32, to_x: f32, to_y: f32, factor: f32) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let Some(frame) = self.current_fixed_frame() else {
            return false;
        };
        // Touches come in screen pixels, but the frame lies between the bars.
        let area =
            pdf::viewport(self.screen.width, self.screen.height, self.thread.dpi(), &self.effective_page_layout());
        let viewport = (area.w.max(1), area.h.max(1));
        let (from_y, to_y) = (from_y - area.y as f32, to_y - area.y as f32);
        let (next_zoom, next_x, next_y) = if self.is_fixed_continuous() {
            let metrics = FixedPageMetrics {
                page: self.target.0,
                base: frame.base,
                scale: frame.scale,
                wide: frame.wide,
                tall: frame.tall,
                dx: frame.dx,
                slot: self.fixed_state.slot_height.max(1.0),
            };
            pdf::continuous_zoom_around(
                metrics,
                self.fixed_state.pan,
                viewport,
                (from_x, from_y),
                (to_x, to_y),
                factor,
                self.continuous_gap_px(),
            )
        } else {
            pdf::fixed_zoom_around(frame, self.fixed_state.pan, viewport, (from_x, from_y), (to_x, to_y), factor)
        };
        self.set_fixed_zoom_pan(FixedFit::Zoom, u32::from(next_zoom), next_x, next_y)
    }
}
