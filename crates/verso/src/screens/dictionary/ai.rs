//! The AI tab for one word/passage explanation or a spoiler-free book recap,
//! plus Markdown-to-`StyledBlock` rendering for crisp e-ink display.
use pulldown_cmark::{Event, HeadingLevel, Options, Parser, Tag, TagEnd};

use super::{
    content::plain,
    tabs::{Languages, Slot, error_message, message},
};
use crate::{
    document::RecapExcerpt,
    gfx::{SpanStyle, StyledBlock, StyledParagraph, StyledSpan, TextStyle, Weight},
    i18n::L10n,
    online::{
        Answer, Error, Reply, Request, Worker,
        ai::{AiReply, ExplainInput, RecapInput, check_explain, check_recap, reply_language_for_locale},
    },
    ui::theme::{INK2, LINE, Theme},
};

/// State of an AI Recap request (extracting prior context on the document
/// worker before calling the AI endpoint).
#[derive(Clone, Debug, Default, PartialEq, Eq)]
pub enum RecapPhase {
    #[default]
    None,
    /// Waiting for `Reply::RecapContext` from the book thread.
    Extracting,
    /// Reader is at the start of the book with no prior text to summarize.
    AtStart,
    /// Extracted prior text strictly before the current reading position.
    Ready(RecapExcerpt),
    /// Context extraction on the book thread failed.
    Failed(String),
}

#[derive(Default)]
pub struct Ai {
    slot: Slot<AiReply>,
    recap: RecapPhase,
}

impl Ai {
    pub fn is_unasked(&self) -> bool {
        matches!(self.slot, Slot::Unasked) && matches!(self.recap, RecapPhase::None)
    }

    pub fn is_recap(&self) -> bool {
        !matches!(self.recap, RecapPhase::None)
    }

    pub fn waiting(&self) -> bool {
        self.slot.waiting() || matches!(self.recap, RecapPhase::Extracting)
    }

    /// Starts a spoiler-free recap in `Extracting` state, or fails immediately
    /// without waking Wi-Fi if AI is not configured.
    pub fn begin_recap(&mut self, languages: &Languages) -> bool {
        self.slot = Slot::Unasked;
        if let Err(e) = check_recap(&languages.ai) {
            self.recap = RecapPhase::None;
            self.slot = Slot::Done(Err(e));
            return false;
        }
        self.recap = RecapPhase::Extracting;
        true
    }

    /// Receives the anti-spoiler excerpt from the book thread and immediately
    /// dispatches the AI Recap request when prior text exists.
    pub fn deliver_recap(
        &mut self,
        result: Result<RecapExcerpt, String>,
        worker: &Worker,
        languages: &Languages,
        l10n: L10n,
    ) {
        match result {
            Ok(excerpt) if excerpt.text_before.trim().is_empty() => {
                self.recap = RecapPhase::AtStart;
                self.slot = Slot::Unasked;
            }
            Ok(excerpt) => {
                self.recap = RecapPhase::Ready(excerpt);
                self.ask_recap(worker, languages, l10n);
            }
            Err(msg) => {
                self.recap = RecapPhase::Failed(msg);
                self.slot = Slot::Unasked;
            }
        }
    }

    /// Sends an AI Recap request using the already-extracted anti-spoiler excerpt.
    pub fn ask_recap(&mut self, worker: &Worker, languages: &Languages, l10n: L10n) {
        if !matches!(self.slot, Slot::Unasked) {
            return;
        }
        let RecapPhase::Ready(excerpt) = &self.recap else { return };
        self.slot = match check_recap(&languages.ai) {
            Ok(()) => {
                let input = RecapInput {
                    book_fingerprint: languages.book_fingerprint.clone(),
                    book_title: languages.book_title.clone(),
                    book_author: languages.book_author.clone(),
                    chapter_title: excerpt.current_chapter.clone(),
                    prior_chapters: excerpt.prior_chapters.clone(),
                    excerpt_before: excerpt.text_before.clone(),
                    reply_language: reply_language_for_locale(l10n.code()).to_owned(),
                };
                Slot::Waiting(worker.request(Request::AiRecap { config: languages.ai.clone(), input }))
            }
            Err(e) => Slot::Done(Err(e)),
        };
    }

    /// Asks for a contextual explanation of `text` unless already asked.
    pub fn ask_explain(&mut self, worker: &Worker, languages: &Languages, text: &str, l10n: L10n) {
        if !matches!(self.slot, Slot::Unasked) || !matches!(self.recap, RecapPhase::None) {
            return;
        }
        self.slot = match check_explain(&languages.ai, text) {
            Ok(()) => {
                let input = ExplainInput {
                    selection: text.into(),
                    surrounding: languages.surrounding.clone(),
                    book_title: languages.book_title.clone(),
                    book_author: languages.book_author.clone(),
                    reply_language: reply_language_for_locale(l10n.code()).to_owned(),
                };
                Slot::Waiting(worker.request(Request::AiExplain { config: languages.ai.clone(), input }))
            }
            Err(e) => Slot::Done(Err(e)),
        };
    }

    /// Takes in a reply from `online::Worker`; false when it isn't waited for.
    pub fn receive(&mut self, reply: Reply) -> bool {
        if !self.slot.waits_for(reply.id) {
            return false;
        }
        self.slot = Slot::Done(match reply.result {
            Ok(Answer::Ai(answer)) => Ok(answer),
            Ok(_) => Err(Error::Unreadable),
            Err(e) => Err(e),
        });
        true
    }

    pub fn error(&self) -> Option<&Error> {
        self.slot.error()
    }

    pub fn retry(&mut self) {
        if self.slot.error().is_some() {
            self.slot = Slot::Unasked;
        }
    }

    pub fn finished(self) -> Self {
        Self { slot: self.slot.finished(), recap: self.recap }
    }

    /// What shows in the card body for the AI tab or Recap view.
    pub fn content(&self, t: &Theme, l10n: L10n) -> Vec<StyledBlock> {
        let line = |s: String| vec![plain(s, t.body, true)];
        match &self.recap {
            RecapPhase::Extracting => return line(l10n.t("lookup-ai-recap-extracting").into_owned()),
            RecapPhase::AtStart => {
                return message(&l10n.t("lookup-ai-recap-empty-title"), &l10n.t("lookup-ai-recap-empty-body"), t);
            }
            RecapPhase::Failed(err) => {
                return message(&l10n.t("lookup-ai-recap-failed-title"), err, t);
            }
            RecapPhase::None | RecapPhase::Ready(_) => {}
        }
        match &self.slot {
            Slot::Unasked => line(l10n.t("lookup-ai-unasked").into_owned()),
            Slot::Waiting(_) => {
                let key = if matches!(self.recap, RecapPhase::Ready(_)) {
                    "lookup-ai-recap-waiting"
                } else {
                    "lookup-ai-waiting"
                };
                line(l10n.t(key).into_owned())
            }
            Slot::Done(Ok(reply)) => ai_reply_blocks(reply, t, l10n),
            Slot::Done(Err(e)) => ai_error_message(e, t, l10n),
        }
    }
}

fn ai_error_message(error: &Error, t: &Theme, l10n: L10n) -> Vec<StyledBlock> {
    let service = l10n.t("lookup-tab-ai");
    match error {
        Error::NotConfigured => {
            message(&l10n.t("online-err-title-not-configured"), &l10n.t("online-err-not-configured"), t)
        }
        Error::Unauthorized => message(
            &crate::screens::format::online_error_title(error, &service, l10n),
            &l10n.t("lookup-ai-err-unauthorized"),
            t,
        ),
        Error::QuotaExceeded => message(
            &crate::screens::format::online_error_title(error, &service, l10n),
            &l10n.t("lookup-ai-err-quota"),
            t,
        ),
        Error::TextTooLong => message(&l10n.t("lookup-ai-err-too-long-title"), &l10n.t("online-err-text-too-long"), t),
        _ => error_message(error, &service, t, l10n),
    }
}

fn ai_reply_blocks(reply: &AiReply, t: &Theme, l10n: L10n) -> Vec<StyledBlock> {
    let mut blocks = markdown_blocks(&reply.text, t);
    let space = t.dictionary_body.line_height() / 2.0;
    blocks.push(StyledBlock::Rule { space, thickness: t.hairline, gray: LINE });
    let footer = if reply.model.is_empty() {
        l10n.t("lookup-tab-ai").into_owned()
    } else {
        format!("{} · {}", l10n.t("lookup-tab-ai"), reply.model)
    };
    blocks.push(plain(footer, t.small.gray(INK2), true));
    blocks
}

#[derive(Clone, Copy)]
enum ListKind {
    Unordered,
    Ordered(u64),
}

struct DraftParagraph {
    text: String,
    spans: Vec<StyledSpan>,
    base: TextStyle,
    indent: f32,
    keep: bool,
    bullet: bool,
}

impl DraftParagraph {
    fn new(base: TextStyle, indent: f32, keep: bool, bullet: bool) -> Self {
        Self { text: String::new(), spans: Vec::new(), base, indent, keep, bullet }
    }

    fn push(&mut self, fragment: &str, style: SpanStyle) {
        if fragment.is_empty() {
            return;
        }
        let start = self.text.len();
        self.text.push_str(fragment);
        let end = self.text.len();
        if style != SpanStyle::default() {
            if let Some(last) = self.spans.last_mut()
                && last.bytes.end == start
                && last.style == style
            {
                last.bytes.end = end;
            } else {
                self.spans.push(StyledSpan { bytes: start..end, style });
            }
        }
    }

    fn push_soft_break(&mut self) {
        let needs_space = self.text.chars().last().is_some_and(|c| !c.is_whitespace() && !is_cjk(c));
        if needs_space {
            self.text.push(' ');
        }
    }

    fn into_block(self) -> Option<StyledBlock> {
        // Trim trailing whitespace while keeping span byte ranges strictly in bounds.
        let trimmed_len = self.text.trim_end().len();
        if trimmed_len == 0 {
            return None;
        }
        let mut text = self.text;
        text.truncate(trimmed_len);
        let mut spans = Vec::with_capacity(self.spans.len());
        for mut span in self.spans {
            if span.bytes.start >= trimmed_len {
                break;
            }
            span.bytes.end = span.bytes.end.min(trimmed_len);
            if span.bytes.start < span.bytes.end {
                spans.push(span);
            }
        }
        Some(StyledBlock::Paragraph(StyledParagraph {
            text,
            spans,
            base: self.base,
            muted: INK2,
            indent: self.indent,
            inert: true,
            keep: self.keep,
            bullet: self.bullet,
        }))
    }
}

fn is_cjk(c: char) -> bool {
    matches!(
        c as u32,
        0x3000..=0x30FF | 0x3400..=0x4DBF | 0x4E00..=0x9FFF | 0xF900..=0xFAFF | 0xFF00..=0xFFEF
    )
}

/// Converts Markdown text (headings, bold/italic, lists, blockquotes, code,
/// rules) into clean e-ink [`StyledBlock`]s with no raw syntax noise.
pub fn markdown_blocks(markdown: &str, t: &Theme) -> Vec<StyledBlock> {
    let gap = t.dictionary_body.line_height() / 2.0;
    let opts = Options::ENABLE_STRIKETHROUGH | Options::ENABLE_TABLES;
    let parser = Parser::new_ext(markdown, opts);

    let mut blocks: Vec<StyledBlock> = Vec::new();
    let mut draft: Option<DraftParagraph> = None;
    let mut lists: Vec<ListKind> = Vec::new();
    let mut pending_item = false;
    let mut quote_depth: usize = 0;
    let mut in_code_block = false;
    let mut code_buf = String::new();
    let mut in_table_head = false;
    let mut table_cell_index: usize = 0;
    let mut style_stack: Vec<SpanStyle> = Vec::new();
    let mut under_heading = false;

    let active_style = |stack: &[SpanStyle], quoted: bool| -> SpanStyle {
        let mut s = stack.iter().copied().fold(SpanStyle::default(), SpanStyle::union);
        if quoted {
            s = s.union(SpanStyle::MUTED);
        }
        s
    };

    let flush = |draft: &mut Option<DraftParagraph>, blocks: &mut Vec<StyledBlock>, under_heading: &mut bool| {
        if let Some(p) = draft.take()
            && let Some(block) = p.into_block()
        {
            let is_heading = matches!(&block, StyledBlock::Paragraph(p) if p.keep);
            if !blocks.is_empty() && !*under_heading {
                blocks.push(StyledBlock::Gap(gap));
            }
            *under_heading = is_heading;
            blocks.push(block);
        }
    };

    let ensure_paragraph =
        |draft: &mut Option<DraftParagraph>, lists: &mut Vec<ListKind>, pending_item: &mut bool, quote_depth: usize| {
            if draft.is_some() {
                return;
            }
            let level = (lists.len() + quote_depth).min(4);
            let indent = (level as i32 * t.dictionary_indent) as f32;
            if *pending_item {
                *pending_item = false;
                match lists.last_mut() {
                    Some(ListKind::Unordered) => {
                        *draft = Some(DraftParagraph::new(t.dictionary_body, indent, false, true));
                    }
                    Some(ListKind::Ordered(n)) => {
                        let num = *n;
                        *n += 1;
                        let mut p = DraftParagraph::new(t.dictionary_body, indent, false, false);
                        p.push(&format!("{num}. "), SpanStyle::BOLD);
                        *draft = Some(p);
                    }
                    None => {
                        *draft = Some(DraftParagraph::new(t.dictionary_body, indent, false, false));
                    }
                }
            } else {
                *draft = Some(DraftParagraph::new(t.dictionary_body, indent, false, false));
            }
        };

    for event in parser {
        match event {
            Event::Start(Tag::Heading { level, .. }) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                let bump = match level {
                    HeadingLevel::H1 | HeadingLevel::H2 => t.pt(1.0),
                    _ => 0.0,
                };
                let style = t.dictionary_body.size(t.dictionary_body.size + bump).weight(Weight::SemiBold);
                draft = Some(DraftParagraph::new(style, 0.0, true, false));
            }
            Event::End(TagEnd::Heading(_)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
            }
            Event::Start(Tag::Paragraph) => {
                if !pending_item {
                    flush(&mut draft, &mut blocks, &mut under_heading);
                }
                ensure_paragraph(&mut draft, &mut lists, &mut pending_item, quote_depth);
            }
            Event::End(TagEnd::Paragraph) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
            }
            Event::Start(Tag::List(start)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                lists.push(match start {
                    Some(n) => ListKind::Ordered(n),
                    None => ListKind::Unordered,
                });
            }
            Event::End(TagEnd::List(_)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                lists.pop();
            }
            Event::Start(Tag::Item) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                pending_item = true;
            }
            Event::End(TagEnd::Item) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                pending_item = false;
            }
            Event::Start(Tag::BlockQuote(_)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                quote_depth += 1;
            }
            Event::End(TagEnd::BlockQuote(_)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                quote_depth = quote_depth.saturating_sub(1);
            }
            Event::Start(Tag::Table(_)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
            }
            Event::End(TagEnd::Table) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                in_table_head = false;
                table_cell_index = 0;
            }
            Event::Start(Tag::TableHead) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                in_table_head = true;
                table_cell_index = 0;
            }
            Event::End(TagEnd::TableHead) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                in_table_head = false;
                table_cell_index = 0;
            }
            Event::Start(Tag::TableRow) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                table_cell_index = 0;
            }
            Event::End(TagEnd::TableRow) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                table_cell_index = 0;
            }
            Event::Start(Tag::TableCell) => {
                ensure_paragraph(&mut draft, &mut lists, &mut pending_item, quote_depth);
                if table_cell_index > 0
                    && let Some(p) = &mut draft
                {
                    p.push(" · ", SpanStyle::MUTED);
                }
                table_cell_index += 1;
                if in_table_head {
                    style_stack.push(SpanStyle::BOLD);
                }
            }
            Event::End(TagEnd::TableCell) => {
                if in_table_head {
                    style_stack.pop();
                }
            }
            Event::Start(Tag::CodeBlock(_)) => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                in_code_block = true;
                code_buf.clear();
            }
            Event::End(TagEnd::CodeBlock) => {
                in_code_block = false;
                let indent = ((lists.len() + quote_depth + 1).min(4) as i32 * t.dictionary_indent) as f32;
                let normalized = code_buf.replace("\r\n", "\n");
                for line in normalized.trim_end_matches('\n').split('\n') {
                    let mut p = DraftParagraph::new(t.small.gray(INK2), indent, false, false);
                    p.push(line, SpanStyle::default());
                    draft = Some(p);
                    flush(&mut draft, &mut blocks, &mut under_heading);
                }
                code_buf.clear();
            }
            Event::Start(Tag::Strong) => style_stack.push(SpanStyle::BOLD),
            Event::End(TagEnd::Strong) => {
                style_stack.pop();
            }
            Event::Start(Tag::Emphasis) => style_stack.push(SpanStyle::ITALIC),
            Event::End(TagEnd::Emphasis) => {
                style_stack.pop();
            }
            Event::Text(text) => {
                if in_code_block {
                    code_buf.push_str(&text);
                } else {
                    ensure_paragraph(&mut draft, &mut lists, &mut pending_item, quote_depth);
                    let style = active_style(&style_stack, quote_depth > 0);
                    if let Some(p) = &mut draft {
                        p.push(&text, style);
                    }
                }
            }
            Event::Code(code) => {
                ensure_paragraph(&mut draft, &mut lists, &mut pending_item, quote_depth);
                let style = active_style(&style_stack, quote_depth > 0).union(SpanStyle::BOLD);
                if let Some(p) = &mut draft {
                    p.push(&code, style);
                }
            }
            Event::SoftBreak => {
                if let Some(p) = &mut draft {
                    p.push_soft_break();
                }
            }
            Event::HardBreak => {
                flush(&mut draft, &mut blocks, &mut under_heading);
            }
            Event::Rule => {
                flush(&mut draft, &mut blocks, &mut under_heading);
                blocks.push(StyledBlock::Rule { space: gap, thickness: t.hairline, gray: LINE });
                under_heading = false;
            }
            _ => {}
        }
    }
    flush(&mut draft, &mut blocks, &mut under_heading);

    if blocks.is_empty() {
        let trimmed = markdown.trim();
        if !trimmed.is_empty() {
            blocks.push(plain(trimmed.to_owned(), t.dictionary_body, true));
        }
    }
    blocks
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn renders_markdown_headings_emphasis_and_lists_without_raw_syntax() {
        let t = Theme::for_dpi(300);
        let md = "## Story So Far\n\nAlice met **Bob** in *Paris* near `Cafe Luna`.\n\n- Found the **key**\n- Left the harbour\n\n1. First clue\n2. Second clue\n";
        let blocks = markdown_blocks(md, &t);
        let paragraphs: Vec<&StyledParagraph> =
            blocks.iter().filter_map(|b| if let StyledBlock::Paragraph(p) = b { Some(p) } else { None }).collect();
        assert_eq!(paragraphs.len(), 6);
        assert_eq!(paragraphs[0].text, "Story So Far");
        assert!(paragraphs[0].keep);
        assert_eq!(paragraphs[1].text, "Alice met Bob in Paris near Cafe Luna.");
        assert!(!paragraphs[1].text.contains("**") && !paragraphs[1].text.contains('`'));
        assert!(paragraphs[2].bullet && paragraphs[2].text == "Found the key");
        assert!(paragraphs[3].bullet && paragraphs[3].text == "Left the harbour");
        assert!(!paragraphs[4].bullet && paragraphs[4].text == "1. First clue");
        assert!(!paragraphs[5].bullet && paragraphs[5].text == "2. Second clue");

        // Verify StyledSpan invariants on every paragraph: sorted, disjoint, non-empty, char boundaries.
        for p in paragraphs {
            let mut prev_end = 0;
            for span in &p.spans {
                assert!(span.bytes.start < span.bytes.end, "empty span in {:?}", p.text);
                assert!(span.bytes.start >= prev_end, "overlapping spans in {:?}", p.text);
                assert!(span.bytes.end <= p.text.len(), "span out of bounds in {:?}", p.text);
                assert!(p.text.is_char_boundary(span.bytes.start) && p.text.is_char_boundary(span.bytes.end));
                prev_end = span.bytes.end;
            }
        }
    }

    #[test]
    fn cjk_markdown_renders_cleanly_without_spurious_spaces() {
        let t = Theme::for_dpi(300);
        let md = "### 前情回顾\n\n**林墨**在雨夜离开旧城，\n带着半封信前往港口。\n\n- 线索一：旧怀表\n";
        let blocks = markdown_blocks(md, &t);
        let texts: Vec<&str> = blocks
            .iter()
            .filter_map(|b| if let StyledBlock::Paragraph(p) = b { Some(p.text.as_str()) } else { None })
            .collect();
        assert_eq!(texts, ["前情回顾", "林墨在雨夜离开旧城，带着半封信前往港口。", "线索一：旧怀表"]);
    }

    #[test]
    fn markdown_tables_and_multiline_code_blocks_preserve_structure() {
        let t = Theme::for_dpi(300);
        let md = "| Character | Role |\n|---|---|\n| Alice | Captain |\n| Bob | Navigator |\n\n```text\nline one\r\nline two\n```\n";
        let blocks = markdown_blocks(md, &t);
        let paragraphs: Vec<&StyledParagraph> =
            blocks.iter().filter_map(|b| if let StyledBlock::Paragraph(p) = b { Some(p) } else { None }).collect();
        let texts: Vec<&str> = paragraphs.iter().map(|p| p.text.as_str()).collect();
        assert_eq!(texts, ["Character · Role", "Alice · Captain", "Bob · Navigator", "line one", "line two"]);
        // Header cells should be bold while separator is muted.
        assert!(
            paragraphs[0]
                .spans
                .iter()
                .any(|s| s.style == SpanStyle::BOLD && &paragraphs[0].text[s.bytes.clone()] == "Character")
        );
        assert!(
            paragraphs[0]
                .spans
                .iter()
                .any(|s| s.style == SpanStyle::BOLD && &paragraphs[0].text[s.bytes.clone()] == "Role")
        );
        assert!(
            paragraphs[0]
                .spans
                .iter()
                .any(|s| s.style == SpanStyle::MUTED && &paragraphs[0].text[s.bytes.clone()] == " · ")
        );
    }
}
