//! Links, footnotes and the way back: hit-testing a tapped page pixel,
//! classifying the book thread's answer, and the back origin a jump leaves.
//! Like the Kindle's back pill, a jump keeps the first departure place across
//! further jumps until the reader turns or returns.

use verso_core::document::thread::LinkRequest;
use verso_core::document::{Link, Position};
use verso_core::geom::{Point, Rect};

use super::types::{ReaderEvent, ReaderFootnote, ReaderTap};
use super::{Phase, Session};

/// Where a jump left, stable across relayouts as a text position.
#[derive(Clone, Debug)]
pub(super) struct BackOrigin {
    pub(super) position: Position,
}

#[derive(Default)]
pub(super) struct LinkState {
    pending: Option<LinkRequest>,
    next_id: u64,
    back: Option<BackOrigin>,
}

impl Session {
    /// Decides what a tap on page pixel `(x, y)` does, in the reader's
    /// order: a highlight opens its menu first, then a link is followed,
    /// otherwise the tap belongs to the page's zones.
    pub(super) fn tap(&mut self, x: i32, y: i32) -> ReaderTap {
        if self.phase != Phase::Open || self.laying_out || self.selection.active() {
            return ReaderTap::None;
        }
        if let Some(id) = self.annotation_at(x, y) {
            return ReaderTap::Highlight { id };
        }
        if self.tap_link(x, y) { ReaderTap::Link } else { ReaderTap::None }
    }

    /// Follows the link under page pixel `(x, y)` on the displayed page: the
    /// nearest link within a 2 mm slop. False when there is none (the tap is
    /// the reader's to handle).
    pub(super) fn tap_link(&mut self, x: i32, y: i32) -> bool {
        if self.phase != Phase::Open || self.laying_out || self.selection.active() {
            return false;
        }
        let Some(page) = self.shown.as_ref().filter(|page| page.generation == self.cache.generation) else {
            return false;
        };
        let p = Point::new(x, y);
        let distance = |r: &Rect| {
            let dx = i64::from((r.x - p.x).max(p.x - (r.right() - 1)).max(0));
            let dy = i64::from((r.y - p.y).max(p.y - (r.bottom() - 1)).max(0));
            dx * dx + dy * dy
        };
        let slop = i64::from(((self.screen.dpi as f32 * 2.0 / 25.4).round() as i32).max(1));
        let Some(&link) =
            page.links.iter().filter(|l| distance(&l.rect) <= slop * slop).min_by_key(|l| distance(&l.rect))
        else {
            return false;
        };
        let (generation, number) = (page.generation, page.number);
        self.links.next_id += 1;
        let request = LinkRequest { generation, page: number, link: link.id, id: self.links.next_id };
        self.links.pending = Some(request);
        self.send(verso_core::document::thread::Command::Link(request));
        true
    }

    /// The book thread's answer to a link tap, dropped when another request
    /// superseded it or its page/layout is no longer shown.
    pub(super) fn receive_link(&mut self, request: LinkRequest, result: Result<Option<Link>, String>) {
        if self.links.pending.take_if(|pending| *pending == request).is_none() {
            return;
        }
        if self.phase != Phase::Open || self.laying_out {
            return;
        }
        let shown = self.shown.as_ref().is_some_and(|page| {
            page.generation == request.generation
                && page.number == request.page
                && page.generation == self.cache.generation
        });
        if !shown || self.selection.active() {
            return;
        }
        match result {
            Ok(Some(Link { target, note: Some(note), .. })) => {
                let paragraphs = verso_core::dictionary::html_blocks(&note.html)
                    .into_iter()
                    .filter(|block| !block.text.trim().is_empty())
                    .map(|block| block.text)
                    .collect();
                let footnote = ReaderFootnote { label: note.label, paragraphs, target_position: target.0 };
                self.events.push(ReaderEvent::Footnote { footnote });
            }
            Ok(Some(Link { external: Some(url), .. })) => match openable_url(&url) {
                Some(url) => self.events.push(ReaderEvent::ExternalLink { url: url.to_owned() }),
                None => log::info!("link: ignoring an external link with an unsupported scheme"),
            },
            Ok(Some(link)) => {
                let position = link.target.0.clone();
                self.jump_away(link.target);
                self.events.push(ReaderEvent::LinkJump { position });
            }
            Ok(None) => {}
            Err(message) => log::warn!("link: {message}"),
        }
    }

    /// Drops a link request in flight when the page or layout changes.
    pub(super) fn cancel_pending_link(&mut self) {
        self.links.pending = None;
    }

    /// Where the displayed page is, for a jump's way back.
    fn here(&self) -> Option<BackOrigin> {
        self.shown.as_ref().map(|page| BackOrigin { position: page.position.clone() })
    }

    /// Jumps to `position`, keeping the first place a jump left as the way back.
    pub(super) fn jump_away(&mut self, position: Position) {
        let had_back = self.links.back.is_some();
        let origin = self.links.back.take().or_else(|| self.here());
        self.jump_to(position);
        self.links.back = origin;
        if !had_back && self.links.back.is_some() {
            self.events.push(ReaderEvent::Back { can_go_back: true });
        }
    }

    /// A turn, go-to or other direct move drops the way back.
    pub(super) fn clear_back(&mut self) {
        if self.links.back.take().is_some() {
            self.events.push(ReaderEvent::Back { can_go_back: false });
        }
    }

    pub(super) fn can_go_back_state(&self) -> bool {
        self.phase == Phase::Open && self.links.back.is_some()
    }

    /// Returns to where the last jump left. False when there is nowhere to go.
    pub(super) fn go_back(&mut self) -> bool {
        if self.phase != Phase::Open {
            return false;
        }
        let Some(origin) = self.links.back.take() else {
            return false;
        };
        self.events.push(ReaderEvent::Back { can_go_back: false });
        self.jump_to(origin.position);
        true
    }
}

/// The longest external URL the phone is asked to open.
const MAX_URL_BYTES: usize = 2048;

/// Unicode general category Cf (format characters): bidi overrides and
/// isolates, zero-width marks and the like, which can disguise where a link
/// goes. Std has no category lookup, so the ranges are listed.
fn is_format_char(c: char) -> bool {
    matches!(
        c,
        '\u{AD}'
            | '\u{600}'..='\u{605}'
            | '\u{61C}'
            | '\u{6DD}'
            | '\u{70F}'
            | '\u{890}'..='\u{891}'
            | '\u{8E2}'
            | '\u{180E}'
            | '\u{200B}'..='\u{200F}'
            | '\u{202A}'..='\u{202E}'
            | '\u{2060}'..='\u{2064}'
            | '\u{2066}'..='\u{206F}'
            | '\u{FEFF}'
            | '\u{FFF9}'..='\u{FFFB}'
            | '\u{110BD}'
            | '\u{110CD}'
            | '\u{13430}'..='\u{1343F}'
            | '\u{1BCA0}'..='\u{1BCA3}'
            | '\u{1D173}'..='\u{1D17A}'
            | '\u{E0001}'
            | '\u{E0020}'..='\u{E007F}'
    )
}

/// The URL to open for a link that leaves the book, or None when its scheme
/// isn't one the phone opens. A book is untrusted input and a platform
/// intent can launch any app that claims a scheme, so only web and mail
/// links leave Verso.
pub(super) fn openable_url(url: &str) -> Option<&str> {
    let url = url.trim();
    if url.len() > MAX_URL_BYTES || url.chars().any(|c| c.is_control() || is_format_char(c)) {
        return None;
    }
    let (scheme, rest) = url.split_once(':')?;
    if scheme.eq_ignore_ascii_case("http") || scheme.eq_ignore_ascii_case("https") {
        (rest.starts_with("//") && rest.len() > 2 && !rest.chars().any(char::is_whitespace)).then_some(url)
    } else if scheme.eq_ignore_ascii_case("mailto") {
        (!rest.is_empty() && !rest.chars().any(char::is_whitespace)).then_some(url)
    } else {
        None
    }
}
