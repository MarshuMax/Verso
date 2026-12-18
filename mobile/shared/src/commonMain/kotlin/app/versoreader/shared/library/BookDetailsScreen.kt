package app.versoreader.shared.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.BookDetails
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.BookStatus
import app.versoreader.shared.covers.BookCover
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons
import coil3.ImageLoader

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun BookDetailsScreen(
    book: BookItem,
    details: BookDetails?,
    loading: Boolean,
    imageLoader: ImageLoader,
    onBack: () -> Unit,
    onRead: () -> Unit,
    onDelete: () -> Unit,
    onMarkFinished: (Boolean) -> Unit,
) {
    BackHandler(enabled = true) { onBack() }
    var confirmDelete by rememberSaveable(book.id) { mutableStateOf(false) }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(tr("book-details-title")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(VersoIcons.ArrowBack, contentDescription = tr("library-back"))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BookCover(
                coverKey = book.coverKey,
                title = book.title,
                imageLoader = imageLoader,
                modifier = Modifier.width(160.dp).aspectRatio(2f / 3f),
            )
            Text(
                text = book.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = book.authors.ifBlank { tr("book-author-unknown") },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (book.series.isNotBlank()) {
                val series = if (book.seriesNumber.isNotBlank()) {
                    tr(
                        "book-series-number",
                        mapOf("series" to book.series, "number" to book.seriesNumber),
                    )
                } else {
                    book.series
                }
                Text(
                    text = series,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (book.format.isNotBlank()) {
                Text(
                    text = tr("book-details-format", mapOf("format" to book.format)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (details != null) {
                Text(
                    text = tr("book-details-status", mapOf("status" to statusLabel(details.status))),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (details.progress > 0 || details.lastOpened > 0) {
                    val fraction = (details.progress / 10_000f).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val percent = ((details.progress + 50) / 100).coerceIn(0, 100)
                    Text(
                        text = tr("reading-progress", mapOf("percent" to percent.toString())),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (loading) {
                CircularProgressIndicator()
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onRead,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(tr("book-read"))
            }
            if (details != null) {
                val finished = details.finished
                Button(
                    onClick = { onMarkFinished(!finished) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(tr(if (finished) "library-action-mark-unfinished" else "library-action-mark-finished"))
                }
            }
            OutlinedButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(VersoIcons.Delete, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("library-action-delete"))
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("library-delete-book-title")) },
            text = { Text(tr("library-delete-book-body", mapOf("title" to isolateBidi(book.title)))) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                    },
                ) {
                    Text(tr("library-action-delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(tr("common-cancel"))
                }
            },
        )
    }
}

@Composable
private fun statusLabel(status: BookStatus): String = tr(
    when (status) {
        BookStatus.Reading -> "book-status-reading"
        BookStatus.Unread -> "book-status-unread"
        BookStatus.Finished -> "book-status-finished"
        BookStatus.DidNotFinish -> "book-status-did-not-finish"
    },
)
