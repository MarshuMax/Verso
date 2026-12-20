//! The book thread's replies. One of an older generation is dropped, so what
//! reaches Kotlin always belongs to the layout announced last.

use std::sync::Arc;

use verso_core::document::Refused;
use verso_core::document::thread::{Page, Reply};
use verso_core::document::typography::Typography;
use verso_core::reader::hidden::{Laid, left_out};
use verso_core::reader::shows;

use super::types::{ContentsEntry, ReaderContents, ReaderEvent, ReaderFailure};
use super::{Phase, Session};

impl Session {
    /// Takes what the book thread, the position writer and the language
    /// detection have ready.
    pub(super) fn receive(&mut self) {
        for reply in self.thread.drain(self.lease) {
            // The engine's own failure (generation 0) can come while loading.
            let engine = matches!(reply, Reply::Error { generation: 0, .. });
            if self.phase == Phase::Open || self.phase == Phase::Loading && engine {
                self.reply(reply);
            }
        }
        if self.phase == Phase::Open {
            self.receive_annotations();
            self.receive_language();
            self.receive_saves();
        }
        if self.thread.is_gone() {
            self.lost();
        }
    }

    fn reply(&mut self, reply: Reply) {
        let current = self.cache.generation;
        match reply {
            Reply::Opened {
                generation,
                metadata,
                toc,
                page_map,
                pages,
                columns,
                current: page,
                part,
                lost,
                pdf,
                contents_pending,
                flows,
                starts,
                ..
            } if generation == current => {
                if lost {
                    log::warn!("the saved place isn't in {}: it opens at the start", self.book.id);
                }
                self.metadata = metadata;
                self.toc = toc;
                self.page_map = page_map;
                self.contents_pending = contents_pending;
                self.pages = pages.max(1);
                self.columns = columns;
                self.flows = flows;
                self.starts = starts;
                self.pdf = pdf;
                // The crop computed on the first open, or a corrected view.
                if let (Some(view), Some(writer)) = (&self.pdf, &self.writer)
                    && self.saved_pdf.as_ref() != Some(view)
                {
                    self.saved_pdf = Some(view.clone());
                    writer.save_pdf_view(view.clone());
                }
                self.rebuild_hidden();
                self.resolve_annotations();
                self.target = (page.min(self.pages - 1), part);
                self.announce_layout();
                self.announce_contents();
            }
            reply @ Reply::Resolved { generation, .. } if generation == current => {
                self.receive_resolved(reply);
            }
            Reply::Selection { request, result } => {
                if request.id & super::search::HIT_ID != 0 {
                    self.receive_search_hit(request, result);
                } else {
                    self.receive_selection(request, result);
                }
            }
            Reply::Opening { request, result } => {
                self.receive_opening(request, result);
            }
            Reply::Link { request, result } => self.receive_link(request, result),
            Reply::Image { request, result } => self.receive_image(request, result),
            Reply::Search { request, result } => self.receive_search(request, result),
            Reply::Contents { generation, toc } if generation == current => {
                self.toc = toc;
                self.contents_pending = false;
                self.announce_contents();
                self.recount();
            }
            Reply::TextMap { generation, map } if generation >= self.opened => {
                self.annotations.offsets = map.annotations.clone();
                self.text = Some(map);
                self.recount();
            }
            Reply::Page(page) if page.generation == current => {
                if !self.page_current(&page) {
                    // Drawn before the latest contrast or annotation paint:
                    // only the wanted page is asked for again.
                    self.cache.dropped(page.number, page.part);
                    if shows(&page, self.target.0, self.target.1) {
                        self.request_target();
                    }
                    return;
                }
                self.cache_page(&page);
                if shows(&page, self.target.0, self.target.1) {
                    self.announce(&page);
                } else if self.cache.get(page.number, page.part).is_some() {
                    let page = self.describe(&page);
                    self.events.push(ReaderEvent::NeighbourReady { page });
                }
            }
            Reply::Jumped { jump, page } if page.generation == current => {
                // Presented already, so only this reaches its places.
                let stayed = jump == self.jump
                    && self.shown.as_ref().is_some_and(|shown| {
                        (shown.generation, shown.number, shown.part) == (page.generation, page.number, page.part)
                    });
                if stayed {
                    self.settle_history();
                }
                if jump == self.jump {
                    self.jump = 0;
                    self.jump_destination = None;
                    self.target = (page.number, page.part);
                }
                if !self.page_current(&page) {
                    self.cache.dropped(page.number, page.part);
                    if shows(&page, self.target.0, self.target.1) {
                        self.request_target();
                    }
                    return;
                }
                self.cache_page(&page);
                if shows(&page, self.target.0, self.target.1) {
                    self.announce(&page);
                }
            }
            // Dropped for a newer turn or a jump: asked for again if it is
            // wanted now; otherwise the next prefetch does.
            Reply::PrefetchDropped { generation, number, part } if generation == current => {
                self.cache.dropped(number, part);
                if number == self.target.0 {
                    self.request_target();
                } else {
                    self.prefetch_settled();
                }
            }
            Reply::PageFailed { generation, number, part, message } if generation == current => {
                self.cache.dropped(number, part);
                log::error!("page {}: {message}", number + 1);
                // A failed prefetch must not abandon a turn under way.
                if number == self.target.0
                    && self.cache.resolve(number, part) == self.cache.resolve(number, self.target.1)
                {
                    if self.announced.is_none() {
                        return self.open_failed(ReaderFailure::Damaged, message);
                    }
                    self.target_announced();
                    self.events.push(ReaderEvent::PageFailed { page: number as u32, detail: message });
                }
            }
            Reply::Error { generation, message, refused, jump } if generation == 0 || generation == current => {
                log::error!("{message}");
                if self.announced.is_some() && !self.reopening && generation != 0 {
                    return self.failed(message, jump);
                }
                let reason = match refused {
                    Some(Refused::Drm) => ReaderFailure::Drm,
                    Some(Refused::Password) => ReaderFailure::Password,
                    Some(Refused::Changed) => ReaderFailure::LinkedChanged,
                    None if generation == 0 => ReaderFailure::Engine,
                    None => ReaderFailure::Damaged,
                };
                self.open_failed(reason, message);
            }
            _ => {}
        }
    }

    /// Whether the page was drawn with the settings and annotation paint applied now.
    fn page_current(&self, page: &Page) -> bool {
        let contrast_ok = self.fixed || page.contrast == Typography::CONTRAST.clamp(self.applied.typography.contrast);
        let paint_ok = self.annotations.service.is_none()
            || self.annotations.resolving
            || page.annotation_revision == self.annotations.painted;
        contrast_ok && paint_ok
    }

    /// Keeps a page drawn now, with a fresh paint revision.
    fn cache_page(&mut self, page: &Arc<Page>) {
        self.next_revision += 1;
        self.revisions.insert((page.generation, page.number, page.part), self.next_revision);
        self.cache.insert(page.clone(), self.target);
    }

    /// A layout or jump failed with a page already shown: reading goes on
    /// there, in whatever layout the engine has. A failed older jump leaves a
    /// newer jump, turn or layout alone.
    fn failed(&mut self, detail: String, jump: Option<u64>) {
        if let Some(jump) = jump {
            if jump != self.jump {
                self.events.push(ReaderEvent::Failed { detail });
                return;
            }
            self.jump = 0;
            self.jump_destination = None;
        } else {
            self.jump = 0;
            self.jump_destination = None;
            self.pending_jump = None;
            self.pending_page = None;
        }
        if std::mem::take(&mut self.laying_out) {
            // Its page numbers come with the new generation.
            self.announce_layout();
        }
        self.target_announced();
        // A jump that went nowhere leaves no way back to the page still shown.
        self.settle_history();
        self.events.push(ReaderEvent::Failed { detail });
        if self.cache.get(self.target.0, self.target.1).is_none() {
            self.request_target();
        }
    }

    fn announce_contents(&mut self) {
        let entries = self.toc.iter().map(|entry| ContentsEntry {
            title: entry.title.clone(),
            level: entry.level as u32,
            page: entry.page as u32,
            position: entry.position.0.clone(),
        });
        let contents = ReaderContents {
            generation: self.cache.generation,
            pending: self.contents_pending,
            entries: entries.collect(),
        };
        self.events.push(ReaderEvent::Contents { contents });
    }

    /// Works out again what progress leaves out; true when it changed.
    fn rebuild_hidden(&mut self) -> bool {
        let laid = Laid {
            toc: &self.toc,
            text: self.text.as_deref(),
            flows: &self.flows,
            starts: &self.starts,
            pages: self.pages,
            columns: self.columns as usize,
            fixed: self.fixed,
        };
        let (hidden, pruned) = left_out(self.hide_notes, &self.hidden_sections, &laid);
        if let Some(kept) = pruned {
            self.hidden_sections = kept;
            self.sections_pruned = true;
        }
        let changed = self.hidden != hidden;
        self.hidden = hidden;
        changed
    }

    /// The contents or text offsets arrived: with something left out, main
    /// progress changes for the page already shown, so its save is owed again.
    fn recount(&mut self) {
        let changed = self.rebuild_hidden();
        if changed || self.sections_pruned {
            self.save_pending |= self.shown.is_some();
        }
        if changed
            && !self.laying_out
            && let Some(page) = self.cache.get(self.target.0, self.target.1)
        {
            let page = self.describe(&page);
            self.events.push(ReaderEvent::Page { page });
        }
    }
}
