package app.versoreader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView

@Suppress("DEPRECATION")
@Composable
internal actual fun AccessibilityAnnouncement(text: String?) {
    val view = LocalView.current
    LaunchedEffect(text) {
        if (!text.isNullOrBlank()) view.announceForAccessibility(text)
    }
}
