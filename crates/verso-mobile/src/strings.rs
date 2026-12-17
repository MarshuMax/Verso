//! Phone interface strings: this crate's `locales/<code>.ftl` files embedded
//! in the shared core i18n machinery and served by [`Strings`].

use std::collections::HashMap;
use std::sync::{Arc, OnceLock};

use fluent_bundle::FluentValue;
use verso_core::i18n::{L10n, RawLocales, Registry};

pub(crate) use verso_core::i18n::DEFAULT_CODE;

const RAW_LOCALES: RawLocales = include!(concat!(env!("OUT_DIR"), "/locales.rs"));

static REGISTRY: Registry = Registry::new(RAW_LOCALES);

pub(crate) fn locale(code: &str) -> L10n {
    REGISTRY.locale(code)
}

pub(crate) fn normalize_code(code: &str) -> &'static str {
    REGISTRY.normalize_code(code)
}

pub(crate) fn locales() -> &'static [L10n] {
    static HANDLES: OnceLock<Vec<L10n>> = OnceLock::new();
    HANDLES.get_or_init(|| REGISTRY.locales().to_vec()).as_slice()
}

/// One language the app has interface messages for.
#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct LocaleInfo {
    pub code: String,
    pub name: String,
}

/// The interface messages in one language, backed by Fluent.
#[derive(uniffi::Object)]
pub struct Strings {
    l10n: L10n,
}

#[uniffi::export]
impl Strings {
    #[uniffi::constructor]
    pub fn new(language: String) -> Arc<Self> {
        Arc::new(Self { l10n: locale(&language) })
    }

    /// The resolved language code (`"en"` for an unknown language).
    pub fn code(&self) -> String {
        self.l10n.code().to_owned()
    }

    /// The language's own name, as its `locale-name` message gives it.
    pub fn name(&self) -> String {
        self.l10n.name().to_owned()
    }

    /// Formats a message with no arguments, falling back to English.
    pub fn t(&self, id: String) -> String {
        self.l10n.t(&id).into_owned()
    }

    /// Formats a message with arguments, falling back to English.
    pub fn fmt(&self, id: String, args: HashMap<String, String>) -> String {
        let pairs: Vec<(&str, FluentValue<'_>)> =
            args.iter().map(|(key, value)| (key.as_str(), value.as_str().into())).collect();
        self.l10n.fmt(&id, &pairs)
    }

    /// Formats a plural message with `count`.
    pub fn count(&self, id: String, count: u64) -> String {
        self.l10n.count(&id, count as usize)
    }

    /// Every language compiled into the app, English first.
    pub fn locales(&self) -> Vec<LocaleInfo> {
        locales().iter().map(|l10n| LocaleInfo { code: l10n.code().to_owned(), name: l10n.name().to_owned() }).collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn strings_resolve_locales_and_fall_back_to_english() {
        let english = Strings::new("en".into());
        assert_eq!(english.code(), "en");
        assert_eq!(english.name(), "English");
        assert_eq!(english.t("locale-name".into()), "English");
        assert_eq!(english.count("locale-name".into(), 2), "English");
        assert_eq!(english.fmt("locale-name".into(), HashMap::new()), "English");
        let unknown = Strings::new("xx-YY".into());
        assert_eq!(unknown.code(), "en");
        assert_eq!(unknown.name(), "English");
        assert_eq!(english.locales(), vec![LocaleInfo { code: "en".into(), name: "English".into() }]);
    }

    #[test]
    fn import_messages_word_every_error_and_name_the_size_limits() {
        let en = Strings::new("en".into());
        for id in [
            "import-error-invalid-name",
            "import-error-unsupported-format",
            "import-error-name-too-long",
            "import-error-invalid-book",
            "import-error-hidden-text",
            "import-error-duplicate",
            "import-error-no-space",
            "import-error-io",
            "import-error-worker-gone",
            "import-error-unreadable",
        ] {
            assert_ne!(en.t(id.into()), id, "missing {id}");
        }
        let limit =
            |value: &str| en.fmt("import-error-too-large".into(), HashMap::from([("limit".into(), value.into())]));
        assert!(limit("markdown").contains("16 MB"));
        assert!(limit("fb2-or-text").contains("256 MB"));
        assert!(limit("book").contains("2 GB"));
        assert_eq!(en.count("import-summary-imported".into(), 1), "1 book was imported.");
        assert_eq!(en.count("import-summary-imported".into(), 2), "2 books were imported.");
        assert_eq!(en.count("import-summary-failed".into(), 2), "2 files couldn't be imported:");
        assert_eq!(
            en.fmt(
                "import-progress-count".into(),
                HashMap::from([("done".into(), "1".into()), ("total".into(), "3".into())])
            ),
            "1 of 3 files done"
        );
    }
}
