//! Phone reading furniture over the core reader rules: stable book pages,
//! page numbering across labels, both progress fractions, ticks and time left.
//! The values are structured; Kotlin words, formats and lays them out.

use verso_core::document::thread::Page;
use verso_core::document::{GeneratedPages, PageNumbering, StablePages};
use verso_core::page_layout::PageNumbers;
use verso_core::reader::chrome::{chapter_progress, chapter_tick_points, time_left};
use verso_core::reader::hidden::PageNumber;
use verso_core::reader::{book_percent, chapter, chapter_title, main_progress, next_chapter};

use super::types::{ReaderChrome, ReaderEvent};
use super::{Phase, Session};

impl Session {
    /// The book's title as bars show it: metadata, else the file's title.
    pub(super) fn show_title(&self) -> String {
        let title = self.metadata.title.trim();
        if title.is_empty() { self.book.title() } else { title.to_owned() }
    }

    /// Latches this open's picture-book decision once the text map and page
    /// count are known: true means screen pages (no text or under 100 chars a
    /// screen page). A relayout keeps the decision.
    pub(super) fn latch_stable_screen(&mut self) {
        if self.stable_screen.is_some() || self.fixed {
            return;
        }
        let Some(text) = self.text.as_deref() else { return };
        if self.pages == 0 {
            return;
        }
        let pages = self.pages as u64 * u64::from(self.columns.max(1));
        self.stable_screen = Some(text.length == 0 || text.length / pages < 100);
    }

    /// Generated page mode inputs for this book: publisher list wins, then a
    /// PDF or a latched picture book uses screen pages; waiting until known.
    pub(super) fn stable_pages(&self) -> GeneratedPages {
        if self.fixed || !self.page_map.is_empty() {
            return GeneratedPages::Screen;
        }
        let Some(text) = self.text.as_deref() else { return GeneratedPages::Waiting };
        match self.stable_screen {
            None => GeneratedPages::Waiting,
            Some(true) => GeneratedPages::Screen,
            Some(false) => {
                GeneratedPages::Generated(StablePages { length: text.length, chars: self.applied.page_chars })
            }
        }
    }

    pub(super) fn page_numbering(&self) -> PageNumbering<'_> {
        PageNumbering {
            map: &self.page_map,
            mode: self.applied.page_numbers,
            hidden: &self.hidden,
            stable: self.stable_pages(),
        }
    }

    /// Text offset for a drawn page's generated label: the engine's offset,
    /// else the open's saved offset by position.
    pub(super) fn page_offset(&self, page: &Page) -> Option<u64> {
        page.offset.or_else(|| self.text.as_deref().and_then(|text| text.opened.get(&page.position.0).copied()))
    }

    /// Total in the selected numbering for Go-to validation and its label.
    /// Zero while generated pages wait or a publisher map has no numeric total.
    pub(super) fn numbered_pages(&self) -> u32 {
        if self.pages == 0 {
            return 0;
        }
        let screen_total = |s: &Self| s.hidden.main_total(s.pages).min(u32::MAX as usize) as u32;
        if self.applied.page_numbers == PageNumbers::Screen {
            return screen_total(self);
        }
        if !self.page_map.is_empty() {
            return self.page_map.total_label().and_then(|label| label.parse::<u32>().ok()).unwrap_or(0);
        }
        match self.stable_pages() {
            GeneratedPages::Screen => screen_total(self),
            GeneratedPages::Waiting => 0,
            GeneratedPages::Generated(stable) => stable.total().min(u64::from(u32::MAX)) as u32,
        }
    }

    /// Moves the target to the user's 1-based number in the active numbering.
    pub(super) fn go_to_numbered_page(&mut self, number: u32) -> bool {
        if !self.laid_out() || number == 0 {
            return false;
        }
        let total = self.numbered_pages();
        if total == 0 || number > total {
            return false;
        }
        let raw = self.raw_page_for_number(number);
        self.go_to(raw.min(self.pages.saturating_sub(1)), 0, false)
    }

    fn raw_page_for_number(&self, number: u32) -> usize {
        if self.applied.page_numbers == PageNumbers::Book && !self.page_map.is_empty() {
            if let Some(page) = self.page_map.screen_page_for_number(number) {
                return page;
            }
        } else if self.applied.page_numbers == PageNumbers::Book
            && let GeneratedPages::Generated(stable) = self.stable_pages()
        {
            // Generated pages divide the text, not the layout: land at the
            // start of that page's share of the text, mapped to main pages.
            let main_total = self.hidden.main_total(self.pages);
            let index = if stable.length == 0 || main_total == 0 {
                0
            } else {
                let offset = u128::from(number.saturating_sub(1)) * u128::from(stable.chars.max(1));
                let length = u128::from(stable.length);
                let scaled = offset * main_total as u128;
                // The first main page whose start reaches this generated
                // page's first character, clamped to the book.
                let index = scaled.div_ceil(length) as usize;
                index.min(main_total.saturating_sub(1))
            };
            return self.hidden.main_page(index.min(main_total.saturating_sub(1)), self.pages);
        }
        self.hidden.main_page((number - 1) as usize, self.pages)
    }

    /// Characters of main text left from `page` to the end of its chapter or
    /// the book; None until the text map has text.
    fn chars_left(&self, page: &Page, chapter_scope: bool) -> Option<u64> {
        let text = self.text.as_deref().filter(|text| text.length > 0)?;
        let hidden = &self.hidden;
        let main_len = hidden.main_length(text.length);
        let here = hidden.main_offset(self.page_offset(page)?);
        let end = if chapter_scope && let Some(next) = next_chapter(&self.toc, page.number) {
            self.toc[next..]
                .iter()
                .find_map(|entry| text.starts.get(&entry.position.0).copied())
                .map_or(main_len, |offset| hidden.main_offset(offset))
        } else {
            main_len
        };
        Some(end.saturating_sub(here))
    }

    /// The values for one page's header, footer, progress bar and time left.
    pub(super) fn build_chrome(&self, page: &Page) -> ReaderChrome {
        let title = self.show_title();
        let chapter_name =
            chapter_title(&self.toc, page.number).map(|name| name.into_owned()).unwrap_or_else(|| title.clone());
        let progress = main_progress(&self.hidden, self.text.as_deref(), page.progress, page.offset);
        let last_main = self.hidden.last_main_page(self.pages);
        let percent = book_percent(page.number, last_main, progress);
        let book_progress = if page.number >= last_main { 10_000 } else { progress.min(10_000) };
        let chapter_progress = chapter_progress(&self.toc, page.number, self.pages);
        let offset = self.page_offset(page);
        let (page_label, page_total_label) = {
            let numbering = self.page_numbering();
            let mut label = numbering.point_label(page.number, offset).unwrap_or_default();
            let total = numbering.position_label(page.number, offset, self.pages).unwrap_or_default();
            // On the book's last screen page the generated position label
            // reads its total before the last generated page starts; the
            // bare page number agrees with it.
            if numbering.uses_generated()
                && page.number + 1 >= self.pages
                && let GeneratedPages::Generated(stable) = self.stable_pages()
            {
                label = stable.total().to_string();
            }
            (label, total)
        };
        let chapter_start = chapter(&self.toc, page.number).map_or(0, |i| self.toc[i].page).min(self.pages);
        let chapter_end = next_chapter(&self.toc, page.number)
            .map_or(self.pages, |i| self.toc[i].page)
            .clamp(chapter_start, self.pages);
        let after = (page.number + 1).min(self.pages);
        let pages_left_chapter =
            self.hidden.main_before(chapter_end).saturating_sub(self.hidden.main_before(after)) as u32;
        let pages_left_book = self.hidden.main_before(self.pages).saturating_sub(self.hidden.main_before(after)) as u32;
        let speed = self.speed.value();
        let chapter_minutes = time_left(self.chars_left(page, true), pages_left_chapter as usize, speed).minutes;
        let book_minutes = time_left(self.chars_left(page, false), pages_left_book as usize, speed).minutes;
        let (chapter_page, chapter_pages) = match self.hidden.page_number(page.number) {
            PageNumber::Main(_) => {
                let count =
                    self.hidden.main_before(chapter_end).saturating_sub(self.hidden.main_before(chapter_start)).max(1);
                let here = self
                    .hidden
                    .main_before(page.number)
                    .saturating_sub(self.hidden.main_before(chapter_start.min(page.number)));
                ((here + 1).min(count) as u32, count as u32)
            }
            PageNumber::Hidden { index, run } => (index as u32, run as u32),
        };
        let ticks = chapter_tick_points(&self.toc, self.text.as_deref(), &self.hidden, self.pages);
        ReaderChrome {
            generation: self.cache.generation,
            title,
            authors: self.metadata.authors.clone(),
            chapter: chapter_name,
            page: page.number as u32,
            pages: self.pages as u32,
            page_label,
            page_total_label,
            chapter_page,
            chapter_pages,
            pages_left_chapter,
            pages_left_book,
            chapter_minutes,
            book_minutes,
            percent,
            book_progress,
            chapter_progress,
            ticks,
        }
    }

    pub(super) fn emit_chrome_for(&mut self, page: &Page) {
        let chrome = self.build_chrome(page);
        self.events.push(ReaderEvent::Chrome { chrome });
    }

    /// Announces the current target page's furniture, when one is loaded.
    pub(super) fn emit_chrome(&mut self) {
        if self.phase != Phase::Open {
            return;
        }
        let page = self
            .cache
            .get(self.target.0, self.target.1)
            .or_else(|| self.shown.clone().filter(|page| page.generation == self.cache.generation));
        if let Some(page) = page {
            self.emit_chrome_for(&page);
        }
    }

    /// Page numbering or settings that label pages changed without moving
    /// text: announce new layout totals, Contents labels, page label, chrome
    /// and search labels. During a layout, wait for its first page.
    pub(super) fn announce_numbering(&mut self) {
        if self.phase != Phase::Open || self.laying_out || self.pages == 0 {
            if self.phase == Phase::Open && self.laying_out {
                self.numbering_pending = true;
            }
            return;
        }
        self.numbering_pending = false;
        self.announce_layout();
        self.announce_contents();
        if let Some(page) = self.cache.get(self.target.0, self.target.1) {
            let described = self.describe(&page);
            self.events.push(ReaderEvent::Page { page: described });
            self.emit_chrome_for(&page);
        }
        self.refresh_search_labels();
    }
}
