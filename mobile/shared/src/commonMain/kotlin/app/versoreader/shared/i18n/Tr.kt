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
