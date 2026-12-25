//! The Page view sheet for PDFs and comics: view (Page, Width, Columns, Grid,
//! Panels), crop, contrast and reading direction, in place of the text sheet.
//! The page stays visible above it.
use std::borrow::Cow;
use std::time::Instant;

use crate::document::pdf::{PdfView, View};
use crate::geom::Rect;
use crate::gfx::HAlign;
use crate::i18n::L10n;
use crate::library::PageProgression;
use crate::ui::gesture::Gesture;
use crate::ui::theme::Theme;
use crate::ui::widget::DrawCx;
use crate::ui::widgets::{Segmented, Sheet, SideLabel, Step, Stepper, Toggle};

pub enum PageViewEvent {
    Close,
    Changed,
}

/// The views the sheet offers before the Panels segment, in segment order.
const VIEWS: &[View] = &[View::Page, View::Width, View::Columns, View::Grid];

fn rows(l10n: L10n) -> [Cow<'static, str>; 4] {
    [l10n.t("page-view-view"), l10n.t("page-view-crop"), l10n.t("page-view-contrast"), l10n.t("page-view-direction")]
}
fn views(l10n: L10n) -> [Cow<'static, str>; 5] {
    [
        l10n.t("page-view-page"),
        l10n.t("page-view-width"),
        l10n.t("page-view-columns"),
        l10n.t("page-view-grid"),
        l10n.t("page-view-panels"),
    ]
}
const ROW_MM: f32 = 11.5;

pub struct PageViewSheet {
    sheet: Sheet,
    rows: [Rect; 4],
    view: Segmented,
    crop: Toggle,
    contrast: Stepper,
    direction: Toggle,
}
impl PageViewSheet {
    /// The sheet's height, from the bottom of the screen: the title, four
    /// rows and a bottom gap.
    pub const HEIGHT_MM: f32 = 13.0 + 4.0 * ROW_MM + 6.0;

    /// The direction toggle is on when the book reads right to left (the
    /// saved override, else `default_rtl`: ComicInfo's direction for comics
    /// or the book's language direction for PDFs).
    pub fn new(t: &Theme, screen: Rect, pdf: &PdfView, default_rtl: bool, l10n: L10n) -> Self {
        let sheet = Sheet::open(l10n.t("page-view-title"), t.mm(Self::HEIGHT_MM), screen, t);
        let top = sheet.content(t).y;
        let row_h = t.mm(ROW_MM);
        let rows = std::array::from_fn(|i| Rect::new(t.margin, top + i as i32 * row_h, screen.w - 2 * t.margin, row_h));
        // As in the text sheet: controls after the labels, at most 72 mm wide.
        let x = (t.margin + t.mm(32.0)).max(screen.w - t.margin - t.mm(72.0));
        let control = |r: Rect| Rect::new(x, r.y + (r.h - t.button_h) / 2, screen.w - t.margin - x, t.button_h);
        let labels = views(l10n);
        let label_refs: [&str; 5] = std::array::from_fn(|i| labels[i].as_ref());
        // Panels is its own segment; the underlying view is the one it returns to.
        let selected = if pdf.panels { VIEWS.len() } else { VIEWS.iter().position(|&v| v == pdf.view).unwrap_or(0) };
        let mut view = Segmented::texts(&label_refs, selected);
        view.place(control(rows[0]));
        let mut crop = Toggle::new(pdf.crop);
        crop.place(screen.w - t.margin, rows[1].center().y, t);
        let sign = |text: &str| SideLabel { text: text.into(), style: t.heading };
        let mut contrast = Stepper::new(sign("−"), sign("+"), "");
        contrast.place(control(rows[2]), t.mm(16.0));
        let on = pdf.direction.is_some_and(|d| d == PageProgression::Rtl) || pdf.direction.is_none() && default_rtl;
        let mut direction = Toggle::new(on);
        direction.place(screen.w - t.margin, rows[3].center().y, t);
        let mut s = Self { sheet, rows, view, crop, contrast, direction };
        s.sync(pdf);
        s
    }
    fn sync(&mut self, pdf: &PdfView) {
        let steps = PdfView::CONTRAST;
        let v = steps.clamp(pdf.contrast);
        self.contrast.value = match v {
            0 => "0".into(),
            v if v < 0 => format!("−{}", -v),
            v => format!("+{v}"),
        };
        self.contrast.can_less = v > steps.min;
        self.contrast.can_more = v < steps.max;
    }
    fn step(&mut self, step: Step, pdf: &mut PdfView) {
        pdf.contrast = PdfView::CONTRAST.next(PdfView::CONTRAST.clamp(pdf.contrast), step == Step::More);
        self.sync(pdf);
    }
    pub fn deadline(&self) -> Option<Instant> {
        self.contrast.deadline()
    }
    /// A held contrast button repeats; true when it stepped.
    pub fn on_tick(&mut self, now: Instant, pdf: &mut PdfView) -> bool {
        let Some(step) = self.contrast.on_tick(now) else { return false };
        self.step(step, pdf);
        true
    }
    pub fn visual_state(&self) -> (bool, Option<Step>) {
        (self.sheet.is_pressed(), self.contrast.pressed())
    }
    /// The centre of view segment `i`, for tests tapping it.
    #[cfg(test)]
    pub(crate) fn segment_center(&self, i: usize) -> crate::geom::Point {
        self.view.segments().nth(i).unwrap().center()
    }

    pub fn on_gesture(&mut self, g: &Gesture, pdf: &mut PdfView) -> Option<PageViewEvent> {
        if self.sheet.on_gesture(g) {
            return Some(PageViewEvent::Close);
        }
        let before = pdf.clone();
        if let Some(i) = self.view.on_gesture(g) {
            // The Panels segment (past the views) turns Panels on and keeps
            // the underlying view; another segment clears it.
            if let Some(&view) = VIEWS.get(i) {
                pdf.view = view;
                pdf.panels = false;
            } else {
                pdf.panels = true;
            }
        }
        if self.crop.on_gesture(g).is_some() {
            pdf.crop = self.crop.on;
        }
        if let Some(on) = self.direction.on_gesture(g) {
            pdf.direction = Some(if on { PageProgression::Rtl } else { PageProgression::Ltr });
        }
        if let Some(step) = self.contrast.on_gesture(g) {
            self.step(step, pdf);
        }
        (before != *pdf).then_some(PageViewEvent::Changed)
    }
    pub fn draw(&mut self, cx: &mut DrawCx) {
        self.sheet.draw(cx);
        for (r, label) in self.rows.iter().zip(rows(cx.l10n)) {
            cx.line(&label, cx.theme.body, *r, HAlign::Left);
        }
        self.view.draw(cx);
        self.crop.draw(cx);
        self.contrast.draw(cx);
        self.direction.draw(cx);
    }
}

/// The sheet's rows, for `screens/fit_tests.rs`: five segments and four rows,
/// in default Page mode and with Panels + Right to left selected.
#[cfg(test)]
pub(super) fn fit_samples(t: &Theme, screen: Rect, l10n: L10n) -> Vec<crate::ui::fit::Parts> {
    let plain = PageViewSheet::new(t, screen, &PdfView::default(), false, l10n);
    let panels = PageViewSheet::new(t, screen, &PdfView { panels: true, ..PdfView::default() }, true, l10n);
    vec![
        crate::ui::fit::Parts::new(
            "PageViewSheet",
            plain.sheet.rect(),
            [plain.view.rect(), plain.rows[1], plain.contrast.rect(), plain.rows[3]],
        ),
        crate::ui::fit::Parts::new(
            "PageViewSheet-panels",
            panels.sheet.rect(),
            [panels.view.rect(), panels.rows[1], panels.contrast.rect(), panels.rows[3]],
        ),
    ]
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::geom::Point;

    #[test]
    fn controls_change_the_view_crop_and_contrast_within_its_steps() {
        let t = Theme::for_dpi(167);
        let mut pdf = PdfView { contrast: PdfView::CONTRAST.max - 1, ..PdfView::default() };
        let mut s = PageViewSheet::new(&t, Rect::new(0, 0, 600, 800), &pdf, false, L10n::default());
        let tap = |s: &mut PageViewSheet, pdf: &mut PdfView, p: Point| {
            s.on_gesture(&Gesture::Down(p), pdf);
            s.on_gesture(&Gesture::Tap(p), pdf)
        };
        assert_eq!(s.view.segments().count(), 5);
        let columns = s.view.segments().nth(2).unwrap().center();
        assert!(matches!(tap(&mut s, &mut pdf, columns), Some(PageViewEvent::Changed)));
        assert_eq!(pdf.view, View::Columns);
        let crop = s.crop.rect().center();
        assert!(matches!(tap(&mut s, &mut pdf, crop), Some(PageViewEvent::Changed)));
        assert!(!pdf.crop);
        let c = s.contrast.rect();
        let more = Point::new(c.right() - 2, c.center().y);
        assert!(matches!(tap(&mut s, &mut pdf, more), Some(PageViewEvent::Changed)));
        assert_eq!(pdf.contrast, PdfView::CONTRAST.max);
        assert!(tap(&mut s, &mut pdf, more).is_none(), "no step past the darkest");
    }

    #[test]
    fn sheet_offers_grid_and_panels_and_preserves_the_underlying_view() {
        let t = Theme::for_dpi(167);
        let tap = |s: &mut PageViewSheet, pdf: &mut PdfView, p: Point| {
            s.on_gesture(&Gesture::Down(p), pdf);
            s.on_gesture(&Gesture::Tap(p), pdf)
        };
        // Width underneath, Panels off: the Width segment is selected.
        let mut pdf = PdfView { view: View::Width, ..PdfView::default() };
        let mut s = PageViewSheet::new(&t, Rect::new(0, 0, 600, 800), &pdf, false, L10n::default());
        assert_eq!(s.view.segments().count(), 5);
        assert_eq!(s.view.selected, 1);
        // Panels on: the underlying view stays, and the last segment is
        // the selected one.
        let panels = s.view.segments().nth(4).unwrap().center();
        assert!(matches!(tap(&mut s, &mut pdf, panels), Some(PageViewEvent::Changed)));
        assert_eq!((pdf.panels, pdf.view), (true, View::Width));
        assert_eq!(s.view.selected, 4);
        // Grid clears Panels like any view.
        let grid = s.view.segments().nth(3).unwrap().center();
        assert!(matches!(tap(&mut s, &mut pdf, grid), Some(PageViewEvent::Changed)));
        assert_eq!((pdf.panels, pdf.view), (false, View::Grid));
        tap(&mut s, &mut pdf, panels);
        // Another segment clears Panels and sets the view.
        let page = s.view.segments().next().unwrap().center();
        assert!(matches!(tap(&mut s, &mut pdf, page), Some(PageViewEvent::Changed)));
        assert_eq!((pdf.panels, pdf.view), (false, View::Page));
        // Reopening with Panels on selects the Panels segment.
        let pdf = PdfView { view: View::Columns, panels: true, ..PdfView::default() };
        let s = PageViewSheet::new(&t, Rect::new(0, 0, 600, 800), &pdf, false, L10n::default());
        assert_eq!(s.view.selected, 4);
    }

    #[test]
    fn right_to_left_switch_starts_from_default_direction_and_overrides() {
        let t = Theme::for_dpi(167);
        let tap = |s: &mut PageViewSheet, pdf: &mut PdfView, p: Point| {
            s.on_gesture(&Gesture::Down(p), pdf);
            s.on_gesture(&Gesture::Tap(p), pdf)
        };
        // Default RTL, no override saved: the switch is on, and a tap saves
        // an explicit LTR override.
        let mut pdf = PdfView::default();
        let mut s = PageViewSheet::new(&t, Rect::new(0, 0, 600, 800), &pdf, true, L10n::default());
        assert!(s.direction.on, "default RTL shows on");
        let at = s.direction.rect().center();
        assert!(matches!(tap(&mut s, &mut pdf, at), Some(PageViewEvent::Changed)));
        assert_eq!(pdf.direction, Some(PageProgression::Ltr));
        // A saved RTL override shows on even when default is LTR, and a tap
        // saves LTR.
        let mut pdf = PdfView { direction: Some(PageProgression::Rtl), ..PdfView::default() };
        let mut s = PageViewSheet::new(&t, Rect::new(0, 0, 600, 800), &pdf, false, L10n::default());
        assert!(s.direction.on, "saved RTL override shows on");
        let at = s.direction.rect().center();
        assert!(matches!(tap(&mut s, &mut pdf, at), Some(PageViewEvent::Changed)));
        assert_eq!(pdf.direction, Some(PageProgression::Ltr));
        // Default LTR with no override starts off, and a tap saves RTL.
        let mut pdf = PdfView::default();
        let mut s = PageViewSheet::new(&t, Rect::new(0, 0, 600, 800), &pdf, false, L10n::default());
        assert!(!s.direction.on, "default LTR shows off");
        let at = s.direction.rect().center();
        assert!(matches!(tap(&mut s, &mut pdf, at), Some(PageViewEvent::Changed)));
        assert_eq!(pdf.direction, Some(PageProgression::Rtl));
    }
}
