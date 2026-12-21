package app.versoreader.shared.reader

import app.versoreader.shared.settings.MarginPreset
import app.versoreader.shared.settings.ProgressBarStyle
import app.versoreader.shared.settings.ReaderBarField
import app.versoreader.shared.settings.withFooterField
import app.versoreader.shared.settings.withHeaderField
import app.versoreader.shared.settings.withMarginPreset
import app.versoreader.shared.settings.withProgressStyle
import app.versoreader.shared.test.FakeVersoCore
import kotlin.test.Test
import kotlin.test.assertTrue

class ReaderFurnitureTest {
    /** The engine keeps margin + 3 mm bar + line strip free of text; the furniture must not leave it. */
    @Test
    fun furnitureStaysInsideTheRoomKeptFreeOfText() {
        for (preset in MarginPreset.entries) for (style in ProgressBarStyle.entries) for (fixed in listOf(false, true)) {
            val layout = FakeVersoCore().phoneSettings
                .withHeaderField(ReaderBarField.Title)
                .withFooterField(left = true, field = ReaderBarField.Chapter)
                .withMarginPreset(preset)
                .withProgressStyle(style)
                .pageLayout
            val place = furniturePlacement(layout, fixed)
            val name = "$preset $style fixed=$fixed $place"
            val marginMm = if (fixed) 2 else preset.mm
            val dp = 160f / 25.4f
            assertTrue(place.footerCenter + FURNITURE_TEXT_HALF_DP <= place.footerRoom, name)
            assertTrue(place.footerRoom <= (marginMm + 3 + 1.2f) * dp + 0.01f, name)
            assertTrue(place.footerCenter - FURNITURE_TEXT_HALF_DP >= 0f, name)
            assertTrue(place.headerCenter - FURNITURE_TEXT_HALF_DP >= 0f, name)
            assertTrue(place.headerCenter + FURNITURE_TEXT_HALF_DP <= (marginMm + 3) * dp, name)
            if (style != ProgressBarStyle.Off) {
                assertTrue(place.lineCenter >= 3f, name)
                assertTrue(place.lineCenter + 3f <= place.footerCenter - FURNITURE_TEXT_HALF_DP + 2f, name)
            }
        }
    }
}
