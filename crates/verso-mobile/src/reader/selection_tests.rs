//! Reader session selection with handles: word select, dragging handles,
//! highlight creation and hit-testing, selective lifecycle clearing, and fixed
//! layouts.

use std::time::{Duration, Instant};

use super::tests::{Shelf, closed, laid_out, present, wait};
use super::*;
use crate::settings::Theme;

fn wait_annotations_ready(session: &ReaderSession) -> AnnotationsSnapshot {
    let deadline = Instant::now() + Duration::from_secs(20);
    loop {
        let _ = session.drain().unwrap();
        let snap = session.annotations().unwrap();
        if snap.ready && !snap.resolving {
            return snap;
        }
        assert!(Instant::now() < deadline, "timed out waiting for annotations ready; got {snap:?}");
        std::thread::sleep(Duration::from_millis(5));
    }
}

/// Starts a word selection at `(x, y)`, lifts the finger, and waits for
/// the engine reply.
fn try_word(session: &ReaderSession, x: i32, y: i32) -> Option<ReaderSelection> {
    if !session.start_selection(x, y).unwrap() {
        return None;
    }
    assert!(session.end_handle_drag().unwrap(), "the long-press touch ends");
    let deadline = Instant::now() + Duration::from_secs(5);
    loop {
        for event in session.drain().unwrap() {
            if let ReaderEvent::Selection { selection: Some(selection) } = event {
                return Some(selection);
            }
        }
        if !session.state.lock_unpoisoned().selection.busy() {
            return session.selection().unwrap();
        }
        assert!(Instant::now() < deadline, "selection at ({x}, {y}) timed out");
        std::thread::sleep(Duration::from_millis(1));
    }
}

/// Finds a word on the displayed page by probing the rendered text.
fn find_word(session: &ReaderSession) -> (i32, i32, ReaderSelection) {
    for y in (50..200).step_by(12) {
        for x in (50..340).step_by(16) {
            if let Some(selection) = try_word(session, x, y)
                && !selection.text.is_empty()
            {
                return (x, y, selection);
            }
        }
    }
    panic!("no word found on the displayed page");
}

#[test]
fn word_selection_drag_highlight_paints_hits_and_reopens() {
    let shelf = Shelf::new(&["selection.epub"]);
    let session = shelf.open("selection.epub");
    let (_layout, page0) = laid_out(&session);
    assert!(present(&session, &page0));
    wait_annotations_ready(&session);
    assert_eq!(session.selection().unwrap(), None);

    let (_x, _y, first) = find_word(&session);
    assert_eq!(first.generation, page0.generation);
    assert_eq!(first.page, page0.page);
    assert!(!first.text.is_empty());
    assert!(!first.rects.is_empty());
    assert!(first.can_save);
    assert_eq!(session.selection().unwrap(), Some(first.clone()));

    // Handle geometry follows the first/last rectangles and their RTL flags.
    let start = first.rects.first().unwrap();
    let end = first.rects.last().unwrap();
    let start_edge = if first.start_rtl { start.x + start.width } else { start.x };
    let start_anchor = if first.start_rtl { start_edge - 1 } else { start_edge + 1 };
    assert_eq!((first.start_handle.edge_x, first.start_handle.anchor_x), (start_edge, start_anchor));
    assert_eq!(first.start_handle.visible, first.start_visible);
    assert!(first.start_handle.above);
    let end_edge = if first.end_rtl { end.x } else { end.x + end.width };
    let end_anchor = if first.end_rtl { end_edge + 1 } else { end_edge - 1 };
    assert_eq!((first.end_handle.edge_x, first.end_handle.anchor_x), (end_edge, end_anchor));
    assert_eq!(first.end_handle.visible, first.end_visible);
    assert!(!first.end_handle.above);

    // Dragging the end handle extends the selection; repeated moves while a
    // request is in flight coalesce to the last point.
    assert!(session.begin_handle_drag(SelectionHandle::End).unwrap());
    for x in (200..=350).step_by(10) {
        assert!(session.drag_selection(x, 250).unwrap());
    }
    assert!(session.end_handle_drag().unwrap());
    let events = wait(
        &session,
        |event| matches!(event, ReaderEvent::Selection { selection: Some(s) } if s.text.len() > first.text.len()),
    );
    let extended = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            ReaderEvent::Selection { selection: Some(s) } if s.text.len() > first.text.len() => Some(s),
            _ => None,
        })
        .expect("extended selection event");
    assert!(extended.text.len() > first.text.len(), "drag extends the passage");
    assert_ne!(extended.end_position, first.end_position);
    assert!(!extended.rects.is_empty());

    // Saving the selection creates the highlight, clears the selection, paints
    // the page and bumps its revision.
    let before_pixels = session.pixels(page0.generation, page0.page, page0.part).unwrap().unwrap();
    let id = session
        .highlight_selection(HighlightStyle::Underline, HighlightColor::Blue, Some("  phone note  ".into()))
        .unwrap()
        .expect("highlight created from the selection");
    assert_eq!(session.selection().unwrap(), None, "successful highlight clears the selection");
    let mut cleared = false;
    let mut saved = false;
    let mut repainted: Option<ReaderPage> = None;
    let deadline = Instant::now() + Duration::from_secs(20);
    while !cleared || !saved || repainted.is_none() {
        for event in session.drain().unwrap() {
            match event {
                ReaderEvent::Selection { selection: None } => cleared = true,
                ReaderEvent::AnnotationsSaved => saved = true,
                ReaderEvent::Page { page } if page.page == page0.page && page.revision > page0.revision => {
                    repainted = Some(page);
                }
                _ => {}
            }
        }
        assert!(
            Instant::now() < deadline,
            "timed out waiting for clear/save/repaint: cleared={cleared} saved={saved} repainted={repainted:?}"
        );
        std::thread::sleep(Duration::from_millis(5));
    }
    let repainted = repainted.unwrap();
    assert!(present(&session, &repainted));
    let after_pixels = session.pixels(repainted.generation, repainted.page, repainted.part).unwrap().unwrap();
    assert_ne!(before_pixels.rgba, after_pixels.rgba, "the highlight paints on the page");

    let hit = extended.rects.first().unwrap();
    let (hx, hy) = (hit.x + hit.width / 2, hit.y + hit.height / 2);
    assert_eq!(session.annotation_at(hx, hy).unwrap(), Some(id.clone()));
    assert_eq!(session.tap(hx, hy).unwrap(), ReaderTap::Highlight { id: id.clone() });
    assert_eq!(session.annotation_at(1, 1).unwrap(), None);
    assert_eq!(session.tap(1, 1).unwrap(), ReaderTap::None);

    // Reopening keeps the highlight at the same text and range.
    session.close_book().unwrap();
    assert!(closed(&session).contains(&ReaderEvent::Closed { saved: true }));
    let reopened = shelf.open("selection.epub");
    let (_layout2, _page2) = laid_out(&reopened);
    let snap = wait_annotations_ready(&reopened);
    assert_eq!(snap.items.len(), 1);
    let item = &snap.items[0];
    assert_eq!(item.id, id);
    assert_eq!(item.kind, AnnotationKind::Highlight);
    assert_eq!(item.style, HighlightStyle::Underline);
    assert_eq!(item.color, HighlightColor::Blue);
    assert_eq!(item.quotation, extended.text);
    assert_eq!(item.start_position, extended.start_position);
    assert_eq!(item.end_position, extended.end_position);
    assert_eq!(item.note, Some("phone note".into()));
    assert_eq!(item.page, Some(page0.page));
    assert_eq!(reopened.selection().unwrap(), None);
    reopened.close_book().unwrap();
    assert!(closed(&reopened).contains(&ReaderEvent::Closed { saved: true }));
}

#[test]
fn turning_relayout_resize_and_close_clear_the_selection() {
    let shelf = Shelf::new(&["selection.epub"]);
    let session = shelf.open("selection.epub");
    let (layout, page0) = laid_out(&session);
    assert!(layout.pages > 1);
    assert!(present(&session, &page0));
    wait_annotations_ready(&session);

    let (x, y, _) = find_word(&session);
    assert!(session.selection().unwrap().is_some());
    assert!(session.turn(true).unwrap());
    let events = wait(&session, |event| matches!(event, ReaderEvent::Page { page } if page.page == page0.page + 1));
    assert!(
        events.iter().any(|e| matches!(e, ReaderEvent::Selection { selection: None })),
        "turning clears the selection and emits None: {events:?}"
    );
    let next = events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            ReaderEvent::Page { page } if page.page == page0.page + 1 => Some(page),
            _ => None,
        })
        .expect("the next page is drawn");
    assert!(present(&session, &next));
    assert!(session.start_selection(x, y).unwrap());
    assert!(session.clear_selection().unwrap());
    let _ = session.drain().unwrap();
    std::thread::sleep(Duration::from_millis(30));
    let late = session.drain().unwrap();
    assert!(!late.iter().any(|e| matches!(e, ReaderEvent::Selection { selection: Some(_) })));
    assert_eq!(session.selection().unwrap(), None);

    // Relayout (theme change) clears an active selection.
    let (_x, _y, _) = find_word(&session);
    assert!(session.selection().unwrap().is_some());
    let mut settings = shelf.app.settings().unwrap();
    settings.theme = Theme::Sepia;
    shelf.app.update_settings(settings).unwrap();
    assert!(session.settings_changed().unwrap());
    let events = wait(&session, |event| matches!(event, ReaderEvent::Selection { selection: None }));
    assert!(events.iter().any(|e| matches!(e, ReaderEvent::Selection { selection: None })));
    assert_eq!(session.selection().unwrap(), None);
    let (_sepia, first) = laid_out(&session);
    assert!(present(&session, &first));

    // Resize clears an active selection too.
    let (_x, _y, _) = find_word(&session);
    assert!(session.selection().unwrap().is_some());
    session.resize(ReaderScreen { width: 600, height: 400, dpi: 160 }).unwrap();
    let events = wait(&session, |event| matches!(event, ReaderEvent::Selection { selection: None }));
    assert!(events.iter().any(|e| matches!(e, ReaderEvent::Selection { selection: None })));
    assert_eq!(session.selection().unwrap(), None);
    let (_landscape, first) = laid_out(&session);
    assert!(present(&session, &first));

    // Closing clears an active selection before Closed.
    let (_x, _y, _) = find_word(&session);
    assert!(session.selection().unwrap().is_some());
    session.close_book().unwrap();
    let events = closed(&session);
    assert!(events.iter().any(|e| matches!(e, ReaderEvent::Selection { selection: None })));
}

#[test]
fn touch_holds_the_selection_and_release_is_consumed_once() {
    let shelf = Shelf::new(&["selection.epub"]);
    let session = shelf.open("selection.epub");
    let (_layout, page0) = laid_out(&session);
    assert!(present(&session, &page0));
    wait_annotations_ready(&session);

    let (x, y, _first) = find_word(&session);
    // A long press selects its word while the finger still holds it: the
    // snapshot cannot be saved and saving is refused.
    assert!(session.start_selection(x, y).unwrap());
    let deadline = Instant::now() + Duration::from_secs(5);
    let held = loop {
        let events = session.drain().unwrap();
        let event = events.into_iter().find_map(|event| match event {
            ReaderEvent::Selection { selection: Some(selection) } if !selection.text.is_empty() => Some(selection),
            _ => None,
        });
        if event.is_some() {
            break event;
        }
        let snapshot = session.selection().unwrap();
        if snapshot.as_ref().is_some_and(|s| !s.text.is_empty()) {
            break snapshot;
        }
        assert!(Instant::now() < deadline, "timed out waiting for the long-press word");
        std::thread::sleep(Duration::from_millis(2));
    }
    .expect("long-press selection");
    assert!(!held.can_save, "touch holds the selection");
    assert_eq!(
        session.highlight_selection(HighlightStyle::Highlight, HighlightColor::Yellow, None).unwrap(),
        None,
        "no highlight while the touch holds the selection"
    );
    assert!(session.drag_selection(x + 30, y).unwrap(), "moving while pressed extends the word");
    let end_events = {
        assert!(session.end_handle_drag().unwrap());
        assert!(!session.end_handle_drag().unwrap(), "one touch has one release");
        wait(&session, |event| matches!(event, ReaderEvent::Selection { selection: Some(s) } if s.can_save))
    };
    let released = end_events
        .into_iter()
        .rev()
        .find_map(|event| match event {
            ReaderEvent::Selection { selection: Some(s) } if s.can_save => Some(s),
            _ => None,
        })
        .expect("released selection");
    assert!(!released.text.is_empty());
    assert!(
        session.state.lock_unpoisoned().take_released_for_test().is_none(),
        "the phone's touch handling consumed the release once"
    );
    assert!(
        session.highlight_selection(HighlightStyle::Highlight, HighlightColor::Yellow, None).unwrap().is_some(),
        "a released selection saves"
    );
    assert_eq!(session.selection().unwrap(), None);
    session.close_book().unwrap();
    assert!(closed(&session).contains(&ReaderEvent::Closed { saved: true }));
}

#[test]
fn fixed_layout_books_refuse_selection_gracefully() {
    let shelf = Shelf::new(&["comic.cbz"]);
    let session = shelf.open("comic.cbz");
    let (layout, page0) = laid_out(&session);
    assert!(layout.fixed);
    assert!(present(&session, &page0));
    assert_eq!(session.selection().unwrap(), None);
    assert!(!session.start_selection(120, 120).unwrap());
    assert_eq!(session.selection().unwrap(), None);
    assert!(!session.begin_handle_drag(SelectionHandle::Start).unwrap());
    assert!(!session.begin_handle_drag(SelectionHandle::End).unwrap());
    assert!(!session.drag_selection(120, 120).unwrap());
    assert!(!session.end_handle_drag().unwrap());
    assert!(!session.clear_selection().unwrap());
    assert_eq!(session.highlight_selection(HighlightStyle::Highlight, HighlightColor::Yellow, None).unwrap(), None);
    assert_eq!(session.annotation_at(120, 120).unwrap(), None);
    let events = session.drain().unwrap();
    assert!(
        !events.iter().any(|event| matches!(event, ReaderEvent::Selection { .. })),
        "no selection events on a fixed layout: {events:?}"
    );
    session.close_book().unwrap();
    assert!(closed(&session).contains(&ReaderEvent::Closed { saved: true }));
}
