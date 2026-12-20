package app.versoreader.shared.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import app.versoreader.shared.core.Theme

/**
 * A reader colour scheme: the app's interface palette (base, ink, accent, dye, shade)
 * stays in place for overlays and sheets, while the page background and ink follow
 * the book's reading paper.
 */
internal fun readerColorScheme(theme: Theme, chrome: ColorScheme): ColorScheme {
    val (background, ink) = when (theme) {
        Theme.Light -> Color(0xFFFFFFFF) to Color(0xFF191922)
        Theme.Sepia -> Color(0xFFF6ECD9) to Color(0xFF4A3828)
        Theme.Dark -> Color(0xFF1C1B1A) to Color(0xFFD6D3CE)
        Theme.Black -> Color.Black to Color(0xFFC4C4C4)
    }
    return chrome.copy(background = background, onBackground = ink)
}

/** Book colors and reader chrome are scoped to the reader and never leak to the app. */
@Composable
fun ReadingPaper(theme: Theme, content: @Composable () -> Unit) {
    val chrome = MaterialTheme.colorScheme
    MaterialTheme(colorScheme = remember(theme, chrome) { readerColorScheme(theme, chrome) }, content = content)
}
