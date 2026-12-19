package app.versoreader.shared.settings

import app.versoreader.shared.core.AppLanguageState
import app.versoreader.shared.core.AppearanceMode
import app.versoreader.shared.core.AppearancePalette
import app.versoreader.shared.core.FOLLOW_PHONE
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.Strings
import app.versoreader.shared.core.Theme
import kotlin.math.roundToInt

/** Stable page ids; navigation and settings search address pages by these. */
enum class SettingsPage(val id: String) {
    Root("settings"),
    Reading("reading"),
    Text("text"),
    PageLayout("layout"),
    Appearance("appearance"),
    Language("language"),
    HelpAndAbout("about"),
    Guide("guide"),
    License("license"),
    Credits("credits"),
    Search("search"),
}

enum class SettingKind { Page, Switch, Choice, Range, Stepper, Heading, Note, Paragraph, Info, Link }

/** How a choice is drawn. [Menu] is for a list whose length isn't known, such as fonts. */
enum class ChoiceLook { Chips, Menu, List, ThemeCards }

enum class SettingIcon {
    BookOpen, Typeface, BookText, BookA, Palette, Languages, HelpCircle, Info, ScrollText, Heart,
    Sun, Moon, Smartphone, Monitor, ExternalLink,
}

/** A localized message, or a proper name such as a font family that is not translated. */
sealed interface SettingText {
    data class Key(val id: String, val args: Map<String, String> = emptyMap()) : SettingText
    data class Raw(val value: String) : SettingText
    data class Combine(val parts: List<SettingText>, val separator: String = " · ") : SettingText
}

internal fun SettingText.resolve(strings: Strings): String = when (this) {
    is SettingText.Key -> if (args.isEmpty()) strings.t(id) else strings.fmt(id, args)
    is SettingText.Raw -> value
    is SettingText.Combine -> parts.joinToString(separator) { it.resolve(strings) }
}

/** Where Settings was opened from; later phases add rows for an open book when it came from the reader. */
data class SettingsOrigin(val fromReader: Boolean = false, val fixedPage: Boolean = false)

sealed interface SettingsTarget {
    data class Page(val page: SettingsPage) : SettingsTarget
    data object Dictionaries : SettingsTarget
}

/** One row of a settings page, built from the current settings for rendering and search. */
sealed interface SettingRow {
    val id: String
    val kind: SettingKind
    val name: SettingText
    val hint: SettingText?
    val words: String?
}

data class SettingPageRow(
    override val id: String,
    override val name: SettingText,
    val target: SettingsTarget,
    val icon: SettingIcon? = null,
    val value: SettingText? = null,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Page
}

data class SettingSwitch(
    override val id: String,
    override val name: SettingText,
    val checked: Boolean,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Switch
}

data class SettingChoiceOption(
    val value: String,
    val name: SettingText,
    val hint: SettingText? = null,
    val icon: SettingIcon? = null,
    val themeSample: AppearancePalette? = null,
)

data class SettingChoice(
    override val id: String,
    override val name: SettingText,
    val options: List<SettingChoiceOption>,
    val selected: String,
    val look: ChoiceLook = ChoiceLook.Chips,
    /** True for a list that shows no heading above its options. */
    val bare: Boolean = false,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Choice
}

data class SettingRange(
    override val id: String,
    override val name: SettingText,
    val value: Int,
    val min: Int,
    val max: Int,
    val step: Int,
    val valueKey: String,
    val valueArg: String,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Range

    fun snap(value: Float): Int {
        if (step <= 0) return value.roundToInt().coerceIn(min, max)
        val clamped = value.coerceIn(min.toFloat(), max.toFloat())
        return (min + ((clamped - min) / step).roundToInt() * step).coerceIn(min, max)
    }
}

data class SettingStepper(
    override val id: String,
    override val name: SettingText,
    val value: Int,
    val min: Int,
    val max: Int,
    val step: Int,
    val valueKey: String,
    val valueArg: String,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Stepper
}

data class SettingHeading(
    override val id: String,
    override val name: SettingText,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Heading
    override val hint: SettingText? = null
    override val words: String? = null
}

data class SettingNote(
    override val id: String,
    override val name: SettingText,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Note
    override val hint: SettingText? = null
    override val words: String? = null
}

data class SettingParagraph(
    override val id: String,
    override val name: SettingText,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Paragraph
    override val hint: SettingText? = null
    override val words: String? = null
}

data class SettingInfo(
    override val id: String,
    override val name: SettingText,
    val value: SettingText,
    val icon: SettingIcon? = null,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Info
}

data class SettingLink(
    override val id: String,
    override val name: SettingText,
    val url: String,
    val icon: SettingIcon? = null,
    override val hint: SettingText? = null,
    override val words: String? = null,
) : SettingRow {
    override val kind: SettingKind = SettingKind.Link
}

data class SettingsPageData(
    val page: SettingsPage,
    val title: SettingText,
    val rows: List<SettingRow>,
)

/** Stable row ids used by the pages, actions and tests. */
internal object SettingIds {
    const val Dictionaries = "dictionaries"
    const val TextSize = "text-size"
    const val Paper = "paper"
    const val Typeface = "typeface"
    const val LineSpacing = "line-spacing"
    const val Margins = "margins"
    const val AppTheme = "theme"
    const val AppMode = "mode"
    const val AppLanguage = "app-language"
    const val Version = "version"
    const val Source = "source"
    const val TextSectionPage = "text-section-page"
    const val TextSectionLetters = "text-section-letters"
    const val TextSectionLines = "text-section-lines"
    const val LayoutSectionMargins = "layout-section-margins"
    const val TextNote = "text-note"
    const val LayoutNote = "layout-note"
    const val AppearanceNote = "appearance-note"
    const val LanguageNote = "language-note"
}

internal const val SOURCE_URL = "https://github.com/ShaderCompilation/Verso"

internal fun Theme.settingValue(): String = when (this) {
    Theme.Light -> "light"
    Theme.Sepia -> "sepia"
    Theme.Dark -> "dark"
    Theme.Black -> "black"
}

internal fun themeFromSettingValue(value: String): Theme? = when (value) {
    "light" -> Theme.Light
    "sepia" -> Theme.Sepia
    "dark" -> Theme.Dark
    "black" -> Theme.Black
    else -> null
}

internal fun AppearancePalette.settingValue(): String = when (this) {
    AppearancePalette.Modern -> "modern"
    AppearancePalette.Warm -> "warm"
}

internal fun appPaletteFromSettingValue(value: String): AppearancePalette? = when (value) {
    "modern" -> AppearancePalette.Modern
    "warm" -> AppearancePalette.Warm
    else -> null
}

internal fun AppearanceMode.settingValue(): String = when (this) {
    AppearanceMode.System -> "system"
    AppearanceMode.Light -> "light"
    AppearanceMode.Dark -> "dark"
    AppearanceMode.Black -> "black"
}

internal fun appModeFromSettingValue(value: String): AppearanceMode? = when (value) {
    "system" -> AppearanceMode.System
    "light" -> AppearanceMode.Light
    "dark" -> AppearanceMode.Dark
    "black" -> AppearanceMode.Black
    else -> null
}

private fun AppearancePalette.nameKey(): String = when (this) {
    AppearancePalette.Modern -> "settings-theme-modern"
    AppearancePalette.Warm -> "settings-theme-warm"
}

private fun AppearanceMode.nameKey(): String = when (this) {
    AppearanceMode.System -> "settings-mode-system"
    AppearanceMode.Light -> "settings-mode-light"
    AppearanceMode.Dark -> "settings-mode-dark"
    AppearanceMode.Black -> "settings-mode-black"
}

internal fun key(id: String, vararg args: Pair<String, String>): SettingText.Key =
    SettingText.Key(id, if (args.isEmpty()) emptyMap() else mapOf(*args))

/** Builds a page's rows from the current settings; null settings leaves data pages empty. */
fun settingsPage(
    page: SettingsPage,
    settings: PhoneSettings?,
    fonts: List<String> = emptyList(),
    origin: SettingsOrigin = SettingsOrigin(),
    language: AppLanguageState = AppLanguageState(),
    version: String = "",
): SettingsPageData =
    when (page) {
        SettingsPage.Root -> SettingsPageData(page, key("settings-title"), rootRows(settings, language))
        SettingsPage.Reading -> SettingsPageData(
            page, key("settings-reading"), settings?.let(::readingRows).orEmpty(),
        )
        SettingsPage.Text -> SettingsPageData(
            page, key("settings-text"), settings?.let { textRows(it, fonts) }.orEmpty(),
        )
        SettingsPage.PageLayout -> SettingsPageData(
            page, key("settings-page-layout"), settings?.let(::layoutRows).orEmpty(),
        )
        SettingsPage.Appearance -> SettingsPageData(
            page, key("settings-appearance"), settings?.let { appearanceRows(it, language) }.orEmpty(),
        )
        SettingsPage.Language -> SettingsPageData(page, key("settings-language"), languageRows(language))
        SettingsPage.HelpAndAbout -> SettingsPageData(page, key("settings-help-about"), helpRows(version))
        SettingsPage.Guide -> SettingsPageData(page, key("settings-guide"), guideRows())
        SettingsPage.License -> SettingsPageData(page, key("settings-license"), licenseRows())
        SettingsPage.Credits -> SettingsPageData(page, key("settings-credits"), creditsRows())
        SettingsPage.Search -> SettingsPageData(page, key("settings-search"), emptyList())
    }

private fun rootRows(settings: PhoneSettings?, language: AppLanguageState): List<SettingRow> = listOf(
    SettingPageRow(
        id = SettingsPage.Reading.id,
        name = key("settings-reading"),
        hint = key("settings-reading-hint"),
        icon = SettingIcon.BookOpen,
        words = "settings-words-reading",
        target = SettingsTarget.Page(SettingsPage.Reading),
    ),
    SettingPageRow(
        id = SettingsPage.Appearance.id,
        name = key("settings-appearance"),
        value = settings?.let {
            SettingText.Combine(
                listOf(
                    key(it.appPalette.nameKey()),
                    key(it.appMode.nameKey()),
                    SettingText.Raw(language.resolvedName),
                ),
            )
        },
        icon = SettingIcon.Palette,
        words = "settings-words-appearance",
        target = SettingsTarget.Page(SettingsPage.Appearance),
    ),
    SettingPageRow(
        id = SettingIds.Dictionaries,
        name = key("dictionaries-title"),
        hint = key("settings-dictionaries-hint"),
        icon = SettingIcon.BookA,
        words = "settings-words-dictionaries",
        target = SettingsTarget.Dictionaries,
    ),
    SettingPageRow(
        id = SettingsPage.HelpAndAbout.id,
        name = key("settings-help-about"),
        hint = key("settings-help-about-hint"),
        icon = SettingIcon.HelpCircle,
        words = "settings-words-help-about",
        target = SettingsTarget.Page(SettingsPage.HelpAndAbout),
    ),
)

private fun readingRows(settings: PhoneSettings): List<SettingRow> {
    val font = settings.typography.font.ifBlank { "Lora" }
    val size = settings.typography.sizePt.roundToInt()
    return listOf(
        SettingPageRow(
            id = SettingsPage.Text.id,
            name = key("settings-text"),
            value = key("settings-reading-text-value", "font" to font, "size" to size.toString()),
            icon = SettingIcon.Typeface,
            words = "settings-words-text",
            target = SettingsTarget.Page(SettingsPage.Text),
        ),
        SettingPageRow(
            id = SettingsPage.PageLayout.id,
            name = key("settings-page-layout"),
            value = key("settings-reading-layout-value", "mm" to settings.pageLayout.marginsSides.toString()),
            icon = SettingIcon.BookText,
            words = "settings-words-layout",
            target = SettingsTarget.Page(SettingsPage.PageLayout),
        ),
    )
}

private fun themeOptions(): List<SettingChoiceOption> = listOf(
    SettingChoiceOption(Theme.Light.settingValue(), key("reader-theme-light")),
    SettingChoiceOption(Theme.Sepia.settingValue(), key("reader-theme-sepia")),
    SettingChoiceOption(Theme.Dark.settingValue(), key("reader-theme-dark")),
    SettingChoiceOption(Theme.Black.settingValue(), key("reader-theme-black")),
)

private fun appearanceRows(settings: PhoneSettings, language: AppLanguageState): List<SettingRow> {
    val languageName = language.supported.firstOrNull { it.code == language.choice }?.name ?: language.resolvedName
    val languageValue = if (language.choice == FOLLOW_PHONE) {
        SettingText.Combine(listOf(key("settings-language-follow"), SettingText.Raw(language.resolvedName)))
    } else {
        SettingText.Raw(languageName)
    }
    return listOf(
        SettingPageRow(
            id = SettingsPage.Language.id,
            name = key("settings-language"),
            value = languageValue,
            icon = SettingIcon.Languages,
            words = "settings-words-language",
            target = SettingsTarget.Page(SettingsPage.Language),
        ),
        SettingChoice(
            id = SettingIds.AppTheme,
            name = key("settings-theme"),
            look = ChoiceLook.ThemeCards,
            options = listOf(
                SettingChoiceOption(
                    AppearancePalette.Modern.settingValue(),
                    key("settings-theme-modern"),
                    themeSample = AppearancePalette.Modern,
                ),
                SettingChoiceOption(
                    AppearancePalette.Warm.settingValue(),
                    key("settings-theme-warm"),
                    themeSample = AppearancePalette.Warm,
                ),
            ),
            selected = settings.appPalette.settingValue(),
            words = "settings-words-theme",
        ),
        SettingChoice(
            id = SettingIds.AppMode,
            name = key("settings-mode"),
            look = ChoiceLook.List,
            options = listOf(
                SettingChoiceOption(AppearanceMode.Light.settingValue(), key("settings-mode-light"), icon = SettingIcon.Sun),
                SettingChoiceOption(AppearanceMode.Dark.settingValue(), key("settings-mode-dark"), icon = SettingIcon.Moon),
                SettingChoiceOption(AppearanceMode.Black.settingValue(), key("settings-mode-black"), icon = SettingIcon.Smartphone),
                SettingChoiceOption(AppearanceMode.System.settingValue(), key("settings-mode-system"), icon = SettingIcon.Monitor),
            ),
            selected = settings.appMode.settingValue(),
            words = "settings-words-mode",
        ),
        SettingNote(SettingIds.AppearanceNote, key("settings-appearance-note")),
    )
}

private fun languageRows(language: AppLanguageState): List<SettingRow> {
    val followHint = if (language.phoneUnsupported) {
        key("settings-language-unsupported", "name" to language.phoneName)
    } else {
        SettingText.Raw(language.phoneName)
    }
    val options = buildList {
        add(SettingChoiceOption(FOLLOW_PHONE, key("settings-language-follow"), hint = followHint))
        language.supported.forEach { locale -> add(SettingChoiceOption(locale.code, SettingText.Raw(locale.name))) }
    }
    return listOf(
        SettingNote(SettingIds.LanguageNote, key("settings-language-note")),
        SettingChoice(
            id = SettingIds.AppLanguage,
            name = key("settings-language"),
            options = options,
            selected = language.choice,
            look = ChoiceLook.List,
            bare = true,
            words = "settings-words-language",
        ),
    )
}

private fun helpRows(version: String): List<SettingRow> = listOf(
    SettingPageRow(
        id = SettingsPage.Guide.id,
        name = key("settings-guide"),
        hint = key("settings-guide-hint"),
        icon = SettingIcon.BookOpen,
        words = "settings-words-guide",
        target = SettingsTarget.Page(SettingsPage.Guide),
    ),
    SettingInfo(
        id = SettingIds.Version,
        name = key("settings-version"),
        value = SettingText.Raw(version),
        icon = SettingIcon.Info,
        words = "settings-words-version",
    ),
    SettingPageRow(
        id = SettingsPage.License.id,
        name = key("settings-license"),
        icon = SettingIcon.ScrollText,
        words = "settings-words-license",
        target = SettingsTarget.Page(SettingsPage.License),
    ),
    SettingPageRow(
        id = SettingsPage.Credits.id,
        name = key("settings-credits"),
        icon = SettingIcon.Heart,
        words = "settings-words-credits",
        target = SettingsTarget.Page(SettingsPage.Credits),
    ),
)

private fun guideRows(): List<SettingRow> = listOf(
    SettingHeading("guide-reading-title", key("settings-guide-reading-title")),
    SettingParagraph("guide-reading", key("settings-guide-reading")),
    SettingHeading("guide-library-title", key("settings-guide-library-title")),
    SettingParagraph("guide-library", key("settings-guide-library")),
    SettingHeading("guide-settings-title", key("settings-guide-settings-title")),
    SettingParagraph("guide-settings", key("settings-guide-settings")),
    SettingHeading("guide-highlights-title", key("settings-guide-highlights-title")),
    SettingParagraph("guide-highlights", key("settings-guide-highlights")),
    SettingHeading("guide-dictionaries-title", key("settings-guide-dictionaries-title")),
    SettingParagraph("guide-dictionaries", key("settings-guide-dictionaries")),
    SettingHeading("guide-appearance-title", key("settings-guide-appearance-title")),
    SettingParagraph("guide-appearance", key("settings-guide-appearance")),
)

private fun sourceLink() = SettingLink(
    id = SettingIds.Source,
    name = key("settings-license-source"),
    url = SOURCE_URL,
    icon = SettingIcon.ExternalLink,
    hint = SettingText.Raw(SOURCE_URL),
    words = "settings-words-source",
)

private fun licenseRows(): List<SettingRow> = listOf(
    SettingParagraph("license-agpl", key("settings-license-agpl")),
    sourceLink(),
    SettingParagraph("license-fonts", key("settings-license-fonts")),
    SettingParagraph("license-icons", key("settings-license-icons")),
    SettingParagraph("license-engines", key("settings-license-engines")),
    SettingParagraph("license-libraries", key("settings-license-libraries")),
    SettingParagraph("license-data", key("settings-license-data")),
    SettingParagraph("license-deps", key("settings-license-deps")),
)

private fun creditsRows(): List<SettingRow> = listOf(
    SettingParagraph("credits-fonts", key("settings-credits-fonts")),
    SettingParagraph("credits-icons", key("settings-credits-icons")),
    SettingParagraph("credits-source", key("settings-credits-source")),
    sourceLink(),
)

private fun textRows(settings: PhoneSettings, fonts: List<String>): List<SettingRow> {
    val currentFont = settings.typography.font.ifBlank { "Lora" }
    val fontOptions = (fonts + currentFont).filter { it.isNotBlank() }.distinct().sorted()
    return listOf(
        SettingHeading(SettingIds.TextSectionPage, key("settings-section-page")),
        SettingStepper(
            id = SettingIds.TextSize,
            name = key("reader-settings-size"),
            value = settings.typography.sizePt.roundToInt(),
            min = FONT_SIZE_MIN,
            max = FONT_SIZE_MAX,
            step = 1,
            valueKey = "reader-settings-size-value",
            valueArg = "size",
            words = "settings-words-size",
        ),
        SettingChoice(
            id = SettingIds.Paper,
            name = key("reader-settings-theme"),
            options = themeOptions(),
            selected = settings.theme.settingValue(),
            words = "settings-words-paper",
        ),
        SettingHeading(SettingIds.TextSectionLetters, key("settings-section-letters")),
        SettingChoice(
            id = SettingIds.Typeface,
            name = key("reader-settings-font"),
            options = fontOptions.map { SettingChoiceOption(it, SettingText.Raw(it)) },
            selected = currentFont,
            look = ChoiceLook.Menu,
            words = "settings-words-typeface",
        ),
        SettingHeading(SettingIds.TextSectionLines, key("settings-section-lines")),
        SettingRange(
            id = SettingIds.LineSpacing,
            name = key("reader-settings-line-spacing"),
            value = settings.typography.lineSpacing,
            min = LINE_SPACING_MIN,
            max = LINE_SPACING_MAX,
            step = 5,
            valueKey = "reader-settings-line-spacing-value",
            valueArg = "percent",
            words = "settings-words-line-spacing",
        ),
        SettingNote(SettingIds.TextNote, key("settings-text-note")),
    )
}

private fun layoutRows(settings: PhoneSettings): List<SettingRow> = listOf(
    SettingHeading(SettingIds.LayoutSectionMargins, key("settings-section-margins")),
    SettingRange(
        id = SettingIds.Margins,
        name = key("reader-settings-margins"),
        value = settings.pageLayout.marginsSides,
        min = MARGINS_MIN,
        max = MARGINS_MAX,
        step = 1,
        valueKey = "reader-settings-margins-value",
        valueArg = "mm",
        words = "settings-words-margins",
    ),
    SettingNote(SettingIds.LayoutNote, key("settings-layout-note")),
)
