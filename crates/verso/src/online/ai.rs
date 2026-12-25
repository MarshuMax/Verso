//! OpenAI-compatible AI Reading Companion client.
//!
//! Sends chat-completion requests to a user-configured OpenAI-compatible
//! endpoint (`<base_url>/chat/completions`) over Verso's [`crate::net::Client`]
//! and [`super::Service`]. Requests run only on explicit reader action,
//! acquire a Wi-Fi [`Hold`](crate::platform::wifi::Hold) on demand, and never
//! log book text or API keys.

use std::fmt;
use std::fs::File;
use std::io::{Read, Seek, SeekFrom};
use std::path::Path;
use std::time::Duration;

use serde_json::{Value, json};
use sha2::{Digest, Sha256};

use super::{Error, MAX_REPLY_BYTES};
use crate::net::{Client, FetchError};

/// Bounded end-to-end timeout for AI completions (LLMs can take longer than
/// dictionary/translation lookups).
pub const AI_TIMEOUT: Duration = Duration::from_secs(45);

/// Maximum selected characters sent in an Explain request.
pub const EXPLAIN_TEXT_LIMIT: usize = 4000;

/// Maximum surrounding paragraph characters attached to an Explain request.
pub const SURROUNDING_LIMIT: usize = 1200;

/// Maximum prior book characters extracted for an Anti-Spoiler Recap.
pub const RECAP_CONTEXT_LIMIT: usize = 7000;

/// Maximum prior chapter titles attached to a direct LLM Recap request.
pub const MAX_PRIOR_CHAPTERS: usize = 40;

/// Maximum prior chapter titles forwarded to the Cloud Recap service.
pub const MAX_CLOUD_PRIOR_CHAPTERS: usize = 2000;

/// Bytes hashed from both the start and end of a book file to compute a fast
/// deterministic fingerprint matching the Cloud Recap service.
pub const FINGERPRINT_CHUNK: usize = 65_536;

pub const MAX_BASE_URL_BYTES: usize = 512;
pub const MAX_API_KEY_BYTES: usize = 512;
pub const MAX_MODEL_BYTES: usize = 128;

/// User-configured OpenAI-compatible and optional Cloud Anti-Spoiler Recap
/// endpoint settings.
#[derive(Clone, Default, PartialEq, Eq)]
pub struct AiConfig {
    pub base_url: String,
    pub api_key: String,
    pub model: String,
    pub recap_url: String,
    pub recap_api_key: String,
}

impl AiConfig {
    pub fn is_configured(&self) -> bool {
        !self.base_url.trim().is_empty() && !self.api_key.trim().is_empty() && !self.model.trim().is_empty()
    }

    pub fn is_cloud_recap_configured(&self) -> bool {
        !self.recap_url.trim().is_empty() && !self.recap_api_key.trim().is_empty()
    }

    pub fn is_recap_configured(&self) -> bool {
        self.is_cloud_recap_configured() || self.is_configured()
    }
}

impl fmt::Debug for AiConfig {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("AiConfig")
            .field("base_url", &if self.base_url.is_empty() { "<empty>" } else { "<redacted>" })
            .field("api_key", &if self.api_key.is_empty() { "<empty>" } else { "<redacted>" })
            .field("model", &self.model)
            .field("recap_url", &if self.recap_url.is_empty() { "<empty>" } else { "<redacted>" })
            .field("recap_api_key", &if self.recap_api_key.is_empty() { "<empty>" } else { "<redacted>" })
            .finish()
    }
}

/// Why an AI configuration value was refused.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ConfigError {
    TooLong,
    InvalidUrl,
    InvalidKey,
    InvalidModel,
}

/// Validates and normalizes an OpenAI-compatible base URL. Empty input clears
/// the stored value (`Ok(String::new())`).
pub fn parse_base_url(raw: &str) -> Result<String, ConfigError> {
    let url = raw.trim().trim_end_matches('/');
    if url.is_empty() {
        return Ok(String::new());
    }
    if url.len() > MAX_BASE_URL_BYTES {
        return Err(ConfigError::TooLong);
    }
    if !url.bytes().all(|b| b.is_ascii_graphic()) || url.contains(['?', '#', '\\']) {
        return Err(ConfigError::InvalidUrl);
    }
    let (scheme, rest) = if let Some(prefix) = url.get(..8)
        && prefix.eq_ignore_ascii_case("https://")
    {
        ("https://", &url[8..])
    } else if let Some(prefix) = url.get(..7)
        && prefix.eq_ignore_ascii_case("http://")
    {
        ("http://", &url[7..])
    } else {
        return Err(ConfigError::InvalidUrl);
    };
    let host = rest.split('/').next().unwrap_or("");
    if host.is_empty() || host.starts_with(':') || host.contains('@') {
        return Err(ConfigError::InvalidUrl);
    }
    Ok(format!("{scheme}{rest}"))
}

/// Validates and trims an AI API key. Empty input clears it.
pub fn parse_api_key(raw: &str) -> Result<String, ConfigError> {
    let key = raw.trim();
    if key.is_empty() {
        return Ok(String::new());
    }
    if key.len() > MAX_API_KEY_BYTES {
        return Err(ConfigError::TooLong);
    }
    if !key.bytes().all(|b| b.is_ascii_graphic()) {
        return Err(ConfigError::InvalidKey);
    }
    Ok(key.to_owned())
}

/// Validates and trims an AI model identifier. Empty input clears it.
pub fn parse_model(raw: &str) -> Result<String, ConfigError> {
    let model = raw.trim();
    if model.is_empty() {
        return Ok(String::new());
    }
    if model.len() > MAX_MODEL_BYTES {
        return Err(ConfigError::TooLong);
    }
    if !model.bytes().all(|b| b.is_ascii_graphic()) {
        return Err(ConfigError::InvalidModel);
    }
    Ok(model.to_owned())
}

/// Builds the full chat-completions endpoint URL from a normalized base URL.
pub fn chat_completions_url(base_url: &str) -> String {
    let trimmed = base_url.trim().trim_end_matches('/');
    if trimmed.ends_with("/chat/completions") { trimmed.to_owned() } else { format!("{trimmed}/chat/completions") }
}

/// Builds the full Cloud Anti-Spoiler Recap endpoint URL from a normalized base URL.
pub fn cloud_recap_url(base_url: &str) -> String {
    let trimmed = base_url.trim().trim_end_matches('/');
    if trimmed.ends_with("/v1/recap") { trimmed.to_owned() } else { format!("{trimmed}/v1/recap") }
}

/// Computes a fast (<1ms) deterministic book fingerprint identical to the
/// Cloud Recap service: `SHA-256(size_ascii + "\0" + head_64KB + "\0" + tail_64KB)`.
pub fn fast_book_fingerprint(path: &Path) -> Option<String> {
    let mut file = File::open(path).ok()?;
    let size = file.metadata().ok()?.len();
    let head_len = usize::try_from(size.min(FINGERPRINT_CHUNK as u64)).ok()?;
    let mut head = vec![0u8; head_len];
    file.read_exact(&mut head).ok()?;

    let mut hasher = Sha256::new();
    hasher.update(size.to_string().as_bytes());
    hasher.update([0u8]);
    hasher.update(&head);
    hasher.update([0u8]);

    if size <= FINGERPRINT_CHUNK as u64 {
        hasher.update(&head);
    } else {
        let tail_offset = size - FINGERPRINT_CHUNK as u64;
        file.seek(SeekFrom::Start(tail_offset)).ok()?;
        let mut tail = vec![0u8; FINGERPRINT_CHUNK];
        file.read_exact(&mut tail).ok()?;
        hasher.update(&tail);
    }

    let digest = hasher.finalize();
    let mut hex = String::with_capacity(64);
    for b in digest {
        use fmt::Write as _;
        let _ = write!(&mut hex, "{b:02x}");
    }
    Some(hex)
}

/// Reply language instruction matching the active UI locale.
pub fn reply_language_for_locale(code: &str) -> &'static str {
    let normalized = code.trim().to_ascii_lowercase();
    if normalized.starts_with("zh") { "Simplified Chinese (简体中文)" } else { "English" }
}

/// A finished AI answer.
#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AiReply {
    pub text: String,
    pub model: String,
}

/// Context for explaining a selected word or passage.
#[derive(Clone, PartialEq, Eq)]
pub struct ExplainInput {
    pub selection: String,
    pub surrounding: Option<String>,
    pub book_title: String,
    pub book_author: String,
    pub reply_language: String,
}

/// Context for an anti-spoiler recap strictly from text before the current position.
#[derive(Clone, PartialEq, Eq)]
pub struct RecapInput {
    pub book_fingerprint: String,
    pub book_title: String,
    pub book_author: String,
    pub chapter_title: Option<String>,
    pub prior_chapters: Vec<String>,
    pub excerpt_before: String,
    pub reply_language: String,
}

/// Checks explain inputs without touching the network.
pub fn check_explain(config: &AiConfig, selection: &str) -> Result<(), Error> {
    if !config.is_configured() {
        return Err(Error::NotConfigured);
    }
    if selection.chars().count() > EXPLAIN_TEXT_LIMIT {
        return Err(Error::TextTooLong);
    }
    Ok(())
}

/// Checks recap inputs without touching the network.
pub fn check_recap(config: &AiConfig) -> Result<(), Error> {
    if !config.is_recap_configured() {
        return Err(Error::NotConfigured);
    }
    Ok(())
}

/// OpenAI-compatible chat-completions and Cloud Recap client.
pub struct AiClient<'a> {
    pub client: &'a Client,
    pub config: &'a AiConfig,
}

impl AiClient<'_> {
    pub fn explain(&self, input: &ExplainInput) -> Result<AiReply, Error> {
        check_explain(self.config, &input.selection)?;
        let messages = build_explain_messages(input);
        self.complete(&messages)
    }

    pub fn recap(&self, input: &RecapInput) -> Result<AiReply, Error> {
        check_recap(self.config)?;
        if self.config.is_cloud_recap_configured() {
            return self.recap_cloud(input);
        }
        let messages = build_recap_messages(input);
        self.complete(&messages)
    }

    fn recap_cloud(&self, input: &RecapInput) -> Result<AiReply, Error> {
        let base_url = parse_base_url(&self.config.recap_url).map_err(|_| Error::NotConfigured)?;
        let api_key = parse_api_key(&self.config.recap_api_key).map_err(|_| Error::NotConfigured)?;
        if base_url.is_empty() || api_key.is_empty() {
            return Err(Error::NotConfigured);
        }
        let url = cloud_recap_url(&base_url);
        let auth = format!("Bearer {api_key}");
        let prior_start = input.prior_chapters.len().saturating_sub(MAX_CLOUD_PRIOR_CHAPTERS);
        let prior_chapters: Vec<String> = input.prior_chapters[prior_start..]
            .iter()
            .map(|c| truncate_chars(c.trim(), 200))
            .filter(|c| !c.is_empty())
            .collect();
        let chapter_title =
            input.chapter_title.as_deref().map(str::trim).filter(|s| !s.is_empty()).map(|s| truncate_chars(s, 300));
        let lang = if input.reply_language.trim().is_empty() { "English" } else { input.reply_language.trim() };
        let payload = json!({
            "book_fingerprint": truncate_chars(input.book_fingerprint.trim(), 128),
            "book_title": truncate_chars(input.book_title.trim(), 300),
            "book_author": truncate_chars(input.book_author.trim(), 300),
            "chapter_title": chapter_title,
            "prior_chapters": prior_chapters,
            "excerpt_before": tail_chars(input.excerpt_before.trim(), RECAP_CONTEXT_LIMIT),
            "reply_language": truncate_chars(lang, 64),
        });
        let body = serde_json::to_vec(&payload).map_err(|_| Error::Unreadable)?;
        let answer = self.client.post_json(
            &url,
            &[("Authorization", &auth), ("Accept", "application/json")],
            &body,
            MAX_REPLY_BYTES,
        )?;
        match answer.status {
            200..=299 => parse_cloud_recap_reply(&answer.body).ok_or(Error::Unreadable),
            401 | 403 => Err(Error::Unauthorized),
            429 => Err(Error::QuotaExceeded),
            code => Err(Error::Fetch(FetchError::Status(code))),
        }
    }

    fn complete(&self, messages: &Value) -> Result<AiReply, Error> {
        let base_url = parse_base_url(&self.config.base_url).map_err(|_| Error::NotConfigured)?;
        let api_key = parse_api_key(&self.config.api_key).map_err(|_| Error::NotConfigured)?;
        let model = parse_model(&self.config.model).map_err(|_| Error::NotConfigured)?;
        if base_url.is_empty() || api_key.is_empty() || model.is_empty() {
            return Err(Error::NotConfigured);
        }
        let url = chat_completions_url(&base_url);
        let auth = format!("Bearer {api_key}");
        let payload = json!({
            "model": model,
            "messages": messages,
        });
        let body = serde_json::to_vec(&payload).map_err(|_| Error::Unreadable)?;
        let answer = self.client.post_json(
            &url,
            &[("Authorization", &auth), ("Accept", "application/json")],
            &body,
            MAX_REPLY_BYTES,
        )?;
        match answer.status {
            200..=299 => parse_chat_completion(&answer.body, &model).ok_or(Error::Unreadable),
            401 | 403 => Err(Error::Unauthorized),
            429 => Err(Error::QuotaExceeded),
            code => Err(Error::Fetch(FetchError::Status(code))),
        }
    }
}

/// Builds system + user messages for Explain.
pub fn build_explain_messages(input: &ExplainInput) -> Value {
    let lang = if input.reply_language.trim().is_empty() { "English" } else { input.reply_language.trim() };
    let system = format!(
        "You are a concise, spoiler-free reading companion inside an e-ink e-reader. \
         Explain the reader's selected word, phrase, reference, or passage in the context of the book. \
         Be clear, direct, and brief (short paragraphs or crisp bullet points suitable for an e-ink screen; \
         no filler greetings or sign-offs). Never reveal or hint at plot events beyond the provided excerpt. \
         Respond in {lang}."
    );

    let mut user = String::new();
    let title = input.book_title.trim();
    let author = input.book_author.trim();
    if !title.is_empty() || !author.is_empty() {
        user.push_str("Book: ");
        if !title.is_empty() {
            user.push_str(title);
        }
        if !author.is_empty() {
            if !title.is_empty() {
                user.push_str(" — ");
            }
            user.push_str(author);
        }
        user.push('\n');
    }
    if let Some(surrounding) = input.surrounding.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        user.push_str("Surrounding context:\n");
        user.push_str(&truncate_chars(surrounding, SURROUNDING_LIMIT));
        user.push_str("\n\n");
    }
    user.push_str("Selected text to explain:\n");
    user.push_str(&truncate_chars(input.selection.trim(), EXPLAIN_TEXT_LIMIT));

    json!([
        { "role": "system", "content": system },
        { "role": "user", "content": user },
    ])
}

/// Builds system + user messages for Anti-Spoiler Recap.
pub fn build_recap_messages(input: &RecapInput) -> Value {
    let lang = if input.reply_language.trim().is_empty() { "English" } else { input.reply_language.trim() };
    let system = format!(
        "You are a strictly spoiler-free reading companion inside an e-ink e-reader. \
         Give a concise 'story so far' recap covering key characters, recent events or main ideas, \
         and the current situation based ONLY on the provided text read before the reader's current position. \
         CRITICAL ANTI-SPOILER RULE: Never mention, imply, foreshadow, or draw upon anything that happens \
         after the provided excerpt, even if you recognize the book. \
         Format cleanly for an e-ink screen with short headings or concise bullet points and no filler intro. \
         Respond in {lang}."
    );

    let mut user = String::new();
    let title = input.book_title.trim();
    let author = input.book_author.trim();
    if !title.is_empty() || !author.is_empty() {
        user.push_str("Book: ");
        if !title.is_empty() {
            user.push_str(title);
        }
        if !author.is_empty() {
            if !title.is_empty() {
                user.push_str(" — ");
            }
            user.push_str(author);
        }
        user.push('\n');
    }
    if let Some(ch) = input.chapter_title.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
        user.push_str("Current chapter (up to current position): ");
        user.push_str(ch);
        user.push('\n');
    }
    if !input.prior_chapters.is_empty() {
        let start = input.prior_chapters.len().saturating_sub(MAX_PRIOR_CHAPTERS);
        let chapters: Vec<&str> =
            input.prior_chapters[start..].iter().map(String::as_str).map(str::trim).filter(|s| !s.is_empty()).collect();
        if !chapters.is_empty() {
            user.push_str("Chapters read so far: ");
            user.push_str(&chapters.join(" / "));
            user.push('\n');
        }
    }
    user.push_str("\nExcerpt strictly BEFORE the reader's current position:\n");
    user.push_str(&tail_chars(input.excerpt_before.trim(), RECAP_CONTEXT_LIMIT));

    json!([
        { "role": "system", "content": system },
        { "role": "user", "content": user },
    ])
}

/// Parses a Cloud Anti-Spoiler Recap service reply (`{"text": "...", "model": "..."}`).
pub fn parse_cloud_recap_reply(reply: &[u8]) -> Option<AiReply> {
    let value: Value = serde_json::from_slice(reply).ok()?;
    let text = value.get("text")?.as_str()?.trim().to_owned();
    if text.is_empty() {
        return None;
    }
    let model = value.get("model").and_then(Value::as_str).map(str::trim).unwrap_or("").to_owned();
    Some(AiReply { text, model })
}

/// Parses an OpenAI-compatible chat completion reply defensively.
pub fn parse_chat_completion(reply: &[u8], fallback_model: &str) -> Option<AiReply> {
    let value: Value = serde_json::from_slice(reply).ok()?;
    let choices = value.get("choices")?.as_array()?;
    let first = choices.first()?;
    let message = first.get("message")?;
    let content = message.get("content")?;
    let raw_text = match content {
        Value::String(s) => s.clone(),
        Value::Array(parts) => {
            parts.iter().filter_map(|part| part.get("text").and_then(Value::as_str)).collect::<Vec<_>>().join("\n")
        }
        _ => return None,
    };
    let text = raw_text.trim().to_owned();
    if text.is_empty() {
        return None;
    }
    let model = value
        .get("model")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or(fallback_model)
        .to_owned();
    Some(AiReply { text, model })
}

fn truncate_chars(s: &str, max_chars: usize) -> String {
    match s.char_indices().nth(max_chars) {
        Some((idx, _)) => s[..idx].to_owned(),
        None => s.to_owned(),
    }
}

fn tail_chars(s: &str, max_chars: usize) -> String {
    let total = s.chars().count();
    if total <= max_chars {
        return s.to_owned();
    }
    match s.char_indices().nth(total - max_chars) {
        Some((idx, _)) => s[idx..].to_owned(),
        None => s.to_owned(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_base_url_key_and_model() {
        assert_eq!(parse_base_url("  https://api.example.com/v1/  "), Ok("https://api.example.com/v1".into()));
        assert_eq!(parse_base_url("HTTPS://Api.Example.com/v1/"), Ok("https://Api.Example.com/v1".into()));
        assert_eq!(parse_base_url("Http://192.168.10.158:11434/v1///"), Ok("http://192.168.10.158:11434/v1".into()));
        assert_eq!(parse_base_url("   "), Ok(String::new()));
        assert_eq!(parse_base_url("ftp://example.com"), Err(ConfigError::InvalidUrl));
        assert_eq!(parse_base_url("api.example.com/v1"), Err(ConfigError::InvalidUrl));
        assert_eq!(parse_base_url("https://bad host/v1"), Err(ConfigError::InvalidUrl));
        assert_eq!(parse_base_url("https://user@host/v1"), Err(ConfigError::InvalidUrl));
        assert_eq!(parse_base_url("https://api.example.com/v1?key=1"), Err(ConfigError::InvalidUrl));
        assert_eq!(parse_base_url("https://api.example.com/v1#frag"), Err(ConfigError::InvalidUrl));
        assert_eq!(parse_base_url(r"https://api.example.com\v1"), Err(ConfigError::InvalidUrl));
        assert_eq!(
            parse_base_url(&format!("https://{}.com", "a".repeat(MAX_BASE_URL_BYTES))),
            Err(ConfigError::TooLong)
        );

        assert_eq!(parse_api_key("  sk-test-1234  \n"), Ok("sk-test-1234".into()));
        assert_eq!(parse_api_key(""), Ok(String::new()));
        assert_eq!(parse_api_key("bad key\r\nX: 1"), Err(ConfigError::InvalidKey));
        assert_eq!(parse_api_key(&"k".repeat(MAX_API_KEY_BYTES + 1)), Err(ConfigError::TooLong));

        assert_eq!(parse_model("  gemini-2.5-flash "), Ok("gemini-2.5-flash".into()));
        assert_eq!(parse_model(""), Ok(String::new()));
        assert_eq!(parse_model("model with space"), Err(ConfigError::InvalidModel));
        assert_eq!(parse_model(&"m".repeat(MAX_MODEL_BYTES + 1)), Err(ConfigError::TooLong));
    }

    #[test]
    fn builds_chat_completions_endpoint_without_duplicating_suffix() {
        assert_eq!(
            chat_completions_url("https://cliproxy.marshu.dpdns.org/v1"),
            "https://cliproxy.marshu.dpdns.org/v1/chat/completions"
        );
        assert_eq!(
            chat_completions_url("https://cliproxy.marshu.dpdns.org/v1/"),
            "https://cliproxy.marshu.dpdns.org/v1/chat/completions"
        );
        assert_eq!(
            chat_completions_url("https://cliproxy.marshu.dpdns.org/v1/chat/completions"),
            "https://cliproxy.marshu.dpdns.org/v1/chat/completions"
        );
    }

    #[test]
    fn parses_string_and_part_array_replies_defensively() {
        let ok =
            br#"{"model":"gpt-5-mini","choices":[{"message":{"role":"assistant","content":"  A crisp note.  "}}]}"#;
        assert_eq!(
            parse_chat_completion(ok, "fallback"),
            Some(AiReply { text: "A crisp note.".into(), model: "gpt-5-mini".into() })
        );
        let parts = br#"{"choices":[{"message":{"content":[{"type":"text","text":"Line 1"},{"type":"text","text":"Line 2"}]}}]}"#;
        assert_eq!(
            parse_chat_completion(parts, "gemini-2.5-flash"),
            Some(AiReply { text: "Line 1\nLine 2".into(), model: "gemini-2.5-flash".into() })
        );
        for bad in [
            "",
            "<html>",
            "{}",
            r#"{"choices":[]}"#,
            r#"{"choices":[{"message":{"content":"   "}}]}"#,
            r#"{"choices":[{"message":{}}]}"#,
        ] {
            assert_eq!(parse_chat_completion(bad.as_bytes(), "m"), None, "{bad}");
        }
    }

    #[test]
    fn debug_never_leaks_api_key_or_base_url() {
        let cfg = AiConfig {
            base_url: "https://secret-host.example/v1".into(),
            api_key: "sk-super-secret-token-9999".into(),
            model: "gemini-2.5-flash".into(),
            recap_url: "https://recap-secret.example/ai-recap".into(),
            recap_api_key: "vrc-super-secret-recap-key".into(),
        };
        let dbg = format!("{cfg:?}");
        assert!(!dbg.contains("secret-host"), "{dbg}");
        assert!(!dbg.contains("sk-super-secret"), "{dbg}");
        assert!(!dbg.contains("recap-secret"), "{dbg}");
        assert!(!dbg.contains("vrc-super-secret"), "{dbg}");
        assert!(dbg.contains("gemini-2.5-flash"), "{dbg}");
    }

    #[test]
    fn cloud_recap_url_reply_and_fingerprint_match_contract() {
        assert_eq!(
            cloud_recap_url("https://books.marshu.dpdns.org/ai-recap"),
            "https://books.marshu.dpdns.org/ai-recap/v1/recap"
        );
        assert_eq!(
            cloud_recap_url("https://books.marshu.dpdns.org/ai-recap/"),
            "https://books.marshu.dpdns.org/ai-recap/v1/recap"
        );
        assert_eq!(
            cloud_recap_url("https://books.marshu.dpdns.org/ai-recap/v1/recap"),
            "https://books.marshu.dpdns.org/ai-recap/v1/recap"
        );

        let ok = br#"{"text":"  Cloud summary.  ","model":"global:deepseek-v4.1-flash","mode":"cloud_full"}"#;
        assert_eq!(
            parse_cloud_recap_reply(ok),
            Some(AiReply { text: "Cloud summary.".into(), model: "global:deepseek-v4.1-flash".into() })
        );
        for bad in ["", "<html>", "{}", r#"{"text":"   "}"#, r#"{"model":"m"}"#] {
            assert_eq!(parse_cloud_recap_reply(bad.as_bytes()), None, "{bad}");
        }

        // Fingerprint determinism across empty, small (<= 64 KiB), and large (> 64 KiB) files.
        let dir = tempfile::tempdir().unwrap();
        let small = dir.path().join("small.epub");
        let small_bytes = b"hello verso cloud recap";
        std::fs::write(&small, small_bytes).unwrap();
        let mut expected_small = Sha256::new();
        expected_small.update(small_bytes.len().to_string().as_bytes());
        expected_small.update([0u8]);
        expected_small.update(small_bytes);
        expected_small.update([0u8]);
        expected_small.update(small_bytes);
        let expected_small_hex: String = expected_small.finalize().iter().map(|b| format!("{b:02x}")).collect();
        assert_eq!(fast_book_fingerprint(&small).as_deref(), Some(expected_small_hex.as_str()));

        let large = dir.path().join("large.epub");
        let mut large_bytes = vec![0xAAu8; FINGERPRINT_CHUNK];
        large_bytes.extend(std::iter::repeat_n(0x55u8, 1024));
        large_bytes.extend(std::iter::repeat_n(0xCCu8, FINGERPRINT_CHUNK));
        std::fs::write(&large, &large_bytes).unwrap();
        let mut expected_large = Sha256::new();
        expected_large.update(large_bytes.len().to_string().as_bytes());
        expected_large.update([0u8]);
        expected_large.update(&large_bytes[..FINGERPRINT_CHUNK]);
        expected_large.update([0u8]);
        expected_large.update(&large_bytes[large_bytes.len() - FINGERPRINT_CHUNK..]);
        let expected_large_hex: String = expected_large.finalize().iter().map(|b| format!("{b:02x}")).collect();
        assert_eq!(fast_book_fingerprint(&large).as_deref(), Some(expected_large_hex.as_str()));

        assert_eq!(fast_book_fingerprint(&dir.path().join("missing.epub")), None);
    }
}
