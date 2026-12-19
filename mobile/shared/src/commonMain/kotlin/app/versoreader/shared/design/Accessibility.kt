package app.versoreader.shared.design

import androidx.compose.runtime.Composable

/** Announces a short message to screen readers; null or blank is ignored. */
@Composable
internal expect fun AccessibilityAnnouncement(text: String?)
