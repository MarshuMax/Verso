package app.versoreader.shared.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import app.versoreader.shared.core.Strings

/** The current language's strings, provided at the app root. */
val LocalStrings = staticCompositionLocalOf<Strings> { error("LocalStrings is not provided") }

/** Formats a Fluent message with no arguments. */
@Composable
fun tr(id: String): String {
    val strings = LocalStrings.current
    return remember(strings, id) { strings.t(id) }
}

/** Formats a Fluent message with arguments. */
@Composable
fun tr(id: String, args: Map<String, String>): String {
    val strings = LocalStrings.current
    return remember(strings, id, args) { strings.fmt(id, args) }
}

/** Formats a plural Fluent message with `count`. */
@Composable
fun tr(id: String, count: Long): String {
    val strings = LocalStrings.current
    return remember(strings, id, count) { strings.count(id, count) }
}

/** Wraps untrusted text (a file name or book title) in FSI…PDI for a Fluent argument. */
internal fun isolateBidi(text: String): String = "\u2068$text\u2069"

/**
 * Makes a provider's file or folder name safe to show: drops control and bidi override
 * characters, collapses whitespace and bounds the length. Wrap the result in [isolateBidi].
 */
internal fun safeDisplayName(text: String, maxChars: Int = 120): String {
    val cleaned = buildString {
        var space = false
        for (ch in text) {
            val spaceLike = ch.isWhitespace() || ch == '\u2028' || ch == '\u2029'
            val drop = ch.isISOControl() || ch == '\u200E' || ch == '\u200F' || ch == '\u061C' ||
                ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069' || ch == '\uFEFF'
            if (spaceLike || drop) {
                if (spaceLike && isNotEmpty()) space = true
            } else {
                if (space) {
                    append(' ')
                    space = false
                }
                append(ch)
            }
        }
    }
    if (cleaned.length <= maxChars) return cleaned
    val end = if (cleaned[maxChars - 1].isHighSurrogate()) maxChars - 1 else maxChars
    return cleaned.substring(0, end).trimEnd() + "…"
}
