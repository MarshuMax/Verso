#[path = "../verso-core/i18n_build.rs"]
mod i18n_build;

fn main() {
    i18n_build::embed_locales();
}
