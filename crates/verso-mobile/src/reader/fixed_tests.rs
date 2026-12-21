//! Fixed-page rendering (PDF and comic): shared defaults, per-book overrides
//! and reset, manual/auto crop, contrast, inversion, stale-tile rejection,
//! and reading-settings reset keeping per-book choices.

use super::tests::{Shelf, closed, flushed, laid_out, present};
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
