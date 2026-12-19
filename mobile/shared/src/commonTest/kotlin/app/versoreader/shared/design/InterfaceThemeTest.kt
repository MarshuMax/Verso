package app.versoreader.shared.design

import androidx.compose.ui.graphics.Color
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
}
