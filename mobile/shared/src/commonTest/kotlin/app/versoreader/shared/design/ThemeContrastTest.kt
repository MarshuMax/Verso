package app.versoreader.shared.design

import androidx.compose.ui.graphics.Color
import app.versoreader.shared.core.Theme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ThemeContrastTest {
    private fun linear(channel: Float): Double {
        val value = channel.toDouble()
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)

    private fun contrast(foreground: Color, background: Color): Double {
        val first = luminance(foreground)
        val second = luminance(background)
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }

    private fun assertContrast(foreground: Color, background: Color, minimum: Double, label: String) {
        val ratio = contrast(foreground, background)
        assertTrue(ratio >= minimum, "$label contrast is $ratio, below $minimum")
    }

    @Test
    fun everyReadingThemeMeetsReadableContrast() {
        for (theme in Theme.entries) {
            val colors = paperPreviewColors(theme)
            assertContrast(colors.text, colors.background, 7.0, "$theme text")
            if (theme != Theme.Light && theme != Theme.Sepia) {
                assertNotNull(colors.link, "$theme sets a link colour")
            }
            colors.link?.let { assertContrast(it, colors.background, 4.5, "$theme link") }
        }
    }

    @Test
    fun everyAppPaletteMeetsReadableContrastInEveryMode() {
        for (palette in Palette.entries) {
            for (mode in listOf(InterfaceMode.Light, InterfaceMode.Dark, InterfaceMode.Black)) {
                val scheme = interfaceScheme(palette, mode, systemDark = false)
                val label = "$palette $mode"
                assertContrast(scheme.onSurface, scheme.surface, 4.5, "$label onSurface/surface")
                assertContrast(scheme.onSurface, scheme.surfaceVariant, 4.5, "$label onSurface/surfaceVariant")
                assertContrast(scheme.onSurfaceVariant, scheme.surface, 4.5, "$label onSurfaceVariant/surface")
                assertContrast(scheme.onSurfaceVariant, scheme.surfaceVariant, 4.5, "$label onSurfaceVariant/surfaceVariant")
                assertContrast(scheme.primary, scheme.surface, 4.5, "$label primary/surface")
                assertContrast(scheme.primary, scheme.primaryContainer, 4.5, "$label primary/primaryContainer")
                assertContrast(scheme.onPrimary, scheme.primary, 4.5, "$label onPrimary/primary")
                assertContrast(scheme.onPrimaryContainer, scheme.primaryContainer, 4.5, "$label onPrimaryContainer/primaryContainer")
                assertContrast(scheme.inverseOnSurface, scheme.inverseSurface, 4.5, "$label inverseOnSurface/inverseSurface")
            }
        }
    }
}
