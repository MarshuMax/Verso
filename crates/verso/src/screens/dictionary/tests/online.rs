//! Wikipedia on the card: asking once per word, matches, misses, errors
//! and late replies.

use super::*;

#[test]
fn tabs_ask_when_first_shown_and_once_per_word() {
    let (root, store) = fixture();
    let t = Theme::for_dpi(300);
    let screen = Rect::new(0, 0, 1272, 1696);
    let worker = Rc::new(Worker::new(store, Waker::new(|| {})));
    let server = online();
    let service = Service::for_test(&server.base, Duration::from_secs(5), Box::new(|| Ok(Link::Connected)));
    let tabs = |tab, translate| {
        Tabs::new(tab, &service, Waker::new(|| {}), Languages::for_test(None, translate), L10n::default())
    };
    let hits = || server.requests.lock().unwrap().len();
    let go = |lookup: &mut Lookup, tab| {
        let p = lookup.tab_point(tab);
        tap(lookup, p, &t, screen);
        assert_eq!(lookup.tabs.current(), tab);
        answered(lookup, &t, screen);
    };
    let mut lookup =
        Lookup::new("boxes", worker.clone(), &t, screen, None, Default::default(), tabs(Tab::Dictionary, Some("de")));
    wait(&mut lookup, &t, screen);
    let mut text = TextRenderer::new();
    draw_hints(&mut lookup, &t, screen, &mut text);
    let swipe = Gesture::Swipe { dir: Direction::Left, from: screen.center(), to: screen.center() };
    cx(&t, screen, |cx| lookup.on_gesture(&swipe, cx));
    draw_hints(&mut lookup, &t, screen, &mut text);
    assert_eq!((lookup.pager.page, hits()), (1, 0), "Dictionary stays offline");
    let (compact, request) = (lookup.rect(&t), lookup.request);
    // Wikipedia asks, and grows the card; Dictionary comes back as it was.
    go(&mut lookup, Tab::Wikipedia);
    assert_eq!(hits(), 1);
    assert_eq!(online_text(&lookup, &t), "First match\nSecond match");
    assert_eq!(lookup.rect(&t).h, 1696 * 4 / 5);
    capture(&mut lookup, &t, screen, "wikipedia");
    draw_hints(&mut lookup, &t, screen, &mut text);
    go(&mut lookup, Tab::Dictionary);
    draw_hints(&mut lookup, &t, screen, &mut text);
    assert_eq!((lookup.rect(&t), lookup.request, lookup.pager.page), (compact, request, 1));
    go(&mut lookup, Tab::Translate);
    assert_eq!((lookup.rect(&t), hits()), (compact, 2));
    assert!(online_text(&lookup, &t).starts_with("Übersetzung"));
    capture(&mut lookup, &t, screen, "translate");
    // Seen before: no request.
    go(&mut lookup, Tab::Wikipedia);
    go(&mut lookup, Tab::Translate);
    go(&mut lookup, Tab::Wikipedia);
    assert_eq!(hits(), 2);
    // An edited query is a step, asked only on the tab shown; tabs hide while typing.
    cx(&t, screen, |cx| {
        lookup.start_editing();
        lookup.place(&t);
        assert_eq!(lookup.tabs.rect(), Rect::default());
        lookup.on_text_input(&TextInput::Clear, cx);
        lookup.on_text_input(&TextInput::Insert("fox".into()), cx);
        lookup.on_text_input(&TextInput::Submit, cx);
    });
    answered(&mut lookup, &t, screen);
    assert_eq!((lookup.depth(), hits(), lookup.tabs.current()), (1, 3, Tab::Wikipedia));
    assert!(!lookup.asked && lookup.request == request, "the dictionaries weren't asked");
    assert_eq!(server.requests.lock().unwrap()[2].param("srsearch").as_deref(), Some("fox"));
    lookup.place(&t);
    go(&mut lookup, Tab::Dictionary);
    wait(&mut lookup, &t, screen);
    assert_eq!(lookup.state, State::NoResult);
    // ← returns to the tab the word was on, without asking again.
    lookup.place(&t);
    let back = lookup.back.rect().center();
    tap(&mut lookup, back, &t, screen);
    assert_eq!((lookup.tabs.current(), lookup.query.as_str()), (Tab::Wikipedia, "boxes"));
    assert!(!lookup.tabs.waiting() && !online_text(&lookup, &t).is_empty());
    go(&mut lookup, Tab::Dictionary);
    wait(&mut lookup, &t, screen);
    draw_hints(&mut lookup, &t, screen, &mut text);
    assert_eq!(lookup.pager.page, 1);
    assert_eq!(hits(), 3);
    // Opened on Wikipedia, the dictionaries wait. Without a language chosen,
    // Translate asks for one and sends nothing.
    let mut lookup =
        Lookup::new("boxes", worker.clone(), &t, screen, None, Default::default(), tabs(Tab::Wikipedia, None));
    assert!(!lookup.asked);
    answered(&mut lookup, &t, screen);
    go(&mut lookup, Tab::Translate);
    draw_hints(&mut lookup, &t, screen, &mut text);
    assert_eq!(lookup.list.as_ref().unwrap().rows[0].label, "English");
    assert_eq!(hits(), 4);
    go(&mut lookup, Tab::Dictionary);
    wait(&mut lookup, &t, screen);
    assert_eq!(lookup.matches.len(), 13);
    // Left before its answer, a request is cancelled (it holds Wi-Fi too)
    // and asked again if its tab shows again.
    let mut lookup =
        Lookup::new("fox", worker.clone(), &t, screen, None, Default::default(), tabs(Tab::Dictionary, None));
    let p = lookup.tab_point(Tab::Wikipedia);
    tap(&mut lookup, p, &t, screen);
    assert!(lookup.tabs.wikipedia().waiting());
    let p = lookup.tab_point(Tab::Dictionary);
    tap(&mut lookup, p, &t, screen);
    assert!(lookup.tabs.wikipedia().is_unasked());
    worker.flush().unwrap();
    drop(lookup);
    drop(worker);
    let _ = fs::remove_dir_all(root);
}

#[test]
fn wikipedia_opens_a_clear_match_and_switches_matches_and_languages() {
    let t = Theme::for_dpi(300);
    let screen = Rect::new(0, 0, 1272, 1696);
    let (server, connected) = (wikipedias(), Arc::new(AtomicU64::new(2)));
    let hits = || server.requests.lock().unwrap().len();
    let mut text = TextRenderer::new();
    let mut lookup = wikipedia_card("usa", &server, &connected, &t, screen);
    answered(&mut lookup, &t, screen);
    let ends = |lookup: &Lookup, language: &str, code: &str, title: &str| {
        let end = format!("\nhttps://{code}.wikipedia.org/wiki/{title}\nWikipedia · {language} · CC BY-SA 4.0");
        online_text(lookup, &t).ends_with(&end)
    };
    assert!(online_text(&lookup, &t).starts_with("United States\nRedirected from “USA”\nAbout United States."));
    assert!(ends(&lookup, "English", "en", "United_States"));
    // Headings keep with their text, and the rest is laid out while idle.
    let kept = lookup
        .tabs
        .content(&t, L10n::default())
        .iter()
        .filter(|b| matches!(b, StyledBlock::Paragraph(p) if p.keep))
        .count();
    assert_eq!(kept, 3, "two headings, and the address with the license");
    draw_hints(&mut lookup, &t, screen, &mut text);
    assert!(lookup.pager.incomplete && lookup.paginating());
    while lookup.paginating() {
        lookup.on_idle(&mut text);
    }
    assert!(lookup.pager.pages > 2 && !lookup.busy());
    capture(&mut lookup, &t, screen, "wikipedia-article");
    // The article's words can't be looked up.
    let body = lookup.body;
    tap(&mut lookup, crate::geom::Point::new(body.x + t.mm(3.0), body.y + t.mm(2.0)), &t, screen);
    draw_hints(&mut lookup, &t, screen, &mut text);
    assert_eq!((lookup.depth(), hits()), (0, 2));
    // Another match opens on its first page; one seen before isn't asked for again.
    let swipe = Gesture::Swipe { dir: Direction::Left, from: screen.center(), to: screen.center() };
    cx(&t, screen, |cx| lookup.on_gesture(&swipe, cx));
    let other = |lookup: &mut Lookup, row: usize| {
        let p = lookup.other_matches.rect().center();
        tap(lookup, p, &t, screen);
        let shown = choices(lookup);
        capture(lookup, &t, screen, "wikipedia-matches");
        let p = lookup.choice_point(row);
        tap(lookup, p, &t, screen);
        assert!(lookup.chooser.is_none());
        answered(lookup, &t, screen);
        draw_hints(lookup, &t, screen, &mut TextRenderer::new());
        shown
    };
    let row = |label: &str, note: &str| (label.to_string(), note.to_string());
    let rows = other(&mut lookup, 2);
    assert_eq!(rows, [row("United States", "Current"), row("Gone", ""), row("USA Today", "")]);
    assert_eq!((hits(), lookup.pager.page), (3, 0));
    assert!(ends(&lookup, "English", "en", "USA_Today") && !online_text(&lookup, &t).contains("Redirected"));
    assert_eq!(other(&mut lookup, 0)[2], row("USA Today", "Current"));
    assert!(hits() == 3 && ends(&lookup, "English", "en", "United_States"));
    // Nothing to retry for an article that's gone; the others are still there.
    other(&mut lookup, 1);
    assert!(online_text(&lookup, &t).starts_with("No article found"));
    assert!(!lookup.retry_shown());
    other(&mut lookup, 0);
    // Another language looks the words up again and is the card's from now on.
    submit(&mut lookup, "mercury", &t, screen);
    answered(&mut lookup, &t, screen);
    let before = hits();
    let p = lookup.edition_point();
    tap(&mut lookup, p, &t, screen);
    assert_eq!(choices(&lookup)[..3], [row("French", "This book"), row("English", "Chosen"), row("Afrikaans", "")]);
    capture(&mut lookup, &t, screen, "wikipedia-languages");
    let p = lookup.choice_point(0);
    let event = tap(&mut lookup, p, &t, screen);
    assert!(matches!(event, Some(LookupEvent::Edition(e)) if e.code() == "fr"));
    answered(&mut lookup, &t, screen);
    assert_eq!(hits(), before + 1);
    assert!(server.requests.lock().unwrap().last().unwrap().path.starts_with("/fr/"));
    // The chain's earlier article was English.
    let back = lookup.back.rect().center();
    tap(&mut lookup, back, &t, screen);
    answered(&mut lookup, &t, screen);
    assert!(ends(&lookup, "French", "fr", "United_States"));
}

#[test]
fn wikipedia_lists_matches_and_reports_misses_and_errors() {
    let (server, link) = (wikipedias(), Arc::new(AtomicU64::new(0)));
    let hits = || server.requests.lock().unwrap().len();
    for (w, h, dpi) in [(1272, 1696, 300), (800, 600, 167)] {
        let (t, screen) = (Theme::for_dpi(dpi), Rect::new(0, 0, w, h));
        let sent = hits();
        let retry = |lookup: &mut Lookup| {
            let p = lookup.retry.rect().center();
            tap(lookup, p, &t, screen);
            answered(lookup, &t, screen);
            draw_hints(lookup, &t, screen, &mut TextRenderer::new());
        };
        link.store(0, Ordering::Relaxed);
        let mut lookup = wikipedia_card("mercury", &server, &link, &t, screen);
        answered(&mut lookup, &t, screen);
        draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
        assert!(online_text(&lookup, &t).starts_with("Wi-Fi is off") && lookup.retry_shown());
        assert!(
            lookup
                .body
                .intersect(&lookup.retry.rect())
                .is_none_or(|r| r.y >= lookup.body.y + lookup.text_height.unwrap())
        );
        assert!(lookup.sheet.rect().contains_rect(&lookup.retry.rect()) && !lookup.busy());
        capture(&mut lookup, &t, screen, "wikipedia-offline");
        link.store(1, Ordering::Relaxed);
        retry(&mut lookup);
        assert!(online_text(&lookup, &t).starts_with("Wi-Fi is still connecting") && lookup.retry_shown());
        assert_eq!(hits(), sent, "nothing is sent without Wi-Fi");
        link.store(2, Ordering::Relaxed);
        // Submitting the same words is a retry too.
        submit(&mut lookup, "mercury", &t, screen);
        answered(&mut lookup, &t, screen);
        draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
        assert_eq!((hits(), lookup.depth()), (sent + 1, 0));
        assert!(!lookup.retry_shown() && !lookup.busy());
        let list = lookup.list.as_ref().unwrap();
        let per_page = list.paging().range(0).len();
        assert!(per_page >= 2 && lookup.paged && lookup.body.contains_rect(&list.row_rect(per_page - 1)));
        capture(&mut lookup, &t, screen, "wikipedia-list");
        // The list keeps its page while another tab shows.
        let swipe = Gesture::Swipe { dir: Direction::Left, from: screen.center(), to: screen.center() };
        cx(&t, screen, |cx| lookup.on_gesture(&swipe, cx));
        for tab in [Tab::Translate, Tab::Wikipedia] {
            let p = lookup.tab_point(tab);
            tap(&mut lookup, p, &t, screen);
            draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
        }
        assert_eq!(lookup.pager.page, 1);
        let p = lookup.list_point(0);
        tap(&mut lookup, p, &t, screen);
        answered(&mut lookup, &t, screen);
        draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
        assert!(online_text(&lookup, &t).starts_with(&format!("Mercury ({per_page})\nAbout Mercury")));
        assert_eq!((hits(), lookup.pager.page), (sent + 2, 0));
        // Back from it to the matches.
        let p = lookup.other_matches.rect().center();
        tap(&mut lookup, p, &t, screen);
        assert_eq!(choices(&lookup)[per_page].1, "Current");
        let divider = lookup.divider;
        let p = lookup.choice_point(0);
        tap(&mut lookup, p, &t, screen);
        answered(&mut lookup, &t, screen);
        assert!(online_text(&lookup, &t).starts_with("Mercury (0)"));
        // Nothing found: edit or pick another language, but no Retry.
        submit(&mut lookup, "nothing", &t, screen);
        answered(&mut lookup, &t, screen);
        draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
        assert!(online_text(&lookup, &t).starts_with("No article found"));
        assert!(lookup.edit_row() && !lookup.retry_shown());
        capture(&mut lookup, &t, screen, "wikipedia-miss");
        // The languages take the query field's place.
        let p = lookup.edition_point();
        tap(&mut lookup, p, &t, screen);
        assert!(lookup.chooser.is_some() && lookup.divider == divider, "{} != {divider}", lookup.divider);
    }
}

#[test]
fn a_late_wikipedia_reply_never_replaces_newer_words_or_languages() {
    let t = Theme::for_dpi(300);
    let screen = Rect::new(0, 0, 1272, 1696);
    let (server, link) = (wikipedias(), Arc::new(AtomicU64::new(2)));
    let searched = || {
        let requests = server.requests.lock().unwrap();
        requests.iter().filter(|r| r.param("srsearch").is_some()).count()
    };
    let arrived = |count| {
        let deadline = Instant::now() + Duration::from_secs(5);
        while searched() < count {
            assert!(Instant::now() < deadline);
            std::thread::yield_now();
        }
        // It's in the card's mailbox, or about to be.
        std::thread::sleep(Duration::from_millis(50));
    };
    let mut lookup = wikipedia_card("usa", &server, &link, &t, screen);
    arrived(1);
    submit(&mut lookup, "mercury", &t, screen);
    arrived(2);
    answered(&mut lookup, &t, screen);
    assert!(online_text(&lookup, &t).starts_with("Mercury (0)\n"), "the list, not the article");
    // Back asks again: the first reply never counted.
    let back = lookup.back.rect().center();
    tap(&mut lookup, back, &t, screen);
    arrived(3);
    let p = lookup.edition_point();
    tap(&mut lookup, p, &t, screen);
    let p = lookup.choice_point(0);
    tap(&mut lookup, p, &t, screen);
    answered(&mut lookup, &t, screen);
    assert!(online_text(&lookup, &t).ends_with("Wikipedia · French · CC BY-SA 4.0"));
}

#[test]
fn a_folded_wikipedia_grows_for_a_long_error_without_expanding_the_card() {
    let (t, screen) = (Theme::for_dpi(167), Rect::new(0, 0, 600, 800));
    let error = r#"{"error":{"code":"internal_api_error_Wikimedia\\RequestTimeout\\RequestTimeoutException"}}"#;
    let server = Server::answering(move |_| Http::Ok(error.into()));
    let mut lookup = wikipedia_card("usa", &server, &Arc::new(AtomicU64::new(2)), &t, screen);
    lookup.place(&t);
    let fold = lookup.expand_point();
    tap(&mut lookup, fold, &t, screen);
    answered(&mut lookup, &t, screen);
    draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
    assert!(lookup.grew && !lookup.folded && !lookup.expanded);
}

#[test]
fn ai_tab_explains_handles_unconfigured_errors_and_retries() {
    use crate::online::ai::AiConfig;
    let (t, screen) = (Theme::for_dpi(300), Rect::new(0, 0, 1272, 1696));
    let mode = Arc::new(AtomicU64::new(0));
    let m = mode.clone();
    let server = Server::answering(move |r| {
        assert_eq!(r.path, "/v1/chat/completions");
        match m.load(Ordering::Relaxed) {
            0 => Http::Ok(
                serde_json::json!({
                    "model": "gpt-5-mini",
                    "choices": [{"message": {"content": "### Summary\n**Key idea**: concise answer.\n- Bullet one"}}]
                })
                .to_string()
                .into_bytes(),
            ),
            1 => Http::Status(401),
            _ => Http::Status(503),
        }
    });
    let link = Arc::new(AtomicU64::new(2));

    // 1. Unconfigured AI tab shows friendly setup guidance, sends 0 HTTP requests, no Retry button.
    let mut unconfigured = online_card(
        Tab::Ai,
        "lantern",
        &server,
        &link,
        Duration::from_secs(5),
        Languages::for_test(None, None),
        &t,
        screen,
    );
    answered(&mut unconfigured, &t, screen);
    draw_hints(&mut unconfigured, &t, screen, &mut TextRenderer::new());
    assert_eq!(server.paths().len(), 0);
    assert!(!unconfigured.retry_shown());
    let text = online_text(&unconfigured, &t);
    assert!(text.contains("Settings") && text.contains("Wi-Fi transfer"), "{text}");

    // 2. Configured AI tab sends explain request and renders clean Markdown blocks without raw ** / ###.
    let mk_langs = || {
        let mut langs = Languages::for_test(None, None);
        langs.ai = AiConfig {
            base_url: format!("{}/v1", server.base),
            api_key: "sk-card-test".into(),
            model: "gpt-5-mini".into(),
            recap_url: String::new(),
            recap_api_key: String::new(),
        };
        langs.book_title = "Harbour Notes".into();
        langs.surrounding = Some("The lantern burned through the fog.".into());
        langs
    };
    let mut lookup = online_card(Tab::Ai, "lantern", &server, &link, Duration::from_secs(5), mk_langs(), &t, screen);
    answered(&mut lookup, &t, screen);
    draw_hints(&mut lookup, &t, screen, &mut TextRenderer::new());
    assert_eq!(server.paths().len(), 1);
    let rendered = online_text(&lookup, &t);
    assert!(rendered.contains("Summary") && rendered.contains("Key idea: concise answer."), "{rendered}");
    assert!(rendered.contains("Bullet one"), "{rendered}");
    assert!(!rendered.contains("**") && !rendered.contains("###"), "raw markdown leaked: {rendered}");

    // 3. HTTP 401 -> non-retryable auth error; HTTP 503 -> retryable error, Retry succeeds.
    mode.store(1, Ordering::Relaxed);
    let mut unauth = online_card(Tab::Ai, "lantern", &server, &link, Duration::from_secs(5), mk_langs(), &t, screen);
    answered(&mut unauth, &t, screen);
    draw_hints(&mut unauth, &t, screen, &mut TextRenderer::new());
    assert!(!unauth.retry_shown());
    assert!(online_text(&unauth, &t).contains("API key"), "{}", online_text(&unauth, &t));

    mode.store(2, Ordering::Relaxed);
    let mut transient = online_card(Tab::Ai, "lantern", &server, &link, Duration::from_secs(5), mk_langs(), &t, screen);
    answered(&mut transient, &t, screen);
    draw_hints(&mut transient, &t, screen, &mut TextRenderer::new());
    assert!(transient.retry_shown());
    mode.store(0, Ordering::Relaxed);
    let p = transient.retry.rect().center();
    tap(&mut transient, p, &t, screen);
    answered(&mut transient, &t, screen);
    draw_hints(&mut transient, &t, screen, &mut TextRenderer::new());
    assert!(!transient.retry_shown());
    assert!(online_text(&transient, &t).contains("Key idea: concise answer."));
}

#[test]
fn recap_card_handles_empty_start_of_book_and_delivers_anti_spoiler_recap() {
    use crate::document::RecapExcerpt;
    use crate::online::ai::AiConfig;
    let (t, screen) = (Theme::for_dpi(300), Rect::new(0, 0, 1272, 1696));
    let server = Server::answering(|r| {
        assert_eq!(r.path, "/v1/chat/completions");
        Http::Ok(
            serde_json::json!({
                "model": "gemini-2.5-flash",
                "choices": [{"message": {"content": "Previously: the ferry left port."}}]
            })
            .to_string()
            .into_bytes(),
        )
    });
    let service = Service::for_test(&server.base, Duration::from_secs(5), Box::new(|| Ok(Link::Connected)));
    let store = Store::at(std::env::temp_dir().join(format!("verso-recap-card-{}", std::process::id())));
    let worker = Rc::new(Worker::new(store, Waker::new(|| {})));

    let mk_langs = || {
        let mut langs = Languages::for_test(None, None);
        langs.ai = AiConfig {
            base_url: format!("{}/v1", server.base),
            api_key: "sk-recap-key".into(),
            model: "gemini-2.5-flash".into(),
            recap_url: String::new(),
            recap_api_key: String::new(),
        };
        langs.book_title = "The Ferry".into();
        langs
    };

    // Unconfigured recap does not ask the book thread to extract anything.
    let uncfg_tabs = Tabs::new(Tab::Ai, &service, Waker::new(|| {}), Languages::for_test(None, None), L10n::default());
    let (mut uncfg_card, needs_extract) =
        Lookup::recap(worker.clone(), &t, screen, Default::default(), uncfg_tabs, L10n::default());
    assert!(!needs_extract);
    draw_hints(&mut uncfg_card, &t, screen, &mut TextRenderer::new());
    assert!(online_text(&uncfg_card, &t).contains("Settings"));

    // Start of book (empty prior text) -> friendly message, 0 network requests.
    let tabs = Tabs::new(Tab::Ai, &service, Waker::new(|| {}), mk_langs(), L10n::default());
    let (mut card, needs_extract) =
        Lookup::recap(worker.clone(), &t, screen, Default::default(), tabs, L10n::default());
    assert!(needs_extract);
    assert!(card.busy());
    card.deliver_recap_context(Ok(RecapExcerpt::default()));
    draw_hints(&mut card, &t, screen, &mut TextRenderer::new());
    assert!(!card.busy());
    assert_eq!(server.paths().len(), 0);
    assert!(online_text(&card, &t).contains("Nothing to recap yet"), "{}", online_text(&card, &t));

    // Mid-book excerpt -> sends recap request and displays response.
    let tabs = Tabs::new(Tab::Ai, &service, Waker::new(|| {}), mk_langs(), L10n::default());
    let (mut card, needs_extract) = Lookup::recap(worker, &t, screen, Default::default(), tabs, L10n::default());
    assert!(needs_extract);
    card.deliver_recap_context(Ok(RecapExcerpt {
        text_before: "Chapter 1 text strictly before cutoff.".into(),
        prior_chapters: vec!["Chapter 1".into()],
        current_chapter: Some("Chapter 2".into()),
    }));
    answered(&mut card, &t, screen);
    draw_hints(&mut card, &t, screen, &mut TextRenderer::new());
    assert_eq!(server.paths().len(), 1);
    assert!(online_text(&card, &t).contains("Previously: the ferry left port."));
}
