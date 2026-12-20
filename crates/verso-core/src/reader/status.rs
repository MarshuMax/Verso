//! The book's reading status as the reader changes it. A forward turn onto
//! the last main page (or a hidden page after it) finishes the book, as
//! does the end-of-book sheet; the session's first forward turn elsewhere
//! starts a re-read of a finished book or resumes a did-not-finish one;
//! *Undo* on the sheet unfinishes it. Jumps never change it, and the user
//! guide is never finished (`crate::guide`).
//!
//! A change waits for its page or sheet to reach the screen, like the
//! page's position: a sleep or close before then must not save "finished"
//! over a place the reader never saw. The reader notes it (`turned`,
//! `end_opened`) and takes it once presented (`presented`); each change
//! goes to the position writer.
use crate::document::thread::Page;
use crate::guide;
use crate::store::BookState;
use crate::store::position::Status;

/// A status change waiting for the screen.
#[derive(Clone, Copy, Debug, PartialEq)]
enum Waiting {
    /// The page being shown came by a forward turn.
    TurnedForward,
    /// The end sheet opened.
    End,
}

#[derive(Default)]
pub struct ReadStatus {
    finished: bool,
    rereading: bool,
    did_not_finish: bool,
    /// A forward turn was shown this session.
    turned_forward: bool,
    waiting: Option<Waiting>,
}
impl ReadStatus {
    /// The status this open loaded.
    pub fn opened(saved: &BookState) -> Self {
        Self {
            finished: saved.finished,
            rereading: saved.finished && saved.rereading,
            did_not_finish: saved.did_not_finish && !saved.finished,
            ..Self::default()
        }
    }
    pub fn finished(&self) -> bool {
        self.finished
    }
    pub fn rereading(&self) -> bool {
        self.rereading
    }
    /// A page is being shown, by a forward turn or not; it replaces a change
    /// still waiting.
    pub fn turned(&mut self, forward: bool) {
        self.waiting = forward.then_some(Waiting::TurnedForward);
    }
    /// The end sheet is opening.
    pub fn end_opened(&mut self) {
        self.waiting = Some(Waiting::End);
    }
    /// The change for what reached the screen: `shown` the page on it,
    /// `last_main` the last main page, `id` the book's, `now` Unix seconds.
    pub fn presented(&mut self, shown: Option<&Page>, last_main: usize, id: &str, now: u64) -> Option<Status> {
        match self.waiting.take()? {
            Waiting::TurnedForward => {
                let page = shown?;
                self.turned_forward_onto(page.number, page.part + 1 >= page.parts, last_main, id, now)
            }
            Waiting::End => self.mark_finished(id, now),
        }
    }
    /// A forward turn showed `page` (`last_part`: its last part). Onto the
    /// last part of the last main page, or a hidden page after it, it
    /// finishes the book; the session's first one elsewhere in a finished
    /// book starts a re-read, and in a did-not-finish book resumes it.
    pub fn turned_forward_onto(
        &mut self,
        page: usize,
        last_part: bool,
        last_main: usize,
        id: &str,
        now: u64,
    ) -> Option<Status> {
        let first = !std::mem::replace(&mut self.turned_forward, true);
        if page > last_main || page == last_main && last_part {
            self.mark_finished(id, now)
        } else if first && self.finished && !self.rereading {
            self.rereading = true;
            Some(Status::Rereading)
        } else if first && self.did_not_finish {
            self.did_not_finish = false;
            Some(Status::Resumed(now))
        } else {
            None
        }
    }
    /// Finishes the book, unless it already is (and isn't being re-read)
    /// or is the user guide.
    fn mark_finished(&mut self, id: &str, now: u64) -> Option<Status> {
        if self.finished && !self.rereading || guide::is(id) {
            return None;
        }
        self.finished = true;
        self.rereading = false;
        self.did_not_finish = false;
        Some(Status::Finished(now))
    }
    /// *Undo* on the end sheet: the book is unfinished.
    pub fn undo(&mut self, now: u64) -> Status {
        *self = Self { turned_forward: self.turned_forward, ..Self::default() };
        Status::Unfinished(now)
    }
    /// Sleep drops the end sheet, so its change goes too; a forward turn's
    /// stays and is sent when its page shows after wake.
    pub fn sleep(&mut self) {
        self.waiting.take_if(|w| *w == Waiting::End);
    }
    /// Close: nothing was presented, so nothing is sent; a reopen derives it
    /// again.
    pub fn close(&mut self) {
        self.waiting = None;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_pdf_is_finished_only_by_turning_onto_the_last_part_of_the_last_page() {
        let mut status = ReadStatus::default();
        assert_eq!(status.turned_forward_onto(4, false, 4, "book", 7), None);
        assert!(!status.finished());
        assert_eq!(status.turned_forward_onto(4, true, 4, "book", 7), Some(Status::Finished(7)));
        assert!(status.finished());
    }

    #[test]
    fn opening_or_cancelled_pages_keep_given_up_until_a_forward_page_is_presented() {
        let saved = BookState { did_not_finish: true, ..Default::default() };
        let mut status = ReadStatus::opened(&saved);
        status.turned(false);
        assert_eq!(status.presented(None, 5, "book", 10), None);
        status.turned(true);
        status.turned(false);
        assert_eq!(status.presented(None, 5, "book", 10), None);

        let page = Page {
            generation: 1,
            number: 0,
            part: 0,
            parts: 1,
            color: crate::gfx::ColorMode::Gray8,
            pixels: vec![0; 1].into(),
            position: crate::document::Position::default(),
            progress: 0,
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
        };
        status.turned(true);
        assert_eq!(status.presented(Some(&page), 5, "book", 20), Some(Status::Resumed(20)));
        assert_eq!(status.presented(Some(&page), 5, "book", 21), None);
    }
}
