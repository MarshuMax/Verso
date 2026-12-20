package app.versoreader.shared.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibrarySort
import app.versoreader.shared.covers.BookCover
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr
import app.versoreader.shared.ui.VersoIcons
import coil3.ImageLoader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    imageLoader: ImageLoader,
    onToggleViewMode: () -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onBrowseChange: (LibraryBrowse) -> Unit,
    onOpenGroup: (LibraryGroup) -> Unit,
    onCloseGroup: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenBook: (BookItem) -> Unit,
    onShowDetails: (BookItem) -> Unit,
    onImport: () -> Unit,
    onDeleteFailureShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val failedTitle = state.deleteFailedTitle
    val failureMessage = if (failedTitle != null) {
        tr("library-delete-failed", mapOf("title" to isolateBidi(failedTitle)))
    } else {
        null
    }
    LaunchedEffect(failedTitle) {
        if (failureMessage != null) {
            snackbarHostState.showSnackbar(failureMessage, duration = SnackbarDuration.Short)
            onDeleteFailureShown()
        }
    }
    val showingBooks = state.searchActive || state.selectedGroup != null || state.browse == LibraryBrowse.AllBooks
    var sortMenuOpen by remember { mutableStateOf(false) }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (state.searchActive || state.selectedGroup != null) {
                        IconButton(
                            onClick = { if (state.searchActive) onCloseSearch() else onCloseGroup() },
                        ) {
                            Icon(VersoIcons.ArrowBack, contentDescription = tr("library-back"))
                        }
                    }
                },
                title = {
                    val title = when {
                        state.searchActive -> tr("library-search")
                        state.selectedGroup != null -> groupName(state.selectedGroup, state.browse)
                        else -> tr("library-title")
                    }
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                actions = {
                    if (!state.searchActive) {
                        IconButton(onClick = onImport) {
                            Icon(VersoIcons.Add, contentDescription = tr("import-books"))
                        }
                        IconButton(onClick = onOpenSearch) {
                            Icon(VersoIcons.Search, contentDescription = tr("library-search"))
                        }
                    }
                    if (showingBooks) {
                        Box {
                            IconButton(onClick = { sortMenuOpen = true }) {
                                Icon(VersoIcons.Sort, contentDescription = tr("library-sort"))
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                LibrarySort.entries.forEach { sort ->
                                    DropdownMenuItem(
                                        text = { Text(tr(sortLabelId(sort))) },
                                        onClick = {
                                            sortMenuOpen = false
                                            onSortChange(sort)
                                        },
                                        trailingIcon = {
                                            if (state.sort == sort) {
                                                Icon(VersoIcons.Check, contentDescription = null)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        val grid = state.viewMode == LibraryViewMode.Grid
                        IconButton(onClick = onToggleViewMode) {
                            Icon(
                                imageVector = if (grid) VersoIcons.List else VersoIcons.Grid,
                                contentDescription = tr(if (grid) "show-list" else "show-grid"),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.searchActive) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    singleLine = true,
                    placeholder = { Text(tr("library-search-placeholder")) },
                    leadingIcon = { Icon(VersoIcons.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(VersoIcons.Close, contentDescription = tr("library-search-clear"))
                            }
                        }
                    },
                )
            } else if (state.selectedGroup == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Browsing UI for the newer tabs arrives with Phase 18; keep the existing tabs for now.
                    listOf(LibraryBrowse.AllBooks, LibraryBrowse.Authors, LibraryBrowse.Series).forEach { browse ->
                        FilterChip(
                            selected = state.browse == browse,
                            onClick = { onBrowseChange(browse) },
                            label = { Text(tr(browseLabelId(browse))) },
                        )
                    }
                }
            }
            if (showingBooks) {
                BookList(
                    state = state,
                    imageLoader = imageLoader,
                    onOpenBook = onOpenBook,
                    onShowDetails = onShowDetails,
                    onImport = onImport,
                )
            } else {
                GroupList(
                    groups = state.groups,
                    browse = state.browse,
                    onOpenGroup = onOpenGroup,
                )
            }
        }
    }
}

@Composable
private fun BookList(
    state: LibraryUiState,
    imageLoader: ImageLoader,
    onOpenBook: (BookItem) -> Unit,
    onShowDetails: (BookItem) -> Unit,
    onImport: () -> Unit,
) {
    val books = state.books
    when {
        books == null -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        books.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val key = when {
                state.searchActive && state.query.isNotBlank() -> "library-no-results"
                state.selectedGroup != null -> "library-empty-group"
                else -> "library-empty"
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = tr(key),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!state.searchActive && state.selectedGroup == null) {
                    Button(onClick = onImport) {
                        Icon(VersoIcons.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("import-books"))
                    }
                }
            }
        }
        state.viewMode == LibraryViewMode.Grid -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            gridItems(books, key = { it.id }) { book ->
                BookGridItem(
                    book = book,
                    imageLoader = imageLoader,
                    onClick = { onOpenBook(book) },
                    onLongClick = { onShowDetails(book) },
                )
            }
        }
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            listItems(books, key = { it.id }) { book ->
                BookListItem(
                    book = book,
                    imageLoader = imageLoader,
                    onClick = { onOpenBook(book) },
                    onLongClick = { onShowDetails(book) },
                )
            }
        }
    }
}

@Composable
private fun GroupList(
    groups: List<LibraryGroup>,
    browse: LibraryBrowse,
    onOpenGroup: (LibraryGroup) -> Unit,
) {
    if (groups.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val key = when (browse) {
                LibraryBrowse.Authors -> "library-empty-authors"
                LibraryBrowse.Series -> "library-empty-series"
                else -> "library-empty-group"
            }
            Text(
                text = tr(key),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) {
        listItems(groups, key = { it.key }) { group ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenGroup(group) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = groupName(group, browse),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = tr("library-book-count", group.bookCount.toLong()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun groupName(group: LibraryGroup, browse: LibraryBrowse): String =
    if (group.name.isNotEmpty()) {
        group.name
    } else {
        when (browse) {
            LibraryBrowse.Authors -> tr("library-unknown-author")
            LibraryBrowse.Series -> tr("library-standalones")
            else -> group.key
        }
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookGridItem(
    book: BookItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            onLongClickLabel = tr("book-show-details"),
        ),
    ) {
        BookCover(
            coverKey = book.coverKey,
            title = book.title,
            imageLoader = imageLoader,
            // Full covers: a grid tile is wider than a small cover's 144 px.
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f),
        )
        Text(
            text = book.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (book.authors.isNotBlank()) {
            Text(
                text = book.authors,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookListItem(
    book: BookItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = tr("book-show-details"),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            coverKey = book.coverKey,
            title = book.title,
            imageLoader = imageLoader,
            modifier = Modifier.width(52.dp).aspectRatio(2f / 3f),
            small = true,
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.authors.isNotBlank()) {
                Text(
                    text = book.authors,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun sortLabelId(sort: LibrarySort): String = when (sort) {
    LibrarySort.Title -> "sort-title"
    LibrarySort.Author -> "sort-author"
    LibrarySort.Series -> "sort-series"
    LibrarySort.RecentlyRead -> "sort-recently-read"
    LibrarySort.RecentlyAdded -> "sort-recently-added"
}

private fun browseLabelId(browse: LibraryBrowse): String = when (browse) {
    LibraryBrowse.AllBooks -> "browse-all-books"
    LibraryBrowse.Folders -> "browse-folders"
    LibraryBrowse.Authors -> "browse-authors"
    LibraryBrowse.Series -> "browse-series"
    LibraryBrowse.Genres -> "browse-genres"
    LibraryBrowse.Status -> "browse-status"
    LibraryBrowse.Collections -> "browse-collections"
}
