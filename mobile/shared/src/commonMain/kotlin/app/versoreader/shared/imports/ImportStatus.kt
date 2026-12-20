package app.versoreader.shared.imports

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.LinkedScan
import app.versoreader.shared.i18n.tr

/** What the import status line shows while folders are scanned and their books are read. */
sealed interface ImportStatus {
    /** Folders are being listed: the line shows a moving bar. */
    data object Listing : ImportStatus

    /** Contents of found books are being read. */
    data class Reading(val read: Int, val total: Int) : ImportStatus

    /** The scan is over: books are ready, or some couldn't be read yet. */
    data class Done(val ready: Int, val failed: Int) : ImportStatus
}

/** The height reserved for the status line on Home and in Library, whether or not it has text. */
val ImportStatusLineHeight: Dp = 32.dp

/** The status line's state for [scan], or null when it has nothing to show. */
fun LinkedScan.importStatus(): ImportStatus? {
    if (stopped) return null
    if (running) return ImportStatus.Listing
    if (unread > 0) {
        val total = maxOf(this.total, (read.toLong() + unread).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        return ImportStatus.Reading(read = read.coerceIn(0, total), total = total)
    }
    if (error != null) return null
    if (folders.isEmpty() && total == 0 && failed == 0) return null
    return ImportStatus.Done(ready = total, failed = failed)
}

/** One status line for Home and Library, in a slot of fixed height. */
@Composable
fun ImportStatusLine(status: ImportStatus?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().height(ImportStatusLineHeight),
        contentAlignment = Alignment.CenterStart,
    ) {
        when (status) {
            null -> Unit
            ImportStatus.Listing -> LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
            is ImportStatus.Reading -> Text(
                text = tr(
                    "import-status-reading",
                    mapOf("read" to status.read.toString(), "total" to status.total.toString()),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            is ImportStatus.Done -> Text(
                text = if (status.failed > 0) {
                    tr("import-status-unreadable", status.failed.toLong())
                } else {
                    tr("import-status-ready", status.ready.toLong())
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (status.failed > 0) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
