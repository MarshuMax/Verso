package app.versoreader.shared.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsPagesTest {
    @Test
    fun helpPagesCarryTheRealVersionAndSourceLink() {
        val about = settingsPage(SettingsPage.HelpAndAbout, settings = null, version = "1.2.3")
        val version = about.rows.filterIsInstance<SettingInfo>().single { it.id == SettingIds.Version }
        assertEquals("1.2.3", (version.value as SettingText.Raw).value)

        for (page in listOf(SettingsPage.License, SettingsPage.Credits)) {
            val data = settingsPage(page, settings = null)
            assertTrue(data.rows.any { it is SettingParagraph }, "$page explains the license")
            val link = data.rows.filterIsInstance<SettingLink>().single()
            assertEquals(SOURCE_URL, link.url)
            assertEquals("https://github.com/ShaderCompilation/Verso", link.url)
        }
        val guide = settingsPage(SettingsPage.Guide, settings = null)
        assertTrue(guide.rows.count { it is SettingHeading } >= 3)
        assertTrue(guide.rows.count { it is SettingParagraph } >= 3)
    }
}
