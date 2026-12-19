package app.versoreader.shared.settings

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
    Search("search"),
}

enum class SettingKind { Page, Switch, Choice, Range, Stepper, Heading, Note }

enum class SettingIcon { BookOpen, Typeface, BookText, BookA }

/** A localized message, or a proper name such as a font family that is not translated. */
sealed interface SettingText {
    data class Key(val id: String, val args: Map<String, String> = emptyMap()) : SettingText
    data class Raw(val value: String) : SettingText
}

internal fun SettingText.resolve(strings: Strings): String = when (this) {
    is SettingText.Key -> if (args.isEmpty()) strings.t(id) else strings.fmt(id, args)
    is SettingText.Raw -> value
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

data class SettingChoiceOption(val value: String, val name: SettingText)

data class SettingChoice(
    override val id: String,
    override val name: SettingText,
    val options: List<SettingChoiceOption>,
    val selected: String,
    /** A menu instead of segments, for a list whose length isn't known. */
    val menu: Boolean = false,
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
    const val TextSectionPage = "text-section-page"
    const val TextSectionLetters = "text-section-letters"
    const val TextSectionLines = "text-section-lines"
    const val LayoutSectionMargins = "layout-section-margins"
    const val TextNote = "text-note"
    const val LayoutNote = "layout-note"
}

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

private fun key(id: String, vararg args: Pair<String, String>): SettingText.Key =
    SettingText.Key(id, if (args.isEmpty()) emptyMap() else mapOf(*args))

/** Builds a page's rows from the current settings; null settings leaves data pages empty. */
fun settingsPage(
    page: SettingsPage,
    settings: PhoneSettings?,
    fonts: List<String> = emptyList(),
    origin: SettingsOrigin = SettingsOrigin(),
): SettingsPageData =
    when (page) {
        SettingsPage.Root -> SettingsPageData(page, key("settings-title"), rootRows())
        SettingsPage.Reading -> SettingsPageData(
            page, key("settings-reading"), settings?.let(::readingRows).orEmpty(),
        )
        SettingsPage.Text -> SettingsPageData(
            page, key("settings-text"), settings?.let { textRows(it, fonts) }.orEmpty(),
        )
        SettingsPage.PageLayout -> SettingsPageData(
            page, key("settings-page-layout"), settings?.let(::layoutRows).orEmpty(),
        )
        SettingsPage.Search -> SettingsPageData(page, key("settings-search"), emptyList())
    }

private fun rootRows(): List<SettingRow> = listOf(
    SettingPageRow(
        id = SettingsPage.Reading.id,
        name = key("settings-reading"),
        hint = key("settings-reading-hint"),
        icon = SettingIcon.BookOpen,
        words = "settings-words-reading",
        target = SettingsTarget.Page(SettingsPage.Reading),
    ),
    SettingPageRow(
        id = SettingIds.Dictionaries,
        name = key("dictionaries-title"),
        hint = key("settings-dictionaries-hint"),
        icon = SettingIcon.BookA,
        words = "settings-words-dictionaries",
        target = SettingsTarget.Dictionaries,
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
            menu = true,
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
