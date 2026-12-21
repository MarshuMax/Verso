//! Text previews: the current passage laid out with unsaved text settings,
//! over the book thread's partial-layout protocol (`Command::Layout` with
//! `preview`, `Reply::Preview`). A preview is never presented, saved or
//! cached, and changes nothing of the reader: the target, the announced
//! layout and the return history stay. The newest request wins; a real
//! layout, a close or a flush drops older replies.
//!
//! A book that can't lay out in part replies with a full layout instead
//! (one with a single section, no cache file, or a preview that crosses the
//! two-page decision). That full layout is swallowed and the applied
//! settings are laid out again: a book that can't lay out in part is then
//! not previewed again in this session.

use std::sync::Arc;

use verso_core::document::thread::{Command, Page};
use verso_core::document::typography::{TextShaping, Typography};

use super::types::{PagePixels, ReaderEvent, theme_colors};
use super::{Phase, Session};
use crate::settings::TypographySettings;

/// What a session's preview is doing: the request on the book thread, the
/// newest one waiting behind it, and what the engine holds.
#[derive(Default)]
pub(super) struct Preview {
    /// A preview layout is on the book thread; its reply is awaited.
    pub(super) sent: Option<u64>,
    /// The newest request waiting for `sent`'s reply; older ones are dropped.
    pub(super) waiting: Option<(u64, Typography)>,
    /// The engine holds this typography in partial layout.
    pub(super) active: bool,
    /// The book can't lay out in part: no more previews this session.
    pub(super) unsupported: bool,
    /// A fallback's full layout is being swallowed until the restore
    /// layout's `Opened`; its page is dropped too.
    pub(super) restoring: bool,
}

impl Preview {
    /// Drops whatever a preview left. A real layout uses this; `unsupported`
    /// stays, since it is a fact about the book.
    pub(super) fn clear(&mut self) {
        self.sent = None;
        self.waiting = None;
        self.active = false;
        self.restoring = false;
    }
}

impl Session {
    /// A preview is laid out, or on its way: page commands must wait, since
    /// the book thread ends a preview with a full layout when one arrives.
    pub(super) fn previewing(&self) -> bool {
        self.preview.sent.is_some() || self.preview.active || self.preview.restoring
    }

    /// Lays the current passage out with unsaved typography and returns the
    /// request id its `Preview` event carries. None on fixed pages, before
    /// the first page, or when the book can't lay out in part.
    pub(super) fn preview_typography(&mut self, typography: TypographySettings) -> Option<u64> {
        if self.phase != Phase::Open || self.fixed || self.preview.unsupported || !self.laid_out() {
            return None;
        }
        self.next_preview += 1;
        let id = self.next_preview;
        let typography = typography.to_core();
        if self.preview.sent.is_none() && !self.preview.restoring {
            self.preview.sent = Some(id);
            self.send_preview(typography);
        } else {
            // The newest request replaces an older one still waiting.
            self.preview.waiting = Some((id, typography));
        }
        Some(id)
    }

    /// Ends a preview without saving, putting the reader back on the page and
    /// layout it had. Saving the settings instead relayouts at the anchor.
    pub(super) fn end_preview(&mut self) {
        if self.phase != Phase::Open || self.fixed {
            return;
        }
        let sent = self.preview.sent.take().is_some();
        self.preview.waiting = None;
        let active = std::mem::take(&mut self.preview.active);
        if self.preview.restoring {
            // The fallback's restore layout is already on its way.
            return;
        }
        if (sent || active) && self.laid_out() {
            self.relayout();
        }
    }

    /// The preview layout for tried text settings: the current page layout,
    /// theme and place, with only the typography unsaved.
    pub(super) fn send_preview(&mut self, typography: Typography) {
        self.send(Command::Layout {
            generation: self.cache.generation,
            typography,
            page: self.applied.page_layout.clone(),
            colors: theme_colors(self.applied.theme),
            position: self.anchor.clone(),
            pdf: None,
            preview: true,
            shaping: Some(self.language.shaping(TextShaping::default())),
            language: Some(self.language.resolve()),
            rtl: Some(self.book_rtl()),
        });
    }

    /// The book thread's answer to the sent request: only the newest request
    /// reaches Kotlin, and nothing of the preview enters the cache or moves
    /// the target.
    pub(super) fn receive_preview(&mut self, page: &Arc<Page>) {
        let Some(id) = self.preview.sent.take() else { return };
        self.preview.active = true;
        if let Some((next, typography)) = self.preview.waiting.take() {
            self.preview.sent = Some(next);
            self.send_preview(typography);
            return;
        }
        self.events.push(ReaderEvent::Preview {
            request_id: id,
            pixels: PagePixels { width: self.screen.width, height: self.screen.height, rgba: page.pixels.to_vec() },
        });
    }

    /// A preview that came back as a full layout. `crossed` says the preview
    /// crossed the two-page decision, which is not a fact about the book:
    /// only a book that can't lay out in part stops being previewed.
    pub(super) fn preview_fell_back(&mut self, crossed: bool) {
        self.preview.sent = None;
        self.preview.waiting = None;
        self.preview.active = false;
        if !crossed {
            self.preview.unsupported = true;
        }
        self.relayout();
        self.preview.restoring = true;
    }
}
