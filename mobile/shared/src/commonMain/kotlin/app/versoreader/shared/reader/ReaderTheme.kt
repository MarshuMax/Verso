package app.versoreader.shared.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import app.versoreader.shared.core.Theme

/** The interface colours that go with each reading theme. */
internal fun readerColorScheme(theme: Theme): ColorScheme = when (theme) {
    Theme.Light -> lightColorScheme()
    Theme.Sepia -> lightColorScheme(
        primary = Color(0xFF6B4F35),
        onPrimary = Color.White,
        secondaryContainer = Color(0xFFE7D4B5),
        onSecondaryContainer = Color(0xFF3F2E1F),
        background = Color(0xFFF6ECD9),
        onBackground = Color(0xFF4A3828),
        surface = Color(0xFFF1E4CC),
        onSurface = Color(0xFF4A3928),
        surfaceVariant = Color(0xFFEADBC2),
        onSurfaceVariant = Color(0xFF5C4A38),
        outline = Color(0xFF8A765F),
    )
    Theme.Dark -> darkColorScheme(
        primary = Color(0xFF8AB4F8),
        onPrimary = Color(0xFF10233D),
        secondaryContainer = Color(0xFF2B3A4F),
        onSecondaryContainer = Color(0xFFD6E3FF),
        background = Color(0xFF1C1B1A),
        onBackground = Color(0xFFD6D3CE),
        surface = Color(0xFF242322),
        onSurface = Color(0xFFD6D3CE),
        surfaceVariant = Color(0xFF343230),
        onSurfaceVariant = Color(0xFFC0BDB8),
        outline = Color(0xFF8F8C88),
    )
    Theme.Black -> darkColorScheme(
        primary = Color(0xFF7CA6E8),
        onPrimary = Color(0xFF10233D),
        secondaryContainer = Color(0xFF1F2A3A),
        onSecondaryContainer = Color(0xFFC4D4F0),
        background = Color.Black,
        onBackground = Color(0xFFC4C4C4),
        surface = Color(0xFF121212),
        onSurface = Color(0xFFC4C4C4),
        surfaceVariant = Color(0xFF222222),
        onSurfaceVariant = Color(0xFFB8B8B8),
        outline = Color(0xFF888888),
    )
}

/** Book colors are scoped to the reader and never inherit the interface palette. */
@Composable
fun ReadingPaper(theme: Theme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = remember(theme) { readerColorScheme(theme) }, content = content)
}
