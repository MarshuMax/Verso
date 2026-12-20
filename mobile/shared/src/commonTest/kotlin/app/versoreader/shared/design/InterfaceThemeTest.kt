package app.versoreader.shared.design

import androidx.compose.ui.graphics.Color
import app.versoreader.shared.core.AppearancePalette
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class InterfaceThemeTest {
    @Test
    fun systemFollowsNightModeWhileBlackKeepsTheDarkPaletteOnBlack() {
        for (palette in Palette.entries) {
            val light = interfaceScheme(palette, InterfaceMode.Light, systemDark = true)
            val dark = interfaceScheme(palette, InterfaceMode.Dark, systemDark = false)
            val black = interfaceScheme(palette, InterfaceMode.Black, systemDark = false)
            assertNotEquals(light.surface, dark.surface)
            assertEquals(light.surface, interfaceScheme(palette, InterfaceMode.System, false).surface)
            assertEquals(dark.surface, interfaceScheme(palette, InterfaceMode.System, true).surface)
            assertEquals(Color.Black, black.surface)
            assertEquals(dark.onSurface, black.onSurface)
            assertEquals(dark.primary, black.primary)
        }
    }

    @Test
    fun homeTonesAreStablePerBookAndCoverAllFourFamilies() {
        val expected = mapOf(
            "the-waves" to HomeTone.Plum,
            "book-1" to HomeTone.Green,
            "book-2" to HomeTone.Plum,
            "book-3" to HomeTone.Sea,
            "book-4" to HomeTone.Amber,
            "" to HomeTone.Amber,
        )
        for ((id, tone) in expected) {
            assertEquals(tone, homeToneFor(id), "tone for \"$id\"")
            assertEquals(tone, homeToneFor(id), "same book keeps its tone")
        }
        assertEquals(
            HomeTone.entries.toSet(),
            (1..12).map { homeToneFor("book-$it") }.toSet(),
            "every palette family is reachable",
        )
    }

    @Test
    fun everyModernToneUsesItsPaletteFamilyAndWarmKeepsOneScene() {
        val sea = sceneColors(AppearancePalette.Modern, HomeTone.Sea)
        assertEquals(Color(0xFF9CE4DE), sea.sky)
        assertEquals(Color(0xFF152D67), sea.deep)
        val amber = sceneColors(AppearancePalette.Modern, HomeTone.Amber)
        assertEquals(Color(0xFFFFDAAA), amber.sky)
        assertEquals(Color(0xFF6C2C21), amber.deep)
        val green = sceneColors(AppearancePalette.Modern, HomeTone.Green)
        assertEquals(Color(0xFFBCE8CA), green.sky)
        assertEquals(Color(0xFF133D3B), green.deep)
        val plum = sceneColors(AppearancePalette.Modern, HomeTone.Plum)
        assertEquals(Color(0xFFE5C1ED), plum.sky)
        assertEquals(Color(0xFF41224E), plum.deep)
        assertEquals(4, setOf(sea.deep, amber.deep, green.deep, plum.deep).size)

        val warm = sceneColors(AppearancePalette.Warm, HomeTone.Sea)
        assertEquals(Color(0xFF6F3226), warm.deep)
        for (tone in HomeTone.entries) {
            assertEquals(warm, sceneColors(AppearancePalette.Warm, tone), "Warm keeps one scene for every tone")
        }
    }
}
