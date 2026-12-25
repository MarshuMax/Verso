//! Lookups end to end against a local HTTP server.
use super::wikipedia::tests::hit;
use super::wikipedia::{Article, Block, Edition, Found};
use super::worker::Reply;
use super::*;
use crate::net::tests::{Reply as Http, Request as HttpRequest, Server};
use crate::platform::Waker;
use crate::platform::wifi::Link;
use serde_json::json;
use std::sync::atomic::{AtomicU8, AtomicUsize, Ordering};
use std::sync::{Arc, Condvar, Mutex};
use std::time::{Duration, Instant};

struct Bench {
    server: Server,
    service: Arc<Service>,
    /// 0 off, 1 connecting, 2 connected.
    link: Arc<AtomicU8>,
    woken: Arc<AtomicUsize>,
}

fn bench_within(total: Duration, handler: impl Fn(&HttpRequest) -> Http + Send + Sync + 'static) -> Bench {
    let server = Server::answering(handler);
    let link = Arc::new(AtomicU8::new(2));
    let state = link.clone();
    let read = move || {
        Ok(match state.load(Ordering::Relaxed) {
            0 => Link::Off,
            1 => Link::Connecting,
            _ => Link::Connected,
        })
    };
    let service = Service::for_test(&server.base, total, Box::new(read));
    Bench { server, service, link, woken: Arc::default() }
}

fn bench(handler: impl Fn(&HttpRequest) -> Http + Send + Sync + 'static) -> Bench {
    bench_within(Duration::from_secs(5), handler)
}

/// Waits for what another thread is about to do.
fn wait_until(what: &str, mut done: impl FnMut() -> bool) {
    let started = Instant::now();
    while !done() {
        assert!(started.elapsed() < Duration::from_secs(5), "{what}");
        std::thread::sleep(Duration::from_millis(2));
    }
}

impl Bench {
    fn worker(&self) -> Worker {
        let woken = self.woken.clone();
        let wake = move || {
            woken.fetch_add(1, Ordering::Relaxed);
        };
        Worker::new(self.service.clone(), Waker::new(wake))
    }

    fn ask(&self, request: Request) -> Result<Answer, Error> {
        let worker = self.worker();
        let id = worker.request(request);
        let reply = receive(&worker);
        assert_eq!(reply.id, id);
        reply.result
    }

    /// Every thread has ended.
    fn settle(&self) {
        wait_until("threads end", || self.service.threads() == 0);
    }

    fn hits(&self) -> usize {
        self.server.paths().len()
    }
}

fn receive(worker: &Worker) -> Reply {
    let mut reply = None;
    wait_until("a reply", || {
        reply = worker.receive();
        reply.is_some()
    });
    reply.unwrap()
}

fn lookup(query: &str) -> Request {
    Request::Wikipedia { edition: Edition::ENGLISH, query: query.into() }
}

fn translate(text: &str, source: Option<&str>, target: &str) -> Request {
    Request::Translate {
        text: text.into(),
        source: source.map(Into::into),
        target: target.into(),
        provider: translate::Provider::Google,
        api_key: None,
    }
}

fn deepl_request(text: &str, source: Option<&str>, target: &str, api_key: Option<&str>) -> Request {
    Request::Translate {
        text: text.into(),
        source: source.map(Into::into),
        target: target.into(),
        provider: translate::Provider::DeepL,
        api_key: api_key.map(Into::into),
    }
}

fn body(value: serde_json::Value) -> Http {
    Http::Gzip(value.to_string().into_bytes())
}

fn found(titles: &[(&str, Option<&str>)]) -> Http {
    let hits: Vec<_> = titles
        .iter()
        .map(|(title, redirect)| match redirect {
            Some(r) => json!({"ns": 0, "title": title, "snippet": "", "redirecttitle": r}),
            None => json!({"ns": 0, "title": title, "snippet": ""}),
        })
        .collect();
    body(json!({"batchcomplete": true, "query": {"searchinfo": {"totalhits": hits.len()}, "search": hits}}))
}

fn page(title: &str, extract: &str) -> serde_json::Value {
    json!({"pageid": 1, "ns": 0, "title": title, "extract": extract,
        "canonicalurl": format!("https://en.wikipedia.org/wiki/{}", title.replace(' ', "_"))})
}

fn pages(page: serde_json::Value) -> Http {
    body(json!({"batchcomplete": true, "query": {"pages": [page]}}))
}

/// Searches get `hits`, articles `article`.
fn wikipedia(hits: &[(&str, Option<&str>)], article: Http) -> Bench {
    let hits = found(hits);
    bench(move |r| if r.param("list").is_some() { hits.clone() } else { article.clone() })
}

#[test]
fn without_wifi_nothing_is_sent() {
    let b = bench(|_| Http::Status(500));
    for (link, error) in [(0, Error::WifiOff), (1, Error::Connecting)] {
        b.link.store(link, Ordering::Relaxed);
        assert_eq!(b.ask(lookup("fox")), Err(error.clone()));
        assert_eq!(b.ask(translate("fox", None, "de")), Err(error));
    }
    // Nor for what can't be answered.
    b.link.store(2, Ordering::Relaxed);
    assert_eq!(b.ask(lookup(&"x".repeat(QUERY_LIMIT + 1))), Err(Error::QueryTooLong));
    assert_eq!(b.ask(lookup("?")), Ok(Answer::Found(Found::Hits(Vec::new()))));
    let long = "x".repeat(translate::TEXT_LIMIT + 1);
    assert_eq!(b.ask(self::translate(&long, None, "de")), Err(Error::TextTooLong));
    assert_eq!(b.ask(self::translate("fox", Some("de"), "de")), Err(Error::SameLanguage));
    assert_eq!(b.ask(self::translate("fox", None, "und")), Err(Error::Language("und".into())));
    assert_eq!(b.hits(), 0);
}

#[test]
fn in_automatic_mode_a_lookup_waits_for_wifi_and_an_open_tab_holds_it() {
    use crate::platform::wifi::{Keeper, tests::FakeRadio};
    use crate::screens::dictionary::{Languages, Tab, Tabs};
    let server = Server::answering(|_| found(&[]));
    let radio = FakeRadio::new(false);
    let keeper = Arc::new(Keeper::new(radio.clone(), true));
    let service = Service::for_test_auto(&server.base, Duration::from_secs(5), keeper.clone(), Duration::from_secs(5));
    let worker = Worker::new(service.clone(), Waker::new(|| {}));
    worker.request(lookup("fox"));
    // Wi-Fi off isn't an answer: it's turned on, and the lookup waits.
    wait_until("Wi-Fi on", || radio.calls() == ["wifi true"]);
    wait_until("connecting shown", || service.wifi_connecting());
    std::thread::sleep(Duration::from_millis(50));
    assert_eq!((worker.receive(), server.paths().len()), (None, 0));
    radio.connects.store(true, Ordering::SeqCst);
    assert_eq!(receive(&worker).result, Ok(Answer::Found(Found::Hits(Vec::new()))));
    assert!(!keeper.held(), "the request lets go once answered");
    // An online tab holds Wi-Fi while it shows.
    let tabs = |tab| {
        Tabs::new(tab, &service, Waker::new(|| {}), Languages::for_test(None, None), crate::i18n::L10n::default())
    };
    let mut card = tabs(Tab::Dictionary);
    assert!(!keeper.held());
    card.show(Tab::Translate);
    assert!(keeper.held());
    card.show(Tab::Dictionary);
    assert!(!keeper.held());
    drop((card, tabs(Tab::Wikipedia)));
    assert!(!keeper.held(), "closing the card lets go");
    // No network in time: Retry.
    let radio = FakeRadio::new(false);
    let keeper = Arc::new(Keeper::new(radio, true));
    let service = Service::for_test_auto(&server.base, Duration::from_secs(5), keeper, Duration::from_millis(100));
    let worker = Worker::new(service, Waker::new(|| {}));
    worker.request(lookup("fox"));
    let error = receive(&worker).result.unwrap_err();
    assert_eq!((error.clone(), error.retryable()), (Error::NoConnection, true));
    assert_eq!(server.paths().len(), 1);
}

#[test]
fn a_clear_hit_opens_its_article() {
    let article = pages(page("United States", "A country.\n\n\n== History ==\nLong."));
    let b = wikipedia(&[("United States", Some("USA")), ("USA Today", None)], article);
    let answer = b.ask(Request::Wikipedia { edition: Edition::for_language("nb").unwrap(), query: "“usa”".into() });
    let expected = Article {
        edition: Edition::for_language("no").unwrap(),
        title: "United States".into(),
        redirected_from: Some("USA".into()),
        url: "https://en.wikipedia.org/wiki/United_States".into(),
        disambiguation: false,
        blocks: vec![
            Block::Paragraph("A country.".into()),
            Block::Heading { level: 2, text: "History".into() },
            Block::Paragraph("Long.".into()),
        ],
    };
    assert_eq!(answer, Ok(Answer::Found(Found::Article { article: expected, others: vec![hit("USA Today", None)] })));
    let (search, article) = (b.server.request(0), b.server.request(1));
    assert_eq!(search.param("srsearch").as_deref(), Some("usa"));
    assert_eq!(article.param("titles").as_deref(), Some("United States"));
    for request in [search, article] {
        assert!(request.path.starts_with("/no/api?"), "{}", request.path);
        assert!(request.user_agent.ends_with("(https://github.com/ShaderCompilation/Verso)"), "{}", request.user_agent);
    }
}

#[test]
fn other_lookups_list_their_hits() {
    let text = || page("Mercury", "Mercury may refer to:\n\n\nMercury (planet)");
    let mut disambiguation = text();
    disambiguation["pageprops"] = json!({"disambiguation": ""});
    let disambiguation = || pages(disambiguation.clone());
    let gone = || pages(json!({"ns": 0, "title": "Mercury", "missing": true}));
    let mercury = [("Mercury", None), ("Freddie Mercury", None)];
    let ask = |hits: &[(&str, Option<&str>)], article: Http| {
        let b = wikipedia(hits, article);
        let Ok(Answer::Found(found)) = b.ask(lookup("mercury")) else { panic!() };
        (found, b.hits())
    };
    let freddie = || Found::Hits(vec![hit("Freddie Mercury", None)]);
    assert_eq!(ask(&mercury, disambiguation()), (freddie(), 2), "its meanings aren't an article");
    assert_eq!(ask(&mercury, gone()), (freddie(), 2));
    assert_eq!(ask(&mercury, pages(page("Mercury", ""))), (freddie(), 2), "no text");
    // Nothing else to offer: the meanings themselves.
    assert!(matches!(ask(&mercury[..1], disambiguation()).0, Found::Article { article, .. } if article.disambiguation));
    // No clear match, or none at all: one request.
    let unclear = [("Mercury Records", None), ("Freddie Mercury", None)];
    assert!(matches!(ask(&unclear, pages(text())), (Found::Hits(hits), 1) if hits.len() == 2));
    assert_eq!(ask(&[], pages(text())), (Found::Hits(Vec::new()), 1));
}

#[test]
fn a_chosen_article_names_its_redirect() {
    let b = bench(|r| match r.param("titles").unwrap().as_str() {
        "WWII" => body(json!({"query": {"redirects": [{"from": "WWII", "to": "World War II"}],
            "pages": [page("World War II", "A war.")]}})),
        _ => pages(json!({"title": "Gone", "missing": true})),
    });
    let open = |title: &str| b.ask(Request::Article { edition: Edition::ENGLISH, title: title.into() });
    let Ok(Answer::Article(article)) = open("WWII") else { panic!() };
    assert_eq!((article.title.as_str(), article.redirected_from.as_deref()), ("World War II", Some("WWII")));
    assert_eq!(open("Gone"), Err(Error::NoArticle));
}

#[test]
fn translations_are_posted() {
    let b = bench(|_| body(json!([[["The fox. ", "Der Fuchs. "], ["He jumps.", "Er springt."]], null, "de"])));
    // Any address would be too long for this.
    let text = "Der Fuchs. ".repeat(translate::TEXT_LIMIT / 11);
    let Ok(Answer::Translation(translation)) = b.ask(self::translate(&text, None, "en")) else { panic!() };
    assert_eq!((translation.text.as_str(), translation.detected.as_deref()), ("The fox. He jumps.", Some("de")));
    let request = b.server.request(0);
    assert_eq!((request.method.as_str(), request.path.as_str()), ("POST", "/translate"));
    assert_eq!(request.param("q"), Some(text));
    assert_eq!([request.param("sl"), request.param("tl")], [Some("auto".into()), Some("en".into())]);
    assert_eq!(request.user_agent, crate::net::user_agent());
    b.ask(self::translate("Fuchs", Some("de"), "zh")).unwrap();
    let request = b.server.request(1);
    assert_eq!([request.param("sl"), request.param("tl")], [Some("de".into()), Some("zh-CN".into())]);
}

#[test]
fn deepl_selects_free_or_pro_sends_auth_handles_errors_and_falls_back() {
    let b = bench(|r| match r.path.as_str() {
        "/deepl/free" => match r.authorization.as_str() {
            "DeepL-Auth-Key bad-key:fx" => Http::Status(403),
            "DeepL-Auth-Key quota-key:fx" => Http::Status(456),
            _ => body(json!({"translations": [{"detected_source_language": "NB", "text": "The fox."}]})),
        },
        "/deepl/pro" => body(json!({"translations": [{"detected_source_language": "FR", "text": "Fox pro."}]})),
        "/translate" => body(json!([[["Google fallback.", "orig"]], null, "fr"])),
        _ => Http::Status(404),
    });

    // Free key (:fx) → /deepl/free with DeepL-Auth-Key header and mapped codes.
    let free_key = "12345678-1234-1234-1234-1234567890ab:fx";
    let req = deepl_request("Reven.", None, "en", Some(free_key));
    assert!(!format!("{req:?}").contains("12345678"), "Debug must never leak the API key");
    let Ok(Answer::Translation(tr)) = b.ask(req) else { panic!() };
    assert_eq!(
        (tr.text.as_str(), tr.detected.as_deref(), tr.provider),
        ("The fox.", Some("no"), translate::Provider::DeepL)
    );
    let sent = b.server.request(0);
    assert_eq!((sent.method.as_str(), sent.path.as_str()), ("POST", "/deepl/free"));
    assert_eq!(sent.authorization, format!("DeepL-Auth-Key {free_key}"));
    assert_eq!(
        (sent.param("text").as_deref(), sent.param("source_lang"), sent.param("target_lang").as_deref()),
        (Some("Reven."), None, Some("EN-US"),)
    );

    // Pro key (no :fx) → /deepl/pro with explicit source_lang.
    let pro_key = "pro-key-without-suffix";
    let Ok(Answer::Translation(tr)) = b.ask(deepl_request("Renard.", Some("fr"), "pt", Some(pro_key))) else {
        panic!()
    };
    assert_eq!((tr.text.as_str(), tr.provider), ("Fox pro.", translate::Provider::DeepL));
    let sent = b.server.request(1);
    assert_eq!(sent.path, "/deepl/pro");
    assert_eq!(sent.authorization, format!("DeepL-Auth-Key {pro_key}"));
    assert_eq!(
        (sent.param("source_lang").as_deref(), sent.param("target_lang").as_deref()),
        (Some("FR"), Some("PT-BR"))
    );

    // 403 unauthorized and 456 quota exceeded map to dedicated non-retryable errors.
    assert_eq!(b.ask(deepl_request("x", None, "en", Some("bad-key:fx"))), Err(Error::Unauthorized));
    assert_eq!(b.ask(deepl_request("x", None, "en", Some("quota-key:fx"))), Err(Error::QuotaExceeded));

    // Empty / missing DeepL key falls back cleanly to Google Translate.
    for empty in [None, Some(""), Some("   ")] {
        let Ok(Answer::Translation(tr)) = b.ask(deepl_request("Renard.", None, "en", empty)) else { panic!() };
        assert_eq!((tr.text.as_str(), tr.provider), ("Google fallback.", translate::Provider::Google));
    }

    // Unsupported target or source language falls back cleanly to Google Translate.
    let Ok(Answer::Translation(tr)) = b.ask(deepl_request("Renard.", None, "ka", Some(free_key))) else { panic!() };
    assert_eq!((tr.text.as_str(), tr.provider), ("Google fallback.", translate::Provider::Google));
    let Ok(Answer::Translation(tr)) = b.ask(deepl_request("Vulpes.", Some("la"), "en", Some(free_key))) else {
        panic!()
    };
    assert_eq!((tr.text.as_str(), tr.provider), ("Google fallback.", translate::Provider::Google));
    let last = b.server.request(b.hits() - 1);
    assert_eq!(last.path, "/translate");
    assert!(last.authorization.is_empty(), "DeepL key is never sent to Google");
}

#[test]
fn failures_keep_their_reason() {
    use FetchError as F;
    let big = vec![b' '; MAX_REPLY_BYTES as usize + 1];
    for (reply, error) in [
        (Http::Silent, Error::Fetch(F::Timeout)),
        (Http::Stall(1000), Error::Fetch(F::Timeout)),
        (Http::Status(429), Error::Fetch(F::Status(429))),
        (Http::Status(503), Error::Fetch(F::Status(503))),
        (Http::Gzip(big), Error::Fetch(F::TooLarge(MAX_REPLY_BYTES))),
        (Http::Ok(b"<html>".to_vec()), Error::Unreadable),
    ] {
        let b = bench_within(Duration::from_millis(300), move |_| reply.clone());
        assert_eq!(b.ask(lookup("fox")), Err(error.clone()));
        assert_eq!(b.ask(self::translate("fox", None, "de")), Err(error));
    }
    let b = bench(|_| body(json!({"error": {"code": "readonly", "info": "…"}})));
    assert_eq!(b.ask(lookup("fox")), Err(Error::Refused("readonly".into())));
}

#[test]
fn errors_say_whether_to_retry() {
    use FetchError as F;
    for (error, retry) in [
        (Error::WifiOff, true),
        (Error::Connecting, true),
        (Error::Fetch(F::Tls("expired".into())), true),
        (Error::Fetch(F::Timeout), true),
        (Error::Fetch(F::Unreachable("dns".into())), true),
        (Error::Fetch(F::Status(429)), true),
        (Error::Fetch(F::Status(503)), true),
        (Error::Fetch(F::TooLarge(1)), false),
        (Error::Unauthorized, false),
        (Error::QuotaExceeded, false),
        (Error::TextTooLong, false),
    ] {
        assert_eq!(error.retryable(), retry, "{error:?}");
    }
    // Addresses hold what was looked up.
    for error in [F::Insecure("http://x/?q=secret".into()), F::Other("bad uri: secret".into())] {
        assert!(!Error::Fetch(error).kind().contains("secret"));
    }
}

/// Holds replies back until opened.
#[derive(Clone, Default)]
struct Gate(Arc<(Mutex<bool>, Condvar)>);

impl Gate {
    fn pass(&self) {
        let open = self.0.0.lock().unwrap();
        drop(self.0.1.wait_timeout_while(open, Duration::from_secs(5), |open| !*open).unwrap());
    }

    fn open(&self) {
        *self.0.0.lock().unwrap() = true;
        self.0.1.notify_all();
    }
}

#[test]
fn obsolete_requests_are_dropped() {
    let gate = Gate::default();
    let held = gate.clone();
    let b = bench(move |r| match r.param("srsearch").as_deref() {
        Some("slow") => {
            held.pass();
            found(&[("Slow", None)])
        }
        Some(_) => found(&[]),
        None => pages(page("Slow", "Text.")),
    });
    let (worker, cancelled, closed) = (b.worker(), b.worker(), b.worker());
    let slow = worker.request(lookup("slow"));
    cancelled.request(lookup("slow"));
    closed.request(lookup("slow"));
    wait_until("three searches", || b.hits() == 3);
    cancelled.cancel();
    drop(closed);
    // The newest request's reply arrives, whatever the older one does.
    let newer = worker.request(lookup("other"));
    assert!(newer > slow);
    gate.open();
    let reply = receive(&worker);
    assert_eq!((reply.id, reply.result), (newer, Ok(Answer::Found(Found::Hits(Vec::new())))));
    b.settle();
    assert_eq!((worker.receive(), cancelled.receive()), (None, None));
    assert_eq!(b.woken.load(Ordering::Relaxed), 1);
    assert_eq!(b.hits(), 4, "an obsolete lookup never fetches its article");
    // A reply that already arrived is forgotten too.
    worker.request(lookup("other"));
    wait_until("the reply", || b.woken.load(Ordering::Relaxed) == 2);
    worker.cancel();
    assert_eq!(worker.receive(), None);
}

#[test]
fn at_most_three_requests_run_at_once() {
    let gate = Gate::default();
    let held = gate.clone();
    let b = bench(move |_| {
        held.pass();
        found(&[])
    });
    let workers: Vec<Worker> = (0..4).map(|_| b.worker()).collect();
    for worker in &workers {
        worker.request(lookup("held"));
    }
    wait_until("three searches", || b.hits() == 3);
    // The waiting request is replaced, not run.
    workers[3].request(lookup("last"));
    assert_eq!(b.service.threads(), 3);
    gate.open();
    for worker in &workers {
        assert!(receive(worker).result.is_ok());
    }
    b.settle();
    let mut searches: Vec<String> = (0..b.hits()).map(|i| b.server.request(i).param("srsearch").unwrap()).collect();
    assert_eq!(searches.pop().as_deref(), Some("last"));
    assert_eq!(searches, ["held"; 3]);
}

#[test]
fn ai_explain_and_recap_post_chat_completions_handle_errors_and_preserve_privacy() {
    use super::ai::{AiConfig, AiReply, ExplainInput, RecapInput};
    use crate::platform::wifi::{Keeper, tests::FakeRadio};
    use crate::screens::dictionary::{Languages, Tab, Tabs};

    let b = bench(|r| {
        if r.path != "/v1/chat/completions" {
            return Http::Status(404);
        }
        match r.authorization.as_str() {
            "Bearer bad-key-401" => Http::Status(401),
            "Bearer forbidden-403" => Http::Status(403),
            "Bearer quota-429" => Http::Status(429),
            "Bearer broken-500" => Http::Status(500),
            "Bearer malformed-json" => Http::Ok(b"<html>oops</html>".to_vec()),
            "Bearer empty-content" => body(json!({"model": "m", "choices": [{"message": {"content": "   "}}]})),
            "Bearer sk-secret-test-key" => body(json!({
                "model": "gemini-2.5-flash",
                "choices": [{"message": {"content": "**Key point**: concise explanation."}}]
            })),
            _ => Http::Status(401),
        }
    });

    let cfg = |key: &str| AiConfig {
        base_url: format!("{}/v1", b.server.base),
        api_key: key.into(),
        model: "gemini-2.5-flash".into(),
        recap_url: String::new(),
        recap_api_key: String::new(),
    };

    // 1. Explain request: verifies endpoint, Bearer header, JSON payload, response, and privacy.
    let explain = Request::AiExplain {
        config: cfg("sk-secret-test-key"),
        input: ExplainInput {
            selection: "the green light".into(),
            surrounding: Some("Gatsby believed in the green light, the orgastic future.".into()),
            book_title: "The Great Gatsby".into(),
            book_author: "F. Scott Fitzgerald".into(),
            reply_language: "English".into(),
        },
    };
    let debug = format!("{explain:?}");
    for secret in ["sk-secret-test-key", "the green light", "Gatsby", "Fitzgerald", &b.server.base] {
        assert!(!debug.contains(secret), "Request::AiExplain Debug leaked {secret:?}: {debug}");
    }
    let Ok(Answer::Ai(reply)) = b.ask(explain) else { panic!("expected AI reply") };
    assert_eq!(reply, AiReply { text: "**Key point**: concise explanation.".into(), model: "gemini-2.5-flash".into() });
    let sent = b.server.request(0);
    assert_eq!((sent.method.as_str(), sent.path.as_str()), ("POST", "/v1/chat/completions"));
    assert_eq!(sent.authorization, "Bearer sk-secret-test-key");
    assert!(sent.content_type.starts_with("application/json"), "content-type: {}", sent.content_type);
    let payload: serde_json::Value = serde_json::from_str(&sent.body).unwrap();
    assert_eq!(payload["model"], "gemini-2.5-flash");
    let msgs = payload["messages"].as_array().unwrap();
    assert_eq!(msgs.len(), 2);
    assert_eq!(msgs[0]["role"], "system");
    assert!(msgs[0]["content"].as_str().unwrap().contains("English"));
    assert_eq!(msgs[1]["role"], "user");
    let user_prompt = msgs[1]["content"].as_str().unwrap();
    assert!(user_prompt.contains("The Great Gatsby"));
    assert!(user_prompt.contains("F. Scott Fitzgerald"));
    assert!(user_prompt.contains("the green light"));
    assert!(user_prompt.contains("orgastic future"));

    // 2. Recap request in Simplified Chinese.
    let recap = Request::AiRecap {
        config: cfg("sk-secret-test-key"),
        input: RecapInput {
            book_fingerprint: String::new(),
            book_title: "Three-Body".into(),
            book_author: "Liu Cixin".into(),
            prior_chapters: vec!["Chapter 1".into(), "Chapter 2".into()],
            chapter_title: Some("Chapter 3".into()),
            excerpt_before: "Ye Wenjie looked up at the radar dish.".into(),
            reply_language: "Simplified Chinese (简体中文)".into(),
        },
    };
    let recap_debug = format!("{recap:?}");
    for secret in ["sk-secret-test-key", "Ye Wenjie", "Three-Body", "Liu Cixin", "Chapter 1"] {
        assert!(!recap_debug.contains(secret), "Request::AiRecap Debug leaked {secret:?}: {recap_debug}");
    }
    assert!(matches!(b.ask(recap), Ok(Answer::Ai(_))));
    let sent = b.server.request(1);
    let payload: serde_json::Value = serde_json::from_str(&sent.body).unwrap();
    assert!(payload["messages"][0]["content"].as_str().unwrap().contains("Simplified Chinese"));
    let recap_prompt = payload["messages"][1]["content"].as_str().unwrap();
    assert!(recap_prompt.contains("Chapter 1"));
    assert!(recap_prompt.contains("Chapter 3"));
    assert!(recap_prompt.contains("Ye Wenjie"));

    // 3. Error mapping & non-retryable / retryable semantics.
    let ask_key = |key: &str| {
        b.ask(Request::AiExplain {
            config: cfg(key),
            input: ExplainInput {
                selection: "secret-passage".into(),
                surrounding: None,
                book_title: String::new(),
                book_author: String::new(),
                reply_language: "English".into(),
            },
        })
    };
    assert_eq!(ask_key("bad-key-401"), Err(Error::Unauthorized));
    assert_eq!(ask_key("forbidden-403"), Err(Error::Unauthorized));
    assert_eq!(ask_key("quota-429"), Err(Error::QuotaExceeded));
    assert_eq!(ask_key("broken-500"), Err(Error::Fetch(FetchError::Status(500))));
    assert_eq!(ask_key("malformed-json"), Err(Error::Unreadable));
    assert_eq!(ask_key("empty-content"), Err(Error::Unreadable));
    for err in [Error::NotConfigured, Error::Unauthorized, Error::QuotaExceeded] {
        assert!(!err.retryable(), "{err:?} should not be retryable");
        assert!(!err.kind().contains("sk-secret") && !err.kind().contains("secret-passage"));
    }
    assert!(Error::Unreadable.retryable());
    assert!(!Error::Unreadable.kind().contains("sk-secret"));

    // 4. Missing configuration fails locally with 0 HTTP hits and NEVER wakes Wi-Fi.
    let hits_before = b.hits();
    for bad in [
        AiConfig::default(),
        AiConfig {
            base_url: format!("{}/v1", b.server.base),
            api_key: String::new(),
            model: "m".into(),
            recap_url: String::new(),
            recap_api_key: String::new(),
        },
        AiConfig {
            base_url: format!("{}/v1", b.server.base),
            api_key: "k".into(),
            model: String::new(),
            recap_url: String::new(),
            recap_api_key: String::new(),
        },
    ] {
        let res = b.ask(Request::AiExplain {
            config: bad,
            input: ExplainInput {
                selection: "word".into(),
                surrounding: None,
                book_title: String::new(),
                book_author: String::new(),
                reply_language: "English".into(),
            },
        });
        assert_eq!(res, Err(Error::NotConfigured));
    }
    assert_eq!(b.hits(), hits_before, "unconfigured AI must send zero requests");

    // 5. Automatic Wi-Fi mode: unconfigured AI neither wakes Wi-Fi nor holds it; configured AI holds while open.
    let radio = FakeRadio::new(false);
    let keeper = Arc::new(Keeper::new(radio.clone(), true));
    let auto_service =
        Service::for_test_auto(&b.server.base, Duration::from_secs(5), keeper.clone(), Duration::from_secs(5));
    let auto_worker = Worker::new(auto_service.clone(), Waker::new(|| {}));
    auto_worker.request(Request::AiExplain {
        config: AiConfig::default(),
        input: ExplainInput {
            selection: "word".into(),
            surrounding: None,
            book_title: String::new(),
            book_author: String::new(),
            reply_language: "English".into(),
        },
    });
    assert_eq!(receive(&auto_worker).result, Err(Error::NotConfigured));
    assert!(radio.calls().is_empty(), "unconfigured AI must never wake Wi-Fi");
    assert!(!keeper.held());

    // Unconfigured Tab::Ai does not hold Wi-Fi; configured Tab::Ai holds while shown and releases on switch/drop.
    let unconfigured = Tabs::new(
        Tab::Ai,
        &auto_service,
        Waker::new(|| {}),
        Languages::for_test(None, None),
        crate::i18n::L10n::default(),
    );
    assert!(!keeper.held(), "unconfigured AI tab must not hold Wi-Fi");
    drop(unconfigured);

    let mut langs = Languages::for_test(None, None);
    langs.ai = cfg("sk-secret-test-key");
    let mut configured =
        Tabs::new(Tab::Dictionary, &auto_service, Waker::new(|| {}), langs, crate::i18n::L10n::default());
    assert!(!keeper.held());
    configured.show(Tab::Ai);
    assert!(keeper.held(), "configured AI tab holds Wi-Fi while shown");
    configured.show(Tab::Dictionary);
    assert!(!keeper.held(), "switching back to Dictionary releases Wi-Fi");
    configured.show(Tab::Ai);
    assert!(keeper.held());
    drop(configured);
    assert!(!keeper.held(), "dropping card releases Wi-Fi");
}

#[test]
fn cloud_recap_posts_to_recap_endpoint_with_fingerprint_and_falls_back_cleanly() {
    use super::ai::{AiConfig, AiReply, ExplainInput, RecapInput};
    use crate::platform::wifi::{Keeper, tests::FakeRadio};
    use crate::screens::dictionary::{Languages, Tab, Tabs};

    let b = bench(|r| match r.path.as_str() {
        "/ai-recap/v1/recap" => match r.authorization.as_str() {
            "Bearer vrc-cloud-secret" => body(json!({
                "text": "### 前情回顾\n\n截至第三章：主角刚抵达港口。",
                "model": "global:deepseek-v4.1-flash",
                "mode": "cloud_full",
                "indexed_chapters": 2,
                "target_chapters": 2,
                "background_indexing": false
            })),
            "Bearer vrc-bad-401" => Http::Status(401),
            "Bearer vrc-quota-429" => Http::Status(429),
            "Bearer vrc-502" => Http::Status(502),
            "Bearer vrc-garbage" => Http::Ok(b"<html>bad</html>".to_vec()),
            _ => Http::Status(401),
        },
        _ => Http::Status(404),
    });

    let cloud_only = |key: &str| AiConfig {
        base_url: String::new(),
        api_key: String::new(),
        model: String::new(),
        recap_url: format!("{}/ai-recap/", b.server.base),
        recap_api_key: key.into(),
    };

    // 1. Cloud recap sends POST /ai-recap/v1/recap with fingerprint + Bearer token,
    // even when standard OpenAI base_url/api_key/model are empty.
    let recap_req = Request::AiRecap {
        config: cloud_only("vrc-cloud-secret"),
        input: RecapInput {
            book_fingerprint: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef".into(),
            book_title: "Harbour Tale".into(),
            book_author: "Author A".into(),
            chapter_title: Some("Chapter 3".into()),
            prior_chapters: vec!["Chapter 1".into(), "Chapter 2".into()],
            excerpt_before: "Strictly prior excerpt.".into(),
            reply_language: "Simplified Chinese (简体中文)".into(),
        },
    };
    let dbg = format!("{recap_req:?}");
    for secret in ["vrc-cloud-secret", &b.server.base, "Harbour Tale", "Strictly prior excerpt", "0123456789abcdef"] {
        assert!(!dbg.contains(secret), "Request::AiRecap Debug leaked {secret:?}: {dbg}");
    }
    let Ok(Answer::Ai(reply)) = b.ask(recap_req) else { panic!("expected cloud recap reply") };
    assert_eq!(
        reply,
        AiReply {
            text: "### 前情回顾\n\n截至第三章：主角刚抵达港口。".into(),
            model: "global:deepseek-v4.1-flash".into(),
        }
    );
    let sent = b.server.request(0);
    assert_eq!((sent.method.as_str(), sent.path.as_str()), ("POST", "/ai-recap/v1/recap"));
    assert_eq!(sent.authorization, "Bearer vrc-cloud-secret");
    let payload: serde_json::Value = serde_json::from_str(&sent.body).unwrap();
    assert_eq!(payload["book_fingerprint"], "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
    assert_eq!(payload["book_title"], "Harbour Tale");
    assert_eq!(payload["chapter_title"], "Chapter 3");
    assert_eq!(payload["prior_chapters"], json!(["Chapter 1", "Chapter 2"]));
    assert_eq!(payload["excerpt_before"], "Strictly prior excerpt.");

    // 2. Error mapping for cloud recap endpoint.
    let ask_cloud = |key: &str| {
        b.ask(Request::AiRecap {
            config: cloud_only(key),
            input: RecapInput {
                book_fingerprint: "fp".into(),
                book_title: "Book".into(),
                book_author: String::new(),
                chapter_title: None,
                prior_chapters: Vec::new(),
                excerpt_before: "Prior text.".into(),
                reply_language: "English".into(),
            },
        })
    };
    assert_eq!(ask_cloud("vrc-bad-401"), Err(Error::Unauthorized));
    assert_eq!(ask_cloud("vrc-quota-429"), Err(Error::QuotaExceeded));
    assert_eq!(ask_cloud("vrc-502"), Err(Error::Fetch(FetchError::Status(502))));
    assert_eq!(ask_cloud("vrc-garbage"), Err(Error::Unreadable));

    // 3. When only cloud recap is configured, Explain still returns NotConfigured with 0 hits
    // and Tab::Ai holds Wi-Fi only once recap mode begins.
    let hits_before = b.hits();
    let explain_res = b.ask(Request::AiExplain {
        config: cloud_only("vrc-cloud-secret"),
        input: ExplainInput {
            selection: "lantern".into(),
            surrounding: None,
            book_title: String::new(),
            book_author: String::new(),
            reply_language: "English".into(),
        },
    });
    assert_eq!(explain_res, Err(Error::NotConfigured));
    assert_eq!(b.hits(), hits_before);

    let radio = FakeRadio::new(false);
    let keeper = Arc::new(Keeper::new(radio, true));
    let auto_service =
        Service::for_test_auto(&b.server.base, Duration::from_secs(5), keeper.clone(), Duration::from_secs(5));
    let mut langs = Languages::for_test(None, None);
    langs.ai = cloud_only("vrc-cloud-secret");
    let mut tabs = Tabs::new(Tab::Ai, &auto_service, Waker::new(|| {}), langs, crate::i18n::L10n::default());
    assert!(!keeper.held(), "cloud-recap-only config must not wake Wi-Fi for unconfigured Explain");
    assert!(tabs.begin_recap());
    assert!(keeper.held(), "starting recap holds Wi-Fi when cloud recap is configured");
    drop(tabs);
    assert!(!keeper.held());
}
