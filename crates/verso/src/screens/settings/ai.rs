//! Settings → Dictionaries & translation → AI companion: OpenAI-compatible
//! base URL, model and API key, edited on the device in a panel above the
//! keyboard or pasted over Wi-Fi transfer.
use crate::geom::Rect;
use crate::i18n::L10n;
use crate::online::ai::{MAX_API_KEY_BYTES, MAX_BASE_URL_BYTES, MAX_MODEL_BYTES, parse_api_key, parse_base_url, parse_model};
use crate::platform::TextInput;
use crate::screens::format;
use crate::screens::transfer::TransferScreen;
use crate::screens::{Action, EventCx};
use crate::store::Settings;
use crate::ui::gesture::Gesture;
use crate::ui::theme::Theme;
use crate::ui::widget::DrawCx;
use crate::ui::widgets::ButtonKind;

use super::input_panel::{InputPanel, PanelEvent};
use super::model::{Page, Row, RowEvent, RowId, Section};
use super::{Env, PageId, save};

/// The AI companion row's value: the configured model, or "Not set".
pub(super) fn summary(s: &Settings, l10n: L10n) -> String {
    if s.ai_config().is_configured() {
        s.ai_model.clone()
    } else {
        l10n.t("ai-summary-not-set").into_owned()
    }
}

/// Short masked hint for a saved API key.
fn key_value(key: &str, l10n: L10n) -> String {
    if key.is_empty() {
        return l10n.t("ai-summary-not-set").into_owned();
    }
    let chars: Vec<char> = key.chars().collect();
    if chars.len() <= 8 {
        "••••••••".into()
    } else {
        let tail: String = chars[chars.len() - 4..].iter().collect();
        format!("••••{tail}")
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(super) enum Field {
    BaseUrl,
    Model,
    ApiKey,
}

pub(super) struct AiPage {
    env: Env,
    screen: Rect,
    /// The field currently being edited in the on-screen keyboard panel.
    pub(super) editing: Option<(Field, InputPanel)>,
}

impl AiPage {
    pub(super) fn new(screen: Rect, env: Env) -> Self {
        Self { env, screen, editing: None }
    }

    fn edit(&mut self, field: Field, t: &Theme, l10n: L10n) {
        let s = self.env.store.settings();
        let (heading, placeholder, value, limit) = match field {
            Field::BaseUrl => (
                l10n.t("ai-base-url"),
                "https://api.openai.com/v1".into(),
                s.ai_base_url.clone(),
                MAX_BASE_URL_BYTES,
            ),
            Field::Model => (l10n.t("ai-model"), "gpt-5-mini".into(), s.ai_model.clone(), MAX_MODEL_BYTES),
            Field::ApiKey => (l10n.t("ai-api-key"), l10n.t("ai-api-key-placeholder"), String::new(), MAX_API_KEY_BYTES),
        };
        let mut panel = InputPanel::new(t, self.screen, &s.keyboard_layouts, heading, placeholder, l10n);
        if field == Field::ApiKey {
            panel = panel.masked();
        }
        panel.open(t, &value, limit);
        self.editing = Some((field, panel));
    }

    fn save_field(&mut self, cx: &mut EventCx) {
        let Some((field, panel)) = &self.editing else { return };
        let (field, typed) = (*field, panel.field.value().to_owned());
        let store = &self.env.store;
        let saved = match field {
            Field::BaseUrl => match parse_base_url(&typed) {
                Ok(url) => save(store, cx, "settings-what-ai", |s| s.ai_base_url = url),
                Err(why) => return cx.toast(format::ai_config_error(why, cx.l10n), None),
            },
            Field::Model => match parse_model(&typed) {
                Ok(model) => save(store, cx, "settings-what-ai", |s| s.ai_model = model),
                Err(why) => return cx.toast(format::ai_config_error(why, cx.l10n), None),
            },
            Field::ApiKey => match parse_api_key(&typed) {
                Ok(key) => {
                    let cleared = key.is_empty();
                    let ok = save(store, cx, "settings-what-ai", |s| s.ai_api_key = key);
                    if ok {
                        cx.toast(cx.l10n.t(if cleared { "ai-key-removed" } else { "ai-key-saved" }), None);
                    }
                    ok
                }
                Err(why) => return cx.toast(format::ai_config_error(why, cx.l10n), None),
            },
        };
        if saved {
            self.editing = None;
        }
    }

    fn apply_input(&mut self, input: &TextInput, cx: &mut EventCx) {
        if matches!(input, TextInput::Submit) {
            self.save_field(cx);
        } else if let Some((_, panel)) = &mut self.editing {
            panel.field.edit(input);
        }
    }
}

impl Page for AiPage {
    fn id(&self) -> PageId {
        PageId::AiCompanion
    }

    fn sections(&self) -> Vec<Section> {
        let s = self.env.store.settings();
        let l10n = self.env.store.l10n();
        let configured = s.ai_config().is_configured();
        let not_set = l10n.t("ai-summary-not-set");
        let base_url = if s.ai_base_url.is_empty() { not_set.as_ref() } else { s.ai_base_url.as_str() };
        let model = if s.ai_model.is_empty() { not_set.as_ref() } else { s.ai_model.as_str() };
        let endpoint = vec![
            Row::link("base_url", l10n.t("ai-base-url"))
                .value(base_url)
                .keywords(l10n.keywords("ai-kw-base-url")),
            Row::link("model", l10n.t("ai-model"))
                .value(model)
                .keywords(l10n.keywords("ai-kw-model")),
            Row::link("api_key", l10n.t("ai-api-key"))
                .value(key_value(&s.ai_api_key, l10n))
                .keywords(l10n.keywords("ai-kw-api-key")),
            Row::text("note", l10n.t("ai-settings-note")),
        ];
        let mut actions = Vec::new();
        if !s.ai_api_key.is_empty() {
            actions.push(Row::button("clear_key", l10n.t("ai-clear-key"), ButtonKind::Secondary));
        }
        let transfer_kind = if configured { ButtonKind::Secondary } else { ButtonKind::Primary };
        actions.push(
            Row::button("transfer", l10n.t("ai-wifi-transfer"), transfer_kind)
                .keywords(l10n.keywords("ai-kw-transfer")),
        );
        vec![Section::new(endpoint), Section::new(actions)]
    }

    fn on_row(&mut self, id: RowId, event: RowEvent, cx: &mut EventCx) -> Action {
        match (id, event) {
            ("base_url", RowEvent::Tap) => self.edit(Field::BaseUrl, cx.theme, cx.l10n),
            ("model", RowEvent::Tap) => self.edit(Field::Model, cx.theme, cx.l10n),
            ("api_key", RowEvent::Tap) => self.edit(Field::ApiKey, cx.theme, cx.l10n),
            ("clear_key", RowEvent::Tap) => {
                if save(&self.env.store, cx, "settings-what-ai", |s| s.ai_api_key.clear()) {
                    cx.toast(cx.l10n.t("ai-key-removed"), None);
                }
            }
            ("transfer", RowEvent::Tap) => {
                let (store, waker) = (self.env.store.clone(), self.env.waker.clone());
                return Action::Push(Box::new(TransferScreen::new(cx.theme, cx.screen, store, waker)));
            }
            _ => {}
        }
        Action::None
    }

    fn has_overlay(&self) -> bool {
        self.editing.is_some()
    }

    fn draw_overlay(&mut self, cx: &mut DrawCx) {
        if let Some((_, panel)) = &mut self.editing {
            panel.draw(cx);
        }
    }

    fn overlay_gesture(&mut self, g: &Gesture, cx: &mut EventCx) -> Action {
        let Some((_, panel)) = &mut self.editing else { return Action::None };
        match panel.on_gesture(g, cx.theme) {
            Some(PanelEvent::Input(input)) => self.apply_input(&input, cx),
            Some(PanelEvent::Cancel) => self.editing = None,
            Some(PanelEvent::Save) => self.save_field(cx),
            None => {}
        }
        Action::None
    }

    fn on_text_input(&mut self, input: &TextInput, cx: &mut EventCx) -> bool {
        if self.editing.is_none() {
            return false;
        }
        cx.redraw();
        self.apply_input(input, cx);
        true
    }
}

/// The typing panel above the keyboard, for `screens/fit_tests.rs`.
#[cfg(test)]
pub(super) fn fit_samples(
    t: &Theme,
    screen: Rect,
    text: &mut crate::gfx::TextRenderer,
    l10n: L10n,
) -> Vec<crate::ui::fit::Parts> {
    let dir = tempfile::tempdir().unwrap();
    let store = crate::store::Store::at(dir.path().join("data"));
    let _ = store.update_settings(|s| s.language = l10n.code().to_owned());
    let panel = InputPanel::new(t, screen, &store.settings().keyboard_layouts, l10n.t("ai-base-url"), "https://…", l10n);
    panel.fit_parts("AI settings panel", text, t, l10n)
}

#[cfg(test)]
mod tests {
    use std::time::Instant;

    use super::super::lookup::LookupPage;
    use super::super::screen::SettingsPage;
    use super::super::screen::tests::{draw, env, tap};
    use super::*;
    use crate::screens::Screen;
    use crate::store::Store;

    #[test]
    fn ai_page_edits_and_clears_settings() {
        let dir = tempfile::tempdir().unwrap();
        let store = Store::at(dir.path().join("data"));
        let (t, screen) = (Theme::for_dpi(300), Rect::new(0, 0, 1272, 1696));
        let e = env(&store);
        let mut lookup = SettingsPage::new(&t, screen, store.clone(), LookupPage::new(e.clone()));
        draw(&mut lookup, &t, screen);
        let row = lookup.control("ai");
        let (Action::Push(pushed), _) = tap(&mut lookup, &t, screen, row) else { panic!("opens AI companion") };
        assert_eq!(pushed.name(), "AI companion");
        assert_eq!(PageId::AiCompanion.summary(&store), "Not set");

        let mut page = SettingsPage::new(&t, screen, store.clone(), AiPage::new(screen, e));
        let type_and_save = |page: &mut SettingsPage<AiPage>, row: RowId, text: &str| {
            draw(page, &t, screen);
            let r = page.control(row);
            tap(page, &t, screen, r);
            assert!(page.page.editing.is_some());
            let mut toast = None;
            let mut cx = EventCx {
                theme: &t,
                screen,
                now: Instant::now(),
                toast: &mut toast,
                forced: &mut vec![],
                needs_redraw: &mut false,
                swipe: &mut None,
                battery: None,
                dark: false,
                l10n: L10n::default(),
            };
            assert!(page.on_text_input(&TextInput::Insert(text.into()), &mut cx));
            let save_rect = page.page.editing.as_ref().unwrap().1.save.rect();
            tap(page, &t, screen, save_rect);
            assert!(page.page.editing.is_none());
        };

        type_and_save(&mut page, "base_url", "https://api.example.com/v1/");
        type_and_save(&mut page, "model", "gemini-2.5-flash");
        type_and_save(&mut page, "api_key", "sk-test-1234567890");
        assert_eq!(store.settings().ai_base_url, "https://api.example.com/v1");
        assert_eq!(store.settings().ai_model, "gemini-2.5-flash");
        assert_eq!(store.settings().ai_api_key, "sk-test-1234567890");
        assert_eq!(PageId::AiCompanion.summary(&store), "gemini-2.5-flash");

        draw(&mut page, &t, screen);
        let clear = page.control("clear_key");
        tap(&mut page, &t, screen, clear);
        assert!(store.settings().ai_api_key.is_empty());
        assert_eq!(PageId::AiCompanion.summary(&store), "Not set");
    }
}
