package app.versoreader.shared.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.covers.BookCover
import app.versoreader.shared.design.VersoIcons as DesignIcons
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons
import coil3.ImageLoader

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    imageLoader: ImageLoader,
    onOpenBook: (BookItem) -> Unit,
    onShowDetails: (BookItem) -> Unit,
    onOpenStats: () -> Unit,
    onOpenDictionaries: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiscovery: () -> Unit = {},
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Verso") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(VersoIcons.Settings, contentDescription = tr("settings-title"))
                    }
                    HomeMenu(onOpenStats, onOpenDictionaries)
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val resume = state.continueReading
            if (resume == null) {
                Text(
                    text = tr("home-empty"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = tr("continue-reading"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                ContinueReadingCard(
                    entry = resume,
                    imageLoader = imageLoader,
                    onClick = { onOpenBook(resume.book) },
                    onShowDetails = { onShowDetails(resume.book) },
                )
            }
            state.discovery?.let { discovery ->
                val text = when {
                    discovery.running -> tr("discovery-finding", mapOf("count" to discovery.found.toString()))
                    discovery.skipped > 0 -> tr("home-discovery-skipped", discovery.skipped.toLong())
                    else -> tr("home-discovery-error")
                }
                Surface(
                    onClick = onOpenDiscovery,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(DesignIcons.Scan, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = text,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Icon(DesignIcons.Next, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

/** The overflow menu: Stats and Dictionaries. */
@Composable
private fun HomeMenu(onOpenStats: () -> Unit, onOpenDictionaries: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(VersoIcons.MoreVert, contentDescription = tr("home-menu"))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(tr("home-menu-stats")) },
            onClick = {
                open = false
                onOpenStats()
            },
        )
        DropdownMenuItem(
            text = { Text(tr("dictionaries-title")) },
            onClick = {
                open = false
                onOpenDictionaries()
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueReadingCard(
    entry: HomeBook,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onShowDetails: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onShowDetails,
                onLongClickLabel = tr("book-show-details"),
            ),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BookCover(
                coverKey = entry.book.coverKey,
                title = entry.book.title,
                imageLoader = imageLoader,
                modifier = Modifier.width(88.dp).aspectRatio(2f / 3f),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.book.authors.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = entry.book.authors,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                val fraction = (entry.progress / 10_000f).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                val percent = ((entry.progress + 50) / 100).coerceIn(0, 100)
                Text(
                    text = tr("reading-progress", mapOf("percent" to percent.toString())),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
