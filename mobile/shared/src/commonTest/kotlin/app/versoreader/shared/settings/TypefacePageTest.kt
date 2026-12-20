package app.versoreader.shared.settings

import app.versoreader.shared.core.BookFont
import app.versoreader.shared.test.FakeVersoCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TypefacePageTest {
    @Test
    fun textPageLinksToTheTypefacePageAndChoicesKeepTheirFace() {
        val core = FakeVersoCore()
        val settings = core.phoneSettings.copy(typography = core.phoneSettings.typography.copy(font = "Literata"))
        val text = settingsPage(SettingsPage.Text, settings)
        val row = text.rows.filterIsInstance<SettingPageRow>().single { it.id == SettingIds.Typeface }
        assertEquals(SettingsPage.Typeface, (row.target as SettingsTarget.Page).page)
        assertEquals("Literata", (row.value as SettingText.Raw).value)
        assertEquals("reader-settings-font", (settingsPage(SettingsPage.Typeface, settings).title as SettingText.Key).id)

        val fonts = listOf(
            BookFont("Noto Serif", "/system/fonts/NotoSerif.ttc", 2),
            BookFont("Literata", "/fonts/Literata.ttf"),
        )
        val choices = typefaceChoices(fonts, "Lora")
        assertEquals(listOf("Literata", "Lora", "Noto Serif"), choices.map { it.name })
        val lora = choices.first { it.name == "Lora" }
        assertNull(lora.file, "a chosen font the phone didn't list keeps the app's typeface")
        val noto = choices.first { it.name == "Noto Serif" }
        assertEquals("/system/fonts/NotoSerif.ttc", noto.file)
        assertEquals(2, noto.index)

        // A chosen registered font is listed once with its own file and face.
        val chosen = typefaceChoices(fonts, "Noto Serif")
        assertEquals(listOf("Literata", "Noto Serif"), chosen.map { it.name })
        assertEquals("/system/fonts/NotoSerif.ttc", chosen.first { it.name == "Noto Serif" }.file)
        assertEquals("Lora", typefaceChoices(emptyList(), "  ").single().name)
    }

    @Test
    fun searchFiltersTypefacesByNameAndShowsAnEmptyResult() {
        val choices = typefaceChoices(
            listOf(BookFont("Noto Serif", "/system/fonts/NotoSerif.ttc"), BookFont("Literata", "/fonts/Literata.ttf")),
            "Lora",
        )
        assertEquals(listOf("Noto Serif"), filterTypefaces(choices, "noto").map { it.name })
        assertEquals(listOf("Noto Serif"), filterTypefaces(choices, "  SERIF ").map { it.name })
        assertEquals(choices, filterTypefaces(choices, "  "))
        assertEquals(emptyList(), filterTypefaces(choices, "missing font"))
    }
}
