//! Fixed-page rendering (PDF and comic): shared defaults, per-book overrides
//! and reset, manual/auto crop, contrast, inversion, stale-tile rejection,
//! and reading-settings reset keeping per-book choices.

use verso_core::lock::MutexExt;

use super::tests::{Shelf, closed, endings, flushed, laid_out, present};
use crate::settings::{FixedCrop, FixedFit, FixedPageView, fixed_page_limits};

#[test]
fn shared_defaults_per_book_override_and_reset() {
    let shelf = Shelf::new(&["text.pdf", "comic.cbz"]);

    // Fresh defaults are Page, Off crop, 4% trim, 100% contrast, invert off.
    let limits = fixed_page_limits();
    assert_eq!((limits.trim.min, limits.trim.max, limits.trim.default), (0, 24, 4));
    assert_eq!((limits.contrast.min, limits.contrast.max, limits.contrast.default), (60, 180, 100));

    let session = shelf.open("text.pdf");
    let (layout, first) = laid_out(&session);
    assert!(layout.fixed);
    assert_eq!(layout.fixed_view, Some(FixedPageView::default()));
    assert!(!layout.fixed_customized);
    assert_eq!(layout.background_color, 0xFFFF_FFFF);
    assert!(present(&session, &first));

    // Changing shared defaults updates an uncustomized open PDF live.
    let mut settings = shelf.app.settings().unwrap();
    settings.fixed_view = FixedPageView {
        fit: FixedFit::Width,
        crop: FixedCrop::Auto,
        contrast: 140,
        invert: true,
        ..FixedPageView::default()
    };
    let shared_view = settings.fixed_view;
    shelf.app.update_settings(settings).unwrap();
    assert!(session.settings_changed().unwrap());

    let (updated, page_after_default) = laid_out(&session);
    assert!(updated.generation > layout.generation, "view change bumps generation");
    assert_eq!(updated.fixed_view, Some(shared_view));
    assert!(!updated.fixed_customized);
    assert_eq!(updated.background_color, 0xFF00_0000);
    assert_eq!(updated.text_color, 0xFFFF_FFFF);

    // Stale tiles from the old generation are rejected and cannot be presented.
    assert!(session.pixels(first.generation, first.page, first.part).unwrap().is_none());
    assert!(!present(&session, &first));
    assert!(present(&session, &page_after_default));

    // Pixels of the inverted page have opaque black margins.
    let inv_pixels = session
        .pixels(page_after_default.generation, page_after_default.page, page_after_default.part)
        .unwrap()
        .expect("inverted page pixels");
    assert_eq!(&inv_pixels.rgba[0..4], &[0, 0, 0, 255]);

    // Customize this PDF only with Manual crop, normal polarity, and Page fit.
    let custom = FixedPageView {
        fit: FixedFit::Page,
        crop: FixedCrop::Manual,
        crop_left: 10,
        crop_top: 12,
        crop_right: 8,
        crop_bottom: 6,
        contrast: 120,
        invert: false,
        ..FixedPageView::default()
    };
    assert!(session.set_fixed_view(custom).unwrap());
    let (custom_layout, custom_page) = laid_out(&session);
    assert!(custom_layout.generation > updated.generation);
    assert_eq!(custom_layout.fixed_view, Some(custom));
    assert!(custom_layout.fixed_customized);
    assert_eq!(custom_layout.background_color, 0xFFFF_FFFF);
    assert!(
        session
            .pixels(page_after_default.generation, page_after_default.page, page_after_default.part)
            .unwrap()
            .is_none()
    );
    assert!(!present(&session, &page_after_default));
    assert!(present(&session, &custom_page));
    assert!(flushed(&session));

    // Reopening keeps the per-book override and ignores a later shared default change.
    session.close_book().unwrap();
    closed(&session);
    let mut settings = shelf.app.settings().unwrap();
    settings.fixed_view = FixedPageView { fit: FixedFit::Width, crop: FixedCrop::Off, ..FixedPageView::default() };
    let newer_default = settings.fixed_view;
    shelf.app.update_settings(settings).unwrap();

    let reopened = shelf.open("text.pdf");
    let (reopened_layout, _) = laid_out(&reopened);
    assert!(reopened_layout.fixed_customized);
    assert_eq!(reopened_layout.fixed_view, Some(custom));

    // Changing shared defaults while a book is customized leaves that book alone.
    let mut settings = shelf.app.settings().unwrap();
    settings.fixed_view = FixedPageView { fit: FixedFit::Page, crop: FixedCrop::Auto, ..FixedPageView::default() };
    shelf.app.update_settings(settings).unwrap();
    assert!(!reopened.settings_changed().unwrap(), "customized book ignores shared default changes");
    let mut settings = shelf.app.settings().unwrap();
    settings.fixed_view = newer_default;
    shelf.app.update_settings(settings).unwrap();
    assert!(!reopened.settings_changed().unwrap());

    // Resetting reading settings resets shared defaults (with Undo) without touching the book override.
    let reset = shelf.app.reset_reading_settings().unwrap();
    assert_eq!(shelf.app.settings().unwrap().fixed_view, FixedPageView::default());
    // Shelf uses non-default page_layout, so settings_changed may relayout for chapter marks,
    // while keeping this book's own fixed_view override intact.
    if reopened.settings_changed().unwrap() {
        let (after_global_reset, _) = laid_out(&reopened);
        assert!(after_global_reset.fixed_customized);
        assert_eq!(after_global_reset.fixed_view, Some(custom));
    }
    assert!(shelf.app.undo_reading_reset(reset).unwrap());
    assert_eq!(shelf.app.settings().unwrap().fixed_view, newer_default);
    let _ = reopened.settings_changed().unwrap();

    // Resetting for this book restores the current shared default and keeps cached crop boxes.
    let had_boxes = shelf.saved(&reopened).and_then(|s| s.pdf).and_then(|p| p.boxes).is_some();
    assert!(had_boxes, "auto-crop boxes were cached");
    assert!(reopened.reset_fixed_view().unwrap());
    let (reset_layout, _) = laid_out(&reopened);
    assert!(!reset_layout.fixed_customized);
    assert_eq!(reset_layout.fixed_view, Some(newer_default));
    assert!(flushed(&reopened));
    let after_reset = shelf.saved(&reopened).and_then(|s| s.pdf).expect("pdf record kept");
    assert!(!after_reset.customized);
    assert!(after_reset.boxes.is_some(), "cached auto-crop boxes survive per-book reset");
    reopened.close_book().unwrap();
    closed(&reopened);

    // Comics share the exact same defaults and support invert/crop.
    let comic = shelf.open("comic.cbz");
    let (comic_layout, _) = laid_out(&comic);
    assert!(comic_layout.fixed);
    assert!(!comic_layout.fixed_customized);
    assert_eq!(comic_layout.fixed_view, Some(newer_default));
    comic.close_book().unwrap();
    closed(&comic);
}

#[test]
fn contrast_change_bumps_generation_and_clamps_bounds() {
    let shelf = Shelf::new(&["text.pdf"]);
    let session = shelf.open("text.pdf");
    let (first_layout, first_page) = laid_out(&session);
    let normal_px = session.pixels(first_page.generation, first_page.page, first_page.part).unwrap().unwrap();
    assert!(present(&session, &first_page));

    let out_of_range = FixedPageView {
        crop: FixedCrop::Manual,
        crop_left: 99,
        crop_right: 99,
        contrast: 500,
        ..FixedPageView::default()
    };
    assert!(session.set_fixed_view(out_of_range).unwrap());
    let (high_layout, high_page) = laid_out(&session);
    assert!(high_layout.generation > first_layout.generation);
    assert_eq!(
        high_layout.fixed_view,
        Some(FixedPageView {
            crop: FixedCrop::Manual,
            crop_left: 24,
            crop_right: 24,
            contrast: 180,
            ..FixedPageView::default()
        })
    );
    assert!(session.pixels(first_page.generation, first_page.page, first_page.part).unwrap().is_none());
    let high_px = session.pixels(high_page.generation, high_page.page, high_page.part).unwrap().unwrap();
    assert_ne!(normal_px.rgba, high_px.rgba);
    session.close_book().unwrap();
    closed(&session);
}

fn wait_viewport(session: &super::ReaderSession) -> super::FixedViewport {
    let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
    let mut last = None;
    while std::time::Instant::now() < deadline {
        for event in session.drain().unwrap() {
            if let super::ReaderEvent::FixedViewport { viewport } = event {
                last = Some(viewport);
            }
        }
        if let Some(vp) = last {
            return vp;
        }
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    panic!("timed out waiting for FixedViewport");
}

#[derive(Default)]
struct StepUpdate {
    step: Option<(u32, u32, u32)>,
    vp: Option<super::FixedViewport>,
    page: Option<super::ReaderPage>,
}

fn wait_step_and_viewport(session: &super::ReaderSession) -> StepUpdate {
    let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
    let mut out = StepUpdate::default();
    while std::time::Instant::now() < deadline {
        for event in session.drain().unwrap() {
            match event {
                super::ReaderEvent::FixedViewStep { page: p, view, views } => out.step = Some((p, view, views)),
                super::ReaderEvent::FixedViewport { viewport } => out.vp = Some(viewport),
                super::ReaderEvent::Page { page: p } => out.page = Some(p),
                _ => {}
            }
        }
        if out.vp.is_some() && (out.page.is_some() || out.step.is_some()) {
            break;
        }
        std::thread::sleep(std::time::Duration::from_millis(10));
    }
    out
}

#[test]
fn zoom_steps_reverse_rtl_rotation_and_double_tap() {
    let shelf = Shelf::new(&["text.pdf", "comic.cbz"]);
    let session = shelf.open("text.pdf");
    let (layout, first) = laid_out(&session);
    assert_eq!(layout.fixed_view.unwrap().zoom, 180);
    let initial_vp = wait_viewport(&session);
    assert_eq!(initial_vp.cols * initial_vp.rows, 1);

    // Double-tap on Page fit switches to Width (when wider slack exists) or Zoom ×2.
    assert!(session.double_tap_fixed(150.0, 200.0).unwrap());
    let after_dt = wait_step_and_viewport(&session).vp.unwrap();
    assert!(after_dt.scale > initial_vp.base_scale * 1.01);

    // Zoom to 220% without tearing down the layout generation.
    let gen_before = layout.generation;
    assert!(session.set_fixed_zoom_pan(FixedFit::Zoom, 220, 0.0, 0.0).unwrap());
    let zoomed = wait_step_and_viewport(&session);
    let zoomed_vp = zoomed.vp.unwrap();
    assert_eq!(zoomed_vp.generation, gen_before, "zoom keeps the same generation");
    assert_eq!(zoomed_vp.zoom, 220);
    let total = (zoomed_vp.cols * zoomed_vp.rows) as usize;
    assert!(total > 1, "220% zoom creates multiple overlapping stops");
    assert!(zoomed.page.unwrap().revision > first.revision);

    // Step forward through every stop on page 0 until turning to page 1.
    let mut visited = vec![(zoomed_vp.pan_x, zoomed_vp.pan_y)];
    for expected_idx in 1..total {
        assert!(session.turn(true).unwrap());
        let update = wait_step_and_viewport(&session);
        let vp = update.vp.unwrap();
        assert_eq!(update.step, Some((1, expected_idx as u32 + 1, total as u32)));
        visited.push((vp.pan_x, vp.pan_y));
    }
    assert_eq!(*visited.last().unwrap(), (1.0, 1.0), "last stop reaches bottom-right edge");

    // One more forward turn enters page 1 at top-left (0, 0).
    assert!(session.turn(true).unwrap());
    let (_, p1_vp) = {
        let (_, p1_page) = {
            let mut got = None;
            let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
            while std::time::Instant::now() < deadline {
                for ev in session.drain().unwrap() {
                    if let super::ReaderEvent::Page { page } = ev
                        && page.page == 1
                    {
                        got = Some(page);
                    }
                }
                if got.is_some() {
                    break;
                }
                std::thread::sleep(std::time::Duration::from_millis(10));
            }
            ((), got.expect("turned to page 1"))
        };
        let vp = wait_viewport(&session);
        (p1_page, vp)
    };
    assert_eq!(p1_vp.page, 1);
    assert_eq!((p1_vp.pan_x, p1_vp.pan_y), (0.0, 0.0));

    // Stepping backward from page 1 enters page 0 at its far bottom-right edge (1, 1).
    assert!(session.turn(false).unwrap());
    let back_vp = {
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
        let mut got = None;
        while std::time::Instant::now() < deadline {
            for ev in session.drain().unwrap() {
                if let super::ReaderEvent::FixedViewport { viewport } = ev
                    && viewport.page == 0
                {
                    got = Some(viewport);
                }
            }
            if got.is_some() {
                break;
            }
            std::thread::sleep(std::time::Duration::from_millis(10));
        }
        got.expect("returned to page 0")
    };
    assert_eq!((back_vp.pan_x, back_vp.pan_y), (1.0, 1.0));

    // Rotating the screen keeps the exact fractional edge (1.0, 1.0) in view.
    session.resize(super::ReaderScreen { width: 800, height: 480, dpi: 160 }).unwrap();
    let (_, _) = laid_out(&session);
    let rotated_vp = wait_viewport(&session);
    assert_eq!((rotated_vp.pan_x, rotated_vp.pan_y), (1.0, 1.0));

    // Reverse traversal reaches back to (0, 0) without skipping the first/last step.
    let rev_total = (rotated_vp.cols * rotated_vp.rows) as usize;
    let mut rev_last = (rotated_vp.pan_x, rotated_vp.pan_y);
    for _ in 1..rev_total {
        assert!(session.turn(false).unwrap());
        let vp = wait_step_and_viewport(&session).vp.unwrap();
        rev_last = (vp.pan_x, vp.pan_y);
    }
    assert_eq!(rev_last, (0.0, 0.0));

    // Pinch clamps zoom to 100..=500 and never enables panel detection.
    assert!(session.commit_fixed_pinch(200.0, 200.0, 200.0, 200.0, 10.0).unwrap());
    let pinched_vp = wait_step_and_viewport(&session).vp.unwrap();
    assert_eq!(pinched_vp.zoom, 500);
    assert!(flushed(&session));
    let saved_pdf = shelf.saved(&session).and_then(|s| s.pdf).expect("saved pdf view");
    assert!(!saved_pdf.panels, "mobile never enables panel detection");

    // Double-tap while zoomed returns to Page fit.
    assert!(session.double_tap_fixed(200.0, 200.0).unwrap());
    let reset_vp = wait_step_and_viewport(&session).vp.unwrap();
    assert_eq!(reset_vp.cols * reset_vp.rows, 1);
    session.close_book().unwrap();
    closed(&session);

    // RTL comic starts at top-right (1.0, 0.0) and steps right-to-left then down.
    let comic = shelf.open("comic.cbz");
    let (_, _) = laid_out(&comic);
    assert!(comic.set_reading_direction(super::ReadingDirection::RightToLeft).unwrap());
    let (_, _) = {
        let mut got = None;
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
        while std::time::Instant::now() < deadline {
            for ev in comic.drain().unwrap() {
                if let super::ReaderEvent::FixedViewport { viewport } = ev {
                    got = Some(viewport);
                }
            }
            if got.is_some() {
                break;
            }
            std::thread::sleep(std::time::Duration::from_millis(10));
        }
        ((), got.expect("comic viewport"))
    };
    assert!(comic.set_fixed_zoom_pan(FixedFit::Zoom, 240, 1.0, 0.0).unwrap());
    let rtl_start = wait_step_and_viewport(&comic).vp.unwrap();
    assert_eq!((rtl_start.pan_x, rtl_start.pan_y), (1.0, 0.0));
    assert!(rtl_start.cols > 1);
    assert!(comic.turn(true).unwrap());
    let rtl_next = wait_step_and_viewport(&comic).vp.unwrap();
    assert!(rtl_next.pan_x < rtl_start.pan_x, "RTL steps left first");
    comic.close_book().unwrap();
    closed(&comic);
}

#[test]
fn continuous_fixed_scrolling_bounds_preservation_and_end_pull_guard() {
    use crate::settings::FixedLayout;
    let shelf = Shelf::new(&["text.pdf"]);
    let session = shelf.open("text.pdf");
    let (layout, first) = laid_out(&session);
    assert!(layout.pages >= 2, "fixture must have multiple pages");
    assert!(present(&session, &first));

    let wait_continuous = |s: &super::ReaderSession| -> (super::FixedViewport, Option<super::ReaderPage>, bool) {
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
        let mut vp = None;
        let mut page = None;
        let mut ended = false;
        while std::time::Instant::now() < deadline {
            for ev in s.drain().unwrap() {
                match ev {
                    super::ReaderEvent::FixedViewport { viewport } => vp = Some(viewport),
                    super::ReaderEvent::Page { page: p } => page = Some(p),
                    super::ReaderEvent::EndReached { .. } => ended = true,
                    _ => {}
                }
            }
            if vp.is_some() {
                break;
            }
            std::thread::sleep(std::time::Duration::from_millis(10));
        }
        (vp.expect("continuous viewport"), page, ended)
    };

    // Enable Continuous + Width fit (pages taller than viewport for partial-reveal checks).
    let view = FixedPageView { fit: FixedFit::Width, layout: FixedLayout::Continuous, ..FixedPageView::default() };
    assert!(session.set_fixed_view(view).unwrap());
    let (cont_layout, _) = laid_out(&session);
    assert_eq!(cont_layout.fixed_view.map(|v| v.layout), Some(FixedLayout::Continuous));
    let (vp0, p0, _) = wait_continuous(&session);
    assert!(vp0.continuous);
    assert!(vp0.window_hi - vp0.window_lo < verso_core::document::pdf::MAX_CONTINUOUS_WINDOW as u32);
    if let Some(p) = &p0 {
        assert!(present(&session, p));
    }

    // Fast scrolling burst coalesces cleanly and lands on a valid leading page + offset.
    for _ in 0..8 {
        assert!(session.scroll_fixed(0.0, 90.0).unwrap());
    }
    let (vp_scrolled, p_scrolled, ended) = wait_continuous(&session);
    assert!(!ended);
    assert!(vp_scrolled.page > 0 || vp_scrolled.pan_y > 0.1, "scrolled forward: {vp_scrolled:?}");
    assert!(vp_scrolled.window_hi - vp_scrolled.window_lo < verso_core::document::pdf::MAX_CONTINUOUS_WINDOW as u32);
    let scrolled_page = p_scrolled.expect("continuous page event");
    assert!(session.pixels(scrolled_page.generation, scrolled_page.page, 0).unwrap().is_some());
    assert!(present(&session, &scrolled_page));
    assert!(flushed(&session));

    // Saved BookState records leading page and fractional fixed_offset.
    let saved_mid = shelf.saved(&session).expect("saved state after present");
    assert_eq!(saved_mid.page, vp_scrolled.page as usize);
    let saved_off = saved_mid.fixed_offset.expect("persisted fixed_offset");
    assert!((saved_off.y - vp_scrolled.pan_y).abs() < 1e-3);

    // Zoom preserves leading page; resize (rotation) preserves leading page + offset.
    assert!(session.commit_fixed_pinch(200.0, 200.0, 200.0, 200.0, 1.5).unwrap());
    let (vp_zoomed, p_zoomed, _) = wait_continuous(&session);
    assert_eq!(vp_zoomed.page, vp_scrolled.page);
    if let Some(p) = &p_zoomed {
        assert!(present(&session, p));
    }
    session.resize(super::ReaderScreen { width: 800, height: 480, dpi: 160 }).unwrap();
    let (_, _) = laid_out(&session);
    let (vp_rot, p_rot, _) = wait_continuous(&session);
    assert_eq!(vp_rot.page, vp_zoomed.page);
    assert!((vp_rot.pan_y - vp_zoomed.pan_y).abs() < 1e-2);
    if let Some(p) = &p_rot {
        assert!(present(&session, p));
    }
    assert!(flushed(&session));

    // Reopen restores leading page and fractional fixed_offset.
    session.close_book().unwrap();
    closed(&session);
    let reopened = shelf.open("text.pdf");
    let (re_layout, _) = laid_out(&reopened);
    assert_eq!(re_layout.fixed_view.map(|v| v.layout), Some(FixedLayout::Continuous));
    let (vp_re, p_re, _) = wait_continuous(&reopened);
    assert_eq!(vp_re.page, vp_rot.page);
    assert!((vp_re.pan_y - vp_rot.pan_y).abs() < 1e-2);
    if let Some(p) = &p_re {
        assert!(present(&reopened, p));
    }

    // Part of the last page showing doesn't mark the book.
    assert!(reopened.go_to_page(re_layout.pages - 2).unwrap());
    settle(&reopened, "the page before the last", |s| s.fixed_state.drawn() && s.target.0 + 2 == s.pages);
    let mut shown = None;
    while shown != Some(re_layout.pages - 1) {
        assert!(reopened.scroll_fixed(0.0, 60.0).unwrap());
        settle(&reopened, "a small scroll", |s| s.fixed_state.drawn());
        let vp = reopened.fixed_viewport().unwrap().unwrap();
        assert!(reopened.presented(vp.generation, vp.page, 0).unwrap());
        assert!(!vp.at_end);
        shown = Some(vp.page);
    }
    assert!(flushed(&reopened));
    assert!(!shelf.saved(&reopened).unwrap().finished, "a partial reveal must not finish");
    reopened.foreground().unwrap();

    // Scrolling to the end in one gesture (even with huge overscroll) stops at the end
    // and marks the book there, without going past it.
    assert!(reopened.scroll_fixed(0.0, 50_000.0).unwrap());
    let (vp_end, p_end, ended_early) = wait_continuous(&reopened);
    assert!(!ended_early, "single gesture reaching end must not finish");
    assert_eq!(vp_end.page + 1, re_layout.pages);
    assert!(vp_end.at_end);
    assert!(!vp_end.end_armed);
    if let Some(p) = &p_end {
        assert!(present(&reopened, p));
    }
    assert!(flushed(&reopened));
    assert!(shelf.saved(&reopened).unwrap().finished, "reading to the end marks the book");
    // Taken back, only another way to the end or the pull marks it again.
    assert!(reopened.undo_finish().unwrap());
    if let Some(p) = &p_end {
        assert!(present(&reopened, p));
    }
    assert!(flushed(&reopened));
    assert!(!shelf.saved(&reopened).unwrap().finished);

    // Settle arms the end guard; scrolling backward disarms it.
    reopened.settle_fixed_scroll().unwrap();
    let (vp_armed, _, _) = wait_continuous(&reopened);
    assert!(vp_armed.end_armed);
    assert!(reopened.scroll_fixed(0.0, -80.0).unwrap());
    let (vp_disarmed, _, _) = wait_continuous(&reopened);
    assert!(!vp_disarmed.end_armed);

    // Return to end, settle, then pull forward separately: now finishes cleanly.
    assert!(reopened.scroll_fixed(0.0, 200.0).unwrap());
    let (vp_back_at_end, _, ended_before_settle) = wait_continuous(&reopened);
    assert!(vp_back_at_end.at_end);
    assert!(!ended_before_settle);
    reopened.settle_fixed_scroll().unwrap();
    let (vp_rearmed, _, _) = wait_continuous(&reopened);
    assert!(vp_rearmed.end_armed);

    assert!(reopened.scroll_fixed(0.0, 200.0).unwrap());
    let (_, _, finished_event) = wait_continuous(&reopened);
    assert!(finished_event, "separate forward pull after settling at end goes past it");
    assert!(flushed(&reopened));
    assert!(shelf.saved(&reopened).unwrap().finished, "book marked finished after separate forward pull");

    // Turns stop at the same end: they mark it there, and the next goes past it.
    reopened.foreground().unwrap();
    assert!(reopened.undo_finish().unwrap());
    assert!(reopened.go_to_page(re_layout.pages - 2).unwrap());
    let show = || {
        settle(&reopened, "a drawn step", |s| s.fixed_state.drawn());
        let vp = reopened.fixed_viewport().unwrap().unwrap();
        assert!(reopened.presented(vp.generation, vp.page, 0).unwrap());
        // Zoomed in, the last page's bottom has columns to step through.
        let read = vp.at_end && (vp.cols == 1 || vp.pan_x == 1.0);
        assert_eq!(reopened.state.lock_unpoisoned().status.finished(), read, "{vp:?}");
    };
    show();
    reopened.drain().unwrap();
    while reopened.turn(true).unwrap() {
        show();
    }
    let (finishes, advances) = endings(&reopened.drain().unwrap());
    assert_eq!((finishes.len(), advances), (1, vec![false]));

    reopened.close_book().unwrap();
    closed(&reopened);
}

/// Drains the session until `done` holds for its state.
fn settle(session: &super::ReaderSession, what: &str, mut done: impl FnMut(&super::Session) -> bool) {
    let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
    loop {
        session.drain().unwrap();
        if done(&session.state.lock_unpoisoned()) {
            return;
        }
        assert!(std::time::Instant::now() < deadline, "timed out: {what}");
        std::thread::sleep(std::time::Duration::from_millis(5));
    }
}

#[test]
fn a_zoomed_last_page_finishes_at_its_last_step() {
    let shelf = Shelf::new(&["text.pdf"]);
    let session = shelf.open("text.pdf");
    let (layout, first) = laid_out(&session);
    assert!(present(&session, &first));
    assert!(session.set_fixed_zoom_pan(FixedFit::Zoom, 220, 0.0, 0.0).unwrap());
    // Shows what is drawn now; what that says of the end of the book.
    let show = |what: &str| {
        let mut events = Vec::new();
        let deadline = std::time::Instant::now() + std::time::Duration::from_secs(5);
        loop {
            events.extend(session.drain().unwrap());
            let s = session.state.lock_unpoisoned();
            if s.fixed_state.drawn() && s.cache.get(s.target.0, 0).is_some() {
                break;
            }
            drop(s);
            assert!(std::time::Instant::now() < deadline, "timed out: {what}");
            std::thread::sleep(std::time::Duration::from_millis(5));
        }
        let vp = session.fixed_viewport().unwrap().unwrap();
        assert!(session.presented(vp.generation, vp.page, 0).unwrap());
        events.extend(session.drain().unwrap());
        let (finishes, advances) = endings(&events);
        (vp, finishes.len(), advances.len())
    };
    let last = layout.pages - 1;
    // A jump there and panning to its far corner aren't reading.
    assert!(session.go_to_page(last).unwrap());
    show("the last page");
    assert!(session.set_fixed_pan(1.0, 1.0).unwrap());
    assert_eq!(show("its far corner").1, 0);

    assert!(session.go_to_page(last - 1).unwrap());
    show("the page before");
    assert!(session.set_fixed_pan(1.0, 1.0).unwrap());
    show("its far corner");
    assert!(session.turn(true).unwrap());
    let (vp, finishes, _) = show("the last page's first step");
    assert_eq!((vp.page, vp.view_index, finishes), (last, 0, 0));
    for step in 1..vp.view_count {
        assert!(session.turn(true).unwrap());
        let (vp, finishes, advances) = show("a step");
        assert_eq!((vp.view_index, finishes, advances), (step, usize::from(step + 1 == vp.view_count), 0));
    }
    assert!(!session.turn(true).unwrap());
    let (_, finishes, advances) = show("past the end");
    assert_eq!((finishes, advances), (0, 1));
    session.close_book().unwrap();
    closed(&session);
}

#[test]
fn a_gesture_changing_the_fit_redraws_the_pages_drawn_ahead() {
    let shelf = Shelf::new(&["text.pdf"]);
    let session = shelf.open("text.pdf");
    let (_, first) = laid_out(&session);
    assert!(present(&session, &first));
    let drawn = |s: &super::Session, number: usize| s.cache.get(number, 0).map(|p| p.pixels.to_vec());
    settle(&session, "the next page at Page fit", |s| drawn(s, 1).is_some());
    let (page0, page1) = {
        let state = session.state.lock_unpoisoned();
        (drawn(&state, 0).unwrap(), drawn(&state, 1).unwrap())
    };

    // Laid out zoomed, then back to Page with a gesture.
    let view = FixedPageView { fit: FixedFit::Zoom, zoom: 200, ..FixedPageView::default() };
    assert!(session.set_fixed_view(view).unwrap());
    let (_, wide) = laid_out(&session);
    assert!(present(&session, &wide));
    settle(&session, "the next page zoomed", |s| drawn(s, 1).is_some_and(|p| p != page1));
    assert!(session.neighbour(true).unwrap().is_none_or(|next| (next.page, next.part) == (1, 0)));
    assert!(session.set_fixed_zoom_pan(FixedFit::Page, 180, 0.0, 0.0).unwrap());
    settle(&session, "the next page at Page fit again", |s| drawn(s, 1).is_some_and(|p| p == page1));

    // The page left behind had the old fit too.
    assert!(session.turn(true).unwrap());
    settle(&session, "the page before at Page fit again", |s| drawn(s, 0).is_some_and(|p| p == page0));
    session.close_book().unwrap();
    closed(&session);
}

#[test]
fn a_pinch_keeps_the_point_under_the_fingers_below_a_top_bar() {
    let shelf = Shelf::new(&["text.pdf"]);
    let mut settings = shelf.app.settings().unwrap();
    settings.page_layout.top.on = true;
    settings.page_layout.bottom.on = false;
    shelf.app.update_settings(settings).unwrap();
    let session = shelf.open("text.pdf");
    laid_out(&session);
    let before = wait_viewport(&session);
    let top = {
        let s = session.state.lock_unpoisoned();
        let layout = s.effective_page_layout();
        verso_core::document::pdf::viewport(s.screen.width, s.screen.height, s.thread.dpi(), &layout).y as f32
    };
    assert!(top > 0.0, "the top bar takes room");
    // The page's own height at a touch `y` screen pixels down.
    let content = |v: &super::FixedViewport, y: f32| (v.pan_y * v.travel_y + y - top - v.draw_y as f32) / v.scale;
    assert!(session.commit_fixed_pinch(200.0, 420.0, 200.0, 420.0, 3.0).unwrap());
    let after = wait_step_and_viewport(&session).vp.unwrap();
    assert!(after.travel_y > 0.0 && after.pan_y > 0.0 && after.pan_y < 1.0, "{after:?}");
    let moved = (content(&before, 420.0) - content(&after, 420.0)) * after.scale;
    assert!(moved.abs() < 2.0, "the point moved {moved} px");
    session.close_book().unwrap();
    closed(&session);
}

#[test]
fn scrolling_past_the_known_pages_adds_up_until_the_reply() {
    use crate::settings::FixedLayout;
    let shelf = Shelf::new(&["text.pdf"]);
    let session = shelf.open("text.pdf");
    laid_out(&session);
    let view = FixedPageView { fit: FixedFit::Width, layout: FixedLayout::Continuous, ..FixedPageView::default() };
    assert!(session.set_fixed_view(view).unwrap());
    laid_out(&session);
    wait_viewport(&session);
    let mut state = session.state.lock_unpoisoned();
    // As at a window's edge in a long book.
    state.fixed_state.forget_window();
    for (delta, pending) in [(300.0, 300.0), (200.0, 500.0), (-50.0, 450.0)] {
        assert!(state.scroll_fixed(0.0, delta, verso_core::stats::tracker::Moment::now()));
        assert_eq!(state.fixed_state.pending_overflow_y, pending);
    }
    drop(state);
    settle(&session, "the scroll's reply", |s| s.fixed_state.pending_overflow_y == 0.0);
    session.close_book().unwrap();
    closed(&session);
}
