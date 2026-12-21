//! Fixed-page zoom, pan and overlapping-region stepping (PDFs and comics).
//!
//! Pan coordinates are stored as fractions of available travel (`0..=1`) so
//! rotating the screen keeps the same edge in view. Every stop grid spaces
//! stops evenly edge to edge with at least 15% overlap (`pdf::fixed_stops`).
//! No panel detection is run on mobile.

use verso_core::document::pdf::{self, FixedFrame, PdfView, View};
use verso_core::document::thread::{Command, PixelBuf};

use super::types::{FixedViewport, ReaderEvent};
use super::{Phase, Session};
use crate::settings::FixedFit;

/// Ephemeral zoom/pan/region state for the open fixed-page book.
#[derive(Default)]
pub(super) struct FixedState {
    /// Fractional pan position across available travel (`0..=1`).
    pub(super) pan: (f32, f32),
    /// True once `pan` has been initialized for this session or rotation.
    pub(super) pan_set: bool,
    /// When turning pages from `step_fixed` or rotating, keep `pan` instead
    /// of resetting to the default entry edge on `announce`.
    pub(super) keep_pan_on_announce: bool,
    /// Monotonic counter for `Command::FixedRegion` so stale tiles drop.
    next_request: u64,
    /// Latest in-flight request: `(generation, request_id, page, emit_page)`.
    active_request: Option<(u64, u64, usize, bool)>,
    /// Latest viewport geometry: `(generation, page, frame)`.
    frame: Option<(u64, usize, FixedFrame)>,
    /// Latest crisp rendered viewport pixels: `(generation, page, pixels)`.
    region: Option<(u64, usize, PixelBuf)>,
}

impl FixedState {
    /// Drops cached pixels and geometry from a previous layout generation.
    pub(super) fn clear_for_layout(&mut self, keep_pan: bool) {
        self.active_request = None;
        self.frame = None;
        self.region = None;
        if keep_pan {
            self.keep_pan_on_announce = self.pan_set;
        } else {
            self.pan_set = false;
            self.keep_pan_on_announce = false;
        }
    }

    /// Drops cached pixels for a page change while optionally keeping `pan`.
    pub(super) fn clear_for_page(&mut self, keep_pan: bool) {
        self.active_request = None;
        self.frame = None;
        self.region = None;
        if keep_pan {
            self.keep_pan_on_announce = true;
        } else {
            self.pan_set = false;
            self.keep_pan_on_announce = false;
        }
    }

    pub(super) fn region_pixels(&self, generation: u64, page: usize) -> Option<&[u8]> {
        let (g, p, pixels) = self.region.as_ref()?;
        (*g == generation && *p == page).then_some(pixels.as_ref())
    }
}

impl Session {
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
        let (view, _) = self.active_fixed_mode();
        let emit_page = view != View::Page;
        self.request_fixed_region(emit_page);
    }

    /// Sends a bounded viewport-sized render request for the current page.
    pub(super) fn request_fixed_region(&mut self, emit_page: bool) {
        if !self.fixed || self.phase != Phase::Open || self.pages == 0 {
            return;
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
        if !self.fixed || generation != self.cache.generation || page != self.target.0 {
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

    pub(super) fn fixed_viewport(&self) -> Option<FixedViewport> {
        if !self.fixed {
            return None;
        }
        let frame = self.current_fixed_frame()?;
        let (view_index, view_count) =
            pdf::fixed_stop_index(frame.cols, frame.rows, self.fixed_state.pan, self.turns_rtl());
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
        })
    }

    pub(super) fn announce_fixed_viewport(&mut self) {
        if let Some(viewport) = self.fixed_viewport() {
            self.events.push(ReaderEvent::FixedViewport { viewport });
        }
    }

    /// Steps to the previous or next overlapping region in reading order
    /// (respecting RTL), turning to the adjacent page entering at its far edge
    /// when crossing past the first or last stop.
    pub(super) fn step_fixed(&mut self, forward: bool) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let rtl = self.turns_rtl();
        let dir = if forward { 1 } else { -1 };
        let step_result = if let Some(frame) = self.current_fixed_frame() {
            pdf::fixed_step(frame.cols, frame.rows, self.fixed_state.pan, dir, rtl)
        } else {
            Err(pdf::fixed_entry_pan(forward, rtl))
        };
        match step_result {
            Ok((next_x, next_y, index, total)) => {
                self.fixed_state.pan = (next_x, next_y);
                self.fixed_state.pan_set = true;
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
                    return false;
                };
                self.fixed_state.pan = enter_pan;
                self.fixed_state.clear_for_page(true);
                self.fixed_state.pan_set = true;
                self.go_to(next_page, 0, true)
            }
        }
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
        self.announce_layout();
        self.request_fixed_region(true);
        true
    }

    /// Double-tap rule matching the prototype:
    /// - If zoomed past Page fit (`scale > base * 1.01`) → fit `Page`.
    /// - Else if the page has horizontal slack in Page fit → fit `Width`.
    /// - Else zoom ×2 centered at `(tap_x, tap_y)` viewport pixels.
    pub(super) fn double_tap_fixed(&mut self, tap_x: f32, tap_y: f32) -> bool {
        if !self.fixed || !self.laid_out() {
            return false;
        }
        let Some(frame) = self.current_fixed_frame() else {
            return false;
        };
        let (_, zoom) = self.active_fixed_mode();
        let entry = pdf::fixed_entry_pan(true, self.turns_rtl());
        if frame.scale > frame.base * 1.01 {
            return self.set_fixed_zoom_pan(FixedFit::Page, u32::from(zoom), entry.0, entry.1);
        }
        if frame.can_fit_width(self.screen.width as i32) {
            return self.set_fixed_zoom_pan(FixedFit::Width, u32::from(zoom), entry.0, entry.1);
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
        let viewport = (self.screen.width.max(1) as i32, self.screen.height.max(1) as i32);
        let (next_zoom, next_x, next_y) =
            pdf::fixed_zoom_around(frame, self.fixed_state.pan, viewport, (from_x, from_y), (to_x, to_y), factor);
        self.set_fixed_zoom_pan(FixedFit::Zoom, u32::from(next_zoom), next_x, next_y)
    }
}
