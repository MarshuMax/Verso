//! The Settings tab's AI Companion API: read and update the OpenAI-compatible
//! base URL, model and API key over Wi-Fi so readers can paste credentials from
//! a phone or computer instead of typing them on e-ink. The stored API key is
//! never logged or returned raw — responses carry only `has_key` and at most
//! its last four characters (`key_hint`).

use std::sync::Arc;

use serde_json::{Value, json};

use super::http::{Body, Response};
use super::upload::{ActivitySink, err, read_json, restart_first};
use super::{Activity, SettingChange};
use crate::online::ai::{ConfigError, parse_api_key, parse_base_url, parse_model};
use crate::store::{Settings, Store};

const MAX_BODY: usize = 2048;

pub struct Ai {
    store: Store,
    activity: Arc<dyn ActivitySink>,
}

impl Ai {
    pub fn new(store: Store, activity: Arc<dyn ActivitySink>) -> Self {
        Self { store, activity }
    }

    /// `GET /api/ai`
    pub fn get(&self) -> Response {
        Response::json(200, &self.state(&self.store.settings()))
    }

    /// `PUT /api/ai`
    pub fn update(&self, body: &mut Body<'_>) -> Response {
        if self.store.live_data_edited() {
            return Response::json(
                409,
                &json!({
                    "error": restart_first(&self.store),
                    "restart": true,
                }),
            );
        }
        #[derive(serde::Deserialize)]
        struct Update {
            base_url: Option<String>,
            model: Option<String>,
            api_key: Option<String>,
        }
        let update: Update = match read_json(body, MAX_BODY, "Invalid JSON body.") {
            Ok(update) => update,
            Err(response) => return response,
        };
        let parsed_url = match update.base_url {
            Some(raw) => match parse_base_url(&raw) {
                Ok(v) => Some(v),
                Err(why) => return err(400, &self.store.l10n().t(config_error_key(why))),
            },
            None => None,
        };
        let parsed_model = match update.model {
            Some(raw) => match parse_model(&raw) {
                Ok(v) => Some(v),
                Err(why) => return err(400, &self.store.l10n().t(config_error_key(why))),
            },
            None => None,
        };
        let parsed_key = match update.api_key {
            Some(raw) => match parse_api_key(&raw) {
                Ok(v) => Some(v),
                Err(why) => return err(400, &self.store.l10n().t(config_error_key(why))),
            },
            None => None,
        };
        let mut updated = None;
        if let Err(e) = self.store.update_settings(|settings| {
            if let Some(url) = parsed_url {
                settings.ai_base_url = url;
            }
            if let Some(model) = parsed_model {
                settings.ai_model = model;
            }
            if let Some(key) = parsed_key {
                settings.ai_api_key = key;
            }
            updated = Some(settings.clone());
        }) {
            log::error!("web app: saving AI settings: {e:#}");
            return err(500, &self.store.l10n().t("web-ai-save-failed"));
        }
        let settings = updated.unwrap();
        log::info!(
            "web app: updated AI settings (url_set={}, model_set={}, key_set={})",
            !settings.ai_base_url.is_empty(),
            !settings.ai_model.is_empty(),
            !settings.ai_api_key.is_empty()
        );
        self.activity.push(Activity::Setting(SettingChange::AiSaved));
        Response::json(200, &self.state(&settings))
    }

    fn state(&self, settings: &Settings) -> Value {
        let has_key = !settings.ai_api_key.is_empty();
        json!({
            "base_url": settings.ai_base_url,
            "model": settings.ai_model,
            "has_key": has_key,
            "key_hint": has_key.then(|| key_hint(&settings.ai_api_key)),
            "restart": self.store.live_data_edited(),
        })
    }
}

fn key_hint(key: &str) -> String {
    let chars: Vec<char> = key.chars().collect();
    if chars.len() <= 8 {
        return String::new();
    }
    chars[chars.len() - 4..].iter().collect()
}

fn config_error_key(why: ConfigError) -> &'static str {
    match why {
        ConfigError::TooLong => "ai-config-err-too-long",
        ConfigError::InvalidUrl => "ai-config-err-invalid-url",
        ConfigError::InvalidKey => "ai-config-err-invalid-key",
        ConfigError::InvalidModel => "ai-config-err-invalid-model",
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::transfer::translate::tests::Env;

    #[test]
    fn saves_validates_clears_and_never_echoes_raw_ai_key() {
        let env = Env::new();
        let (code, body) = env.get("/api/ai");
        assert_eq!(code, 200);
        assert_eq!(
            body,
            json!({"base_url": "", "model": "", "has_key": false, "key_hint": null, "restart": false})
        );

        let key = "sk-verso-ai-secret-9876543210";
        let (code, body) = env.put(
            "/api/ai",
            json!({
                "base_url": "  https://cliproxy.example.org/v1/ ",
                "model": " gemini-2.5-flash ",
                "api_key": format!("  {key}\n"),
            }),
        );
        assert_eq!(code, 200);
        assert_eq!(
            body,
            json!({
                "base_url": "https://cliproxy.example.org/v1",
                "model": "gemini-2.5-flash",
                "has_key": true,
                "key_hint": "3210",
                "restart": false,
            })
        );
        assert!(!body.to_string().contains("sk-verso-ai-secret"), "GET/PUT must never echo the raw key");
        assert_eq!(env.store.settings().ai_base_url, "https://cliproxy.example.org/v1");
        assert_eq!(env.store.settings().ai_model, "gemini-2.5-flash");
        assert_eq!(env.store.settings().ai_api_key, key);

        // Omitting api_key updates model without wiping the stored key.
        let (code, body) = env.put("/api/ai", json!({"model": "gpt-5-mini"}));
        assert_eq!(code, 200);
        assert_eq!(body["has_key"], true);
        assert_eq!(body["key_hint"], "3210");
        assert_eq!(env.store.settings().ai_api_key, key);
        assert_eq!(env.store.settings().ai_model, "gpt-5-mini");

        // Invalid URL / key / model rejected cleanly with 400.
        assert_eq!(env.put("/api/ai", json!({"base_url": "ftp://bad"})).0, 400);
        assert_eq!(env.put("/api/ai", json!({"api_key": "bad key\r\nX: 1"})).0, 400);
        assert_eq!(env.put("/api/ai", json!({"model": "bad model"})).0, 400);

        // Empty api_key clears the stored key cleanly.
        let (code, body) = env.put("/api/ai", json!({"api_key": ""}));
        assert_eq!(code, 200);
        assert_eq!(body["has_key"], false);
        assert_eq!(body["key_hint"], Value::Null);
        assert!(env.store.settings().ai_api_key.is_empty());

        // Live-data edits lock writes with 409.
        env.store.note_live_data_edit();
        assert_eq!(env.put("/api/ai", json!({"model": "gpt-5-mini"})).0, 409);
    }
}
