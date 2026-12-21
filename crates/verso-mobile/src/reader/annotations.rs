//! Highlights, notes, bookmarks and Markdown export for the phone reader, over
//! `verso_core::reader::annotations::Annotations` and `verso-annotations`.

use std::collections::HashMap;

use verso_core::annotations::mark::Mark;
use verso_core::annotations::{Kind, NOTE_LIMIT, created_local};
use verso_core::document::thread::{OpeningRequest, Page, Reply};
use verso_core::document::{Opening, Position, Selection, TextRange};
use verso_core::reader::annotations::{Notice, Toggle};
use verso_core::reader::chapter_title;
use verso_core::sync::service::Job as SyncJob;

use super::types::{AnnotationItem, AnnotationsSnapshot, BookmarkToggle, HighlightColor, HighlightStyle, ReaderEvent};
use super::{Phase, Session};

/// Local wall-clock time to the minute; the core's Markdown export keeps seconds.
pub(super) fn created_minute(created: &str) -> String {
    let local = created_local(created);
    let bytes = local.as_bytes();
    let shaped = local.is_ascii()
        && bytes.len() == 19
        && bytes[4] == b'-'
        && bytes[7] == b'-'
        && bytes[10] == b' '
        && bytes[13] == b':'
        && bytes[16] == b':';
    if shaped { local[..16].to_owned() } else { local }
}

fn clean_note(text: Option<&str>) -> Option<String> {
    let mut note = verso_core::annotations::clean_note(text?)?;
    if let Some((byte_idx, _)) = note.char_indices().nth(NOTE_LIMIT) {
        note.truncate(byte_idx);
        note = note.trim_end().to_owned();
    }
    (!note.is_empty()).then_some(note)
}

impl Session {
    /// Current highlights and bookmarks in reading order (unresolved last).
    pub(super) fn annotations_snapshot(&self) -> AnnotationsSnapshot {
        let mut resolved_pages: HashMap<usize, (Option<u32>, Option<u32>)> = HashMap::new();
        let mut bookmarked_pages = Vec::new();
        let resolving = self.annotations.resolving || self.laying_out;
        if !resolving {
            for entry in &self.annotations.resolved {
                let page = entry.page.map(|p| p as u32);
                let last = entry.page.map(|_| entry.last as u32);
                resolved_pages.insert(entry.index, (page, last));
                if let Some(p) = page
                    && self.annotations.collection.records.get(entry.index).is_some_and(|a| a.kind == Kind::Bookmark)
                {
                    bookmarked_pages.push(p);
                }
            }
        }
        bookmarked_pages.sort_unstable();
        bookmarked_pages.dedup();

        let items = self
            .annotations
            .ordered()
            .into_iter()
            .filter_map(|i| {
                let a = self.annotations.collection.records.get(i)?;
                let (page, last_page) = resolved_pages.get(&i).copied().unwrap_or((None, None));
                Some(AnnotationItem {
                    id: a.id.clone(),
                    kind: a.kind.into(),
                    style: a.style.into(),
                    color: a.color.into(),
                    quotation: a.quotation.clone(),
                    note: a.note.clone(),
                    chapter: a.chapter.clone(),
                    created: created_minute(&a.created),
                    page,
                    last_page,
                    start_position: a.range.start.0.clone(),
                    end_position: a.range.end.0.clone(),
                })
            })
            .collect();

        AnnotationsSnapshot {
            generation: self.cache.generation,
            ready: self.annotations.ready,
            resolving,
            items,
            bookmarked_pages,
            can_export: self.annotations.can_export(),
        }
    }

    pub(super) fn emit_annotations(&mut self) {
        let annotations = self.annotations_snapshot();
        self.events.push(ReaderEvent::Annotations { annotations });
    }

    pub(super) fn resolve_annotations(&mut self) {
        let generation = self.cache.generation;
        self.thread.with_worker(|worker| self.annotations.resolve(generation, worker));
    }

    /// Drains replies from `verso-annotations`, notifies sync after durable
    /// saves (`Job::Annotated`), and emits events for load/save/export.
    pub(super) fn receive_annotations(&mut self) {
        let was_ready = self.annotations.ready;
        let before_selection = self.selection_snapshot();
        let generation = self.cache.generation;
        let Some(notices) = self.thread.with_worker(|worker| self.annotations.drain(generation, worker)) else {
            return;
        };
        if std::mem::take(&mut self.annotations.saved) {
            self.store.sync().send(SyncJob::Annotated { book: self.book.id.clone() });
            self.events.push(ReaderEvent::AnnotationsSaved);
        }
        for notice in notices {
            match notice {
                Notice::LoadFailed(detail) => self.events.push(ReaderEvent::AnnotationsLoadFailed { detail }),
                Notice::SaveFailed(detail) => self.events.push(ReaderEvent::AnnotationsSaveFailed { detail }),
                Notice::BookmarkFailed(detail) => self.events.push(ReaderEvent::BookmarkFailed { detail }),
                Notice::Saved | Notice::SavedAfterRetry | Notice::Edit(_) => {}
            }
        }
        if let Some(result) = self.annotations.export_result.take() {
            match result {
                Ok(path) => {
                    self.events.push(ReaderEvent::AnnotationsExported { path: path.display().to_string() });
                }
                Err(detail) => self.events.push(ReaderEvent::AnnotationsExportFailed { detail }),
            }
        }
        if !was_ready && self.annotations.ready {
            self.emit_annotations();
        }
        if self.selection_snapshot() != before_selection {
            self.emit_selection();
        }
    }

    /// Applies `Reply::Resolved` from the book thread: evicts cached pages
    /// whose highlight paint changed and requests the target / neighbours again.
    pub(super) fn receive_resolved(&mut self, reply: Reply) {
        let Reply::Resolved { generation, preview, revision, .. } = &reply else { return };
        if *generation != self.cache.generation || *preview || *revision != self.annotations.revision {
            return;
        }
        if !self.annotations.receive(reply) {
            return;
        }
        let _ = std::mem::take(&mut self.annotations.removed);
        let annotations = &self.annotations;
        let stale = |p: &Page| {
            p.annotation_revision != annotations.painted
                && (!p.annotations.is_empty() || !p.painted.is_empty() || annotations.highlighted(p.number))
        };
        self.cache.evict(stale);
        if !self.laying_out && self.pages > 0 {
            if self.cache.get(self.target.0, self.target.1).is_none() {
                self.request_target();
            } else {
                self.prefetch_settled();
            }
        }
        self.emit_annotations();
    }

    /// Applies `Reply::Opening` from the book thread for a pending bookmark toggle.
    pub(super) fn receive_opening(&mut self, request: OpeningRequest, result: Result<Opening, String>) {
        let before = self.annotations.collection.records.len();
        let chapter = chapter_title(&self.toc, request.page).unwrap_or_default().into_owned();
        if let Some(Notice::BookmarkFailed(detail)) =
            self.annotations.receive_opening(request, result, self.cache.generation, chapter)
        {
            self.events.push(ReaderEvent::BookmarkFailed { detail });
        }
        if self.annotations.collection.records.len() != before {
            self.emit_annotations();
        }
    }

    /// Creates and saves a highlight from a resolved `Selection` (used directly
    /// by selection-with-handles and by `add_highlight`). Returns the new
    /// record's id, or `None` when annotations aren't ready to save.
    pub(super) fn create_highlight_from_selection(
        &mut self,
        selection: &Selection,
        style: HighlightStyle,
        color: HighlightColor,
        note: Option<String>,
    ) -> Option<String> {
        if self.phase != Phase::Open || !self.annotations.can_save() {
            return None;
        }
        let chapter = chapter_title(&self.toc, selection.start_page).unwrap_or_default().into_owned();
        let mark = Mark { style: style.into(), color: color.into() };
        let mut annotation = self.annotations.draft(selection, mark, chapter)?;
        annotation.note = clean_note(note.as_deref());
        let id = annotation.id.clone();
        let start = annotation.range.start.0.clone();
        self.annotations.add(annotation).ok()?;
        if let Some(offset) = selection.offset {
            self.annotations.offsets.insert(start, offset);
        }
        self.resolve_annotations();
        self.emit_annotations();
        Some(id)
    }

    /// Creates a highlight from explicit start/end positions and quotation.
    #[allow(clippy::too_many_arguments)]
    pub(super) fn add_highlight(
        &mut self,
        start_position: String,
        end_position: String,
        quotation: String,
        start_page: u32,
        style: HighlightStyle,
        color: HighlightColor,
        note: Option<String>,
    ) -> Option<String> {
        if start_position.is_empty() || end_position.is_empty() {
            return None;
        }
        let selection = Selection {
            range: TextRange { start: Position(start_position), end: Position(end_position) },
            text: quotation,
            rects: Vec::new(),
            start_page: start_page as usize,
            end_page: start_page as usize,
            start_visible: true,
            end_visible: true,
            start_rtl: false,
            end_rtl: false,
            context: None,
            offset: None,
        };
        self.create_highlight_from_selection(&selection, style, color, note)
    }

    /// Replaces the note on annotation `id` (`None` or blank removes the note).
    /// Returns the replacement record's id (or `id` if unchanged), or `None`
    /// when not ready or `id` is missing.
    pub(super) fn set_annotation_note(&mut self, id: &str, note: Option<String>) -> Option<String> {
        if self.phase != Phase::Open {
            return None;
        }
        let index = self.annotations.adjust_index(id)?;
        let note = clean_note(note.as_deref());
        match self.annotations.set_note(index, note) {
            Ok(true) => {
                let new_id = self.annotations.collection.records.get(index)?.id.clone();
                self.emit_annotations();
                Some(new_id)
            }
            Ok(false) => Some(id.to_owned()),
            Err(_) => None,
        }
    }

    /// Replaces the style and colour on highlight `id`, repainting its pages.
    /// Returns the replacement record's id (or `id` if unchanged), or `None`
    /// when not ready or `id` is missing / not a highlight.
    pub(super) fn set_highlight_style(
        &mut self,
        id: &str,
        style: HighlightStyle,
        color: HighlightColor,
    ) -> Option<String> {
        if self.phase != Phase::Open {
            return None;
        }
        let index = self.annotations.adjust_index(id)?;
        let generation = self.cache.generation;
        let result = self
            .thread
            .with_worker(|worker| self.annotations.set_style(index, style.into(), color.into(), generation, worker));
        match result {
            Ok(true) => {
                let new_id = self.annotations.collection.records.get(index)?.id.clone();
                self.emit_annotations();
                Some(new_id)
            }
            Ok(false) => Some(id.to_owned()),
            Err(_) => None,
        }
    }

    /// Removes annotation `id` (highlight or bookmark) and saves.
    pub(super) fn delete_annotation(&mut self, id: &str) -> bool {
        if self.phase != Phase::Open || !self.annotations.can_save() {
            return false;
        }
        let Some(index) = self.annotations.adjust_index(id) else {
            return false;
        };
        let generation = self.cache.generation;
        let removed = self.thread.with_worker(|worker| self.annotations.remove(index, generation, worker));
        if removed {
            self.emit_annotations();
        }
        removed
    }

    /// Toggles the page bookmark on `page` (or the current page when `None`).
    pub(super) fn toggle_bookmark(&mut self, page: Option<u32>, confirmed: bool) -> BookmarkToggle {
        if self.phase != Phase::Open || self.laying_out || self.pages == 0 {
            return BookmarkToggle::NotReady;
        }
        let current = self.cache.generation;
        let page = match page {
            Some(p) if (p as usize) < self.pages => p as usize,
            Some(_) => return BookmarkToggle::NotReady,
            None => {
                if let Some(shown) = self.shown.as_ref().filter(|p| p.generation == current) {
                    shown.number
                } else if let Some((_, p, _)) = self.announced.filter(|(g, ..)| *g == current) {
                    p
                } else {
                    return BookmarkToggle::NotReady;
                }
            }
        };
        let result =
            self.thread.with_worker(|worker| self.annotations.toggle_bookmark(current, page, confirmed, worker));
        match result {
            Ok(Toggle::Requested) => BookmarkToggle::Requested,
            Ok(Toggle::Removed) => {
                self.emit_annotations();
                BookmarkToggle::Removed
            }
            Ok(Toggle::Confirm) => BookmarkToggle::ConfirmNote,
            Err(_) => BookmarkToggle::NotReady,
        }
    }

    /// Book title and author for Markdown export: library metadata, then the
    /// opened document's, then the file name.
    fn export_names(&self) -> (String, String) {
        let book = self.annotations.service.as_ref().map(|w| &w.book);
        let pick = |a: Option<&String>, b: &String| a.filter(|s| !s.trim().is_empty()).unwrap_or(b).clone();
        let mut title = pick(book.map(|b| &b.metadata.title), &self.metadata.title);
        if title.trim().is_empty() {
            title = book.and_then(|b| b.path.file_stem()).map(|s| s.to_string_lossy().into_owned()).unwrap_or_default();
        }
        (title, pick(book.map(|b| &b.metadata.authors), &self.metadata.authors))
    }

    /// Writes the book's annotations as Markdown on the annotations I/O thread.
    pub(super) fn export_annotations(&mut self) -> bool {
        if self.phase != Phase::Open {
            return false;
        }
        let (title, author) = self.export_names();
        self.annotations.export(title, author, self.pages, &self.page_map)
    }

    /// Retries a failed annotation save.
    pub(super) fn retry_annotation_save(&mut self) -> bool {
        if self.phase != Phase::Open
            || !self.annotations.ready
            || self.annotations.save_error.is_none()
            || self.annotations.pending
        {
            return false;
        }
        self.annotations.save();
        true
    }
}
