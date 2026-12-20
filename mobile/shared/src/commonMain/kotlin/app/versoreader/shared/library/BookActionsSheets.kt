package app.versoreader.shared.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.versoreader.shared.core.BookAction
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.covers.BookCover
import app.versoreader.shared.design.VersoButton
import app.versoreader.shared.design.VersoConfirmation
import app.versoreader.shared.design.VersoIcons as DesignIcons
import app.versoreader.shared.design.VersoRow
import app.versoreader.shared.design.VersoSheet
import app.versoreader.shared.i18n.isolateBidi
import app.versoreader.shared.i18n.tr
import coil3.ImageLoader

/** Renders the active shared book/group/collection sheet or confirmation dialog. */
@Composable
fun BookActionsSheets(
    state: BookActionsUiState,
    imageLoader: ImageLoader,
    onDismiss: () -> Unit,
    onOpenBook: (BookItem) -> Unit,
    onOpenDetails: (BookItem, fromHome: Boolean) -> Unit,
    onOpenGroup: (LibraryGroup) -> Unit,
    onSearchInGroup: (LibraryGroup, isCurrentOpen: Boolean) -> Unit,
    onApplyBookAction: (BookAction, List<String>) -> Unit,
    onOpenAddToCollection: (List<String>) -> Unit,
    onOpenCreateCollection: (List<String>) -> Unit,
    onOpenRenameCollection: (String, String) -> Unit,
    onOpenDeleteCollection: (String, String) -> Unit,
    onOpenDeleteBooks: (SelectionTitle, List<String>, String?, Map<String, String>) -> Unit,
    onConfirmDeleteBooks: (List<String>, Map<String, String>) -> Unit,
    onToggleCollectionMembership: (String) -> Unit,
    onRemoveFromCollection: (String, List<String>) -> Unit,
    onUpdateCollectionName: (String) -> Unit,
    onSubmitCreateCollection: () -> Unit,
    onSubmitRenameCollection: () -> Unit,
    onConfirmDeleteCollection: () -> Unit,
) {
    when (val sheet = state.sheet) {
        null -> Unit
        is ActionsSheet.BookMenu -> {
            val book = sheet.book
            val homeOptions = homeMenuOptions(book, state.home)
            val statusOptions = statusMenuOptions(listOf(book))
            val percent = ((book.progress + 50) / 100).coerceIn(0, 100)
            val readLabel = if (book.progress > 0) {
                tr("book-details-resume", mapOf("percent" to percent.toString()))
            } else {
                tr("home-start-reading")
            }
            VersoSheet(
                title = tr("book-actions-title"),
                closeLabel = tr("common-close"),
                onDismiss = onDismiss,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BookCover(
                        coverKey = book.coverKey,
                        title = book.title,
                        imageLoader = imageLoader,
                        modifier = Modifier.width(52.dp).aspectRatio(2f / 3f),
                        small = true,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = book.authors.ifBlank { tr("book-author-unknown") },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                VersoButton(
                    label = readLabel,
                    onClick = {
                        onDismiss()
                        onOpenBook(book)
                    },
                )
                if (!sheet.fromDetails) {
                    VersoRow(
                        title = tr("book-action-details"),
                        icon = DesignIcons.Info,
                        showArrow = false,
                        onClick = {
                            onDismiss()
                            onOpenDetails(book, sheet.fromHome)
                        },
                    )
                }
                if (homeOptions.showPin) {
                    VersoRow(
                        title = tr(if (homeOptions.pinned) "book-action-unpin" else "book-action-pin"),
                        icon = if (homeOptions.pinned) DesignIcons.PinOff else DesignIcons.Pin,
                        showArrow = false,
                        onClick = {
                            onApplyBookAction(
                                if (homeOptions.pinned) BookAction.Unpin else BookAction.Pin,
                                listOf(book.id),
                            )
                        },
                    )
                }
                if (homeOptions.showHide) {
                    VersoRow(
                        title = tr(if (homeOptions.hidden) "book-action-show" else "book-action-hide"),
                        icon = if (homeOptions.hidden) DesignIcons.Eye else DesignIcons.EyeOff,
                        showArrow = false,
                        onClick = {
                            onApplyBookAction(
                                if (homeOptions.hidden) BookAction.ShowOnHome else BookAction.HideFromHome,
                                listOf(book.id),
                            )
                        },
                    )
                }
                BookManagementRows(
                    bookIds = listOf(book.id),
                    statusOptions = statusOptions,
                    collectionId = sheet.collectionId,
                    onAddToCollection = { onOpenAddToCollection(listOf(book.id)) },
                    onRemoveFromCollection = { id -> onRemoveFromCollection(id, listOf(book.id)) },
                    onApplyBookAction = onApplyBookAction,
                    onDelete = if (canDeleteBooks(listOf(book))) {
                        {
                            onOpenDeleteBooks(
                                SelectionTitle.Single(book.title),
                                listOf(book.id),
                                book.title,
                                mapOf(book.id to book.title),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
        is ActionsSheet.GroupMenu -> {
            val group = sheet.group
            val displayName = displayGroupLabel(group, sheet.browse)
            val books = sheet.books.orEmpty()
            val bookIds = books.map { it.id }
            val count = sheet.books?.size ?: group.bookCount
            val statusOptions = statusMenuOptions(books)
            val searchLabel = when (sheet.browse) {
                LibraryBrowse.Folders -> tr("group-actions-search-folder")
                LibraryBrowse.Collections -> tr("group-actions-search-collection")
                else -> tr("group-actions-search-group")
            }
            VersoSheet(
                title = displayName,
                closeLabel = tr("common-close"),
                onDismiss = onDismiss,
            ) {
                if (!sheet.loading || count > 0) {
                    Text(
                        text = if (count <= 0) tr("library-group-empty") else tr("library-book-count", count.toLong()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!sheet.isCurrentOpen) {
                    VersoRow(
                        title = tr("group-actions-open"),
                        icon = if (sheet.browse == LibraryBrowse.Folders) DesignIcons.Folder else DesignIcons.Library,
                        showArrow = false,
                        onClick = {
                            onDismiss()
                            onOpenGroup(group)
                        },
                    )
                }
                if (count > 0) {
                    VersoRow(
                        title = searchLabel,
                        icon = DesignIcons.Search,
                        showArrow = false,
                        onClick = {
                            onDismiss()
                            onSearchInGroup(group, sheet.isCurrentOpen)
                        },
                    )
                }
                if (sheet.loading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (bookIds.isNotEmpty()) {
                    VersoRow(
                        title = tr("group-actions-add-collection"),
                        icon = DesignIcons.Heart,
                        showArrow = false,
                        onClick = { onOpenAddToCollection(bookIds) },
                    )
                    VersoRow(
                        title = tr(
                            if (statusOptions.allFinished) {
                                "group-actions-mark-unfinished"
                            } else {
                                "group-actions-mark-finished"
                            },
                        ),
                        icon = DesignIcons.CheckAll,
                        showArrow = false,
                        onClick = {
                            onApplyBookAction(
                                if (statusOptions.allFinished) BookAction.MarkUnfinished else BookAction.MarkFinished,
                                bookIds,
                            )
                        },
                    )
                }
                if (sheet.browse == LibraryBrowse.Collections) {
                    VersoRow(
                        title = tr("group-actions-rename-collection"),
                        icon = DesignIcons.Pencil,
                        showArrow = false,
                        onClick = { onOpenRenameCollection(group.key, group.name) },
                    )
                    VersoRow(
                        title = tr("group-actions-delete-collection"),
                        icon = DesignIcons.Trash,
                        showArrow = false,
                        onClick = { onOpenDeleteCollection(group.key, group.name) },
                    )
                }
            }
        }
        is ActionsSheet.BatchMenu -> {
            val title = formatSelectionTitle(sheet.title)
            val bookIds = sheet.books.map { it.id }
            val statusOptions = statusMenuOptions(sheet.books)
            VersoSheet(
                title = title,
                closeLabel = tr("common-close"),
                onDismiss = onDismiss,
            ) {
                when {
                    sheet.loading -> Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    bookIds.isEmpty() -> {
                        Text(
                            text = tr("library-empty-group"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        sheet.deleteCollection?.let { collection ->
                            VersoRow(
                                title = tr("group-actions-delete-collection"),
                                icon = DesignIcons.Trash,
                                showArrow = false,
                                onClick = { onOpenDeleteCollection(collection.key, collection.name) },
                            )
                        }
                    }
                    else -> {
                        BookManagementRows(
                            bookIds = bookIds,
                            statusOptions = statusOptions,
                            collectionId = sheet.collectionId,
                            onAddToCollection = { onOpenAddToCollection(bookIds) },
                            onRemoveFromCollection = { id -> onRemoveFromCollection(id, bookIds) },
                            onApplyBookAction = onApplyBookAction,
                            onDelete = if (sheet.allowFileDelete) {
                                {
                                    onOpenDeleteBooks(
                                        sheet.title,
                                        bookIds,
                                        sheet.books.singleOrNull()?.title,
                                        sheet.books.associate { it.id to it.title },
                                    )
                                }
                            } else {
                                null
                            },
                        )
                        sheet.deleteCollection?.let { collection ->
                            VersoRow(
                                title = tr("group-actions-delete-collection"),
                                icon = DesignIcons.Trash,
                                showArrow = false,
                                onClick = { onOpenDeleteCollection(collection.key, collection.name) },
                            )
                        }
                    }
                }
            }
        }
        is ActionsSheet.AddToCollection -> {
            VersoSheet(
                title = tr("collection-add-title"),
                closeLabel = tr("common-close"),
                onDismiss = onDismiss,
            ) {
                VersoRow(
                    title = tr("library-new-collection"),
                    icon = DesignIcons.Plus,
                    showArrow = false,
                    onClick = { onOpenCreateCollection(sheet.bookIds) },
                )
                when {
                    sheet.loading -> Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                    sheet.error != null -> Text(
                        text = tr(collectionErrorMessageId(sheet.error)),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> sheet.collections.forEach { collection ->
                        val held = collection.id in sheet.holdingIds
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .semantics { selected = held }
                                .clickable(role = Role.Button) {
                                    onToggleCollectionMembership(collection.id)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = collection.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (collection.availableCount <= 0) {
                                        tr("library-group-empty")
                                    } else {
                                        tr("library-book-count", collection.availableCount.toLong())
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (held) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    imageVector = DesignIcons.Check,
                                    contentDescription = tr("collection-in-collection"),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
        is ActionsSheet.CreateCollection -> {
            VersoSheet(
                title = tr("collection-new-title"),
                closeLabel = tr("common-close"),
                onDismiss = onDismiss,
            ) {
                OutlinedTextField(
                    value = sheet.name,
                    onValueChange = onUpdateCollectionName,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(tr("collection-name-placeholder")) },
                    isError = sheet.error != null,
                    supportingText = sheet.error?.let { err -> { Text(tr(collectionErrorMessageId(err))) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmitCreateCollection() }),
                )
                VersoButton(
                    label = tr("collection-create"),
                    onClick = onSubmitCreateCollection,
                )
            }
        }
        is ActionsSheet.RenameCollection -> {
            VersoSheet(
                title = tr("collection-rename-title"),
                closeLabel = tr("common-close"),
                onDismiss = onDismiss,
            ) {
                OutlinedTextField(
                    value = sheet.name,
                    onValueChange = onUpdateCollectionName,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(tr("collection-name-placeholder")) },
                    isError = sheet.error != null,
                    supportingText = sheet.error?.let { err -> { Text(tr(collectionErrorMessageId(err))) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmitRenameCollection() }),
                )
                VersoButton(
                    label = tr("collection-rename"),
                    onClick = onSubmitRenameCollection,
                )
            }
        }
        is ActionsSheet.ConfirmDeleteCollection -> {
            VersoConfirmation(
                title = tr("collection-delete-title", mapOf("name" to isolateBidi(sheet.name))),
                message = tr("collection-delete-body"),
                confirmLabel = tr("library-action-delete"),
                cancelLabel = tr("common-cancel"),
                onDismiss = onDismiss,
                onConfirm = onConfirmDeleteCollection,
            )
        }
        is ActionsSheet.ConfirmDeleteBooks -> {
            val single = sheet.singleBookTitle
            val title = if (single != null && sheet.bookIds.size == 1) {
                tr("library-delete-book-title")
            } else {
                tr("library-delete-books-title", mapOf("target" to isolateBidi(formatSelectionTitle(sheet.title))))
            }
            val body = if (single != null && sheet.bookIds.size == 1) {
                tr("library-delete-book-body", mapOf("title" to isolateBidi(single)))
            } else {
                tr("library-delete-books-body", sheet.bookIds.size.toLong())
            }
            VersoConfirmation(
                title = title,
                message = body,
                confirmLabel = tr("library-action-delete"),
                cancelLabel = tr("common-cancel"),
                onDismiss = onDismiss,
                onConfirm = {
                    onDismiss()
                    val titles = sheet.titlesById.ifEmpty {
                        if (single != null && sheet.bookIds.size == 1) {
                            mapOf(sheet.bookIds.first() to single)
                        } else {
                            emptyMap()
                        }
                    }
                    onConfirmDeleteBooks(sheet.bookIds, titles)
                },
            )
        }
    }
}

@Composable
private fun BookManagementRows(
    bookIds: List<String>,
    statusOptions: StatusMenuOptions,
    collectionId: String?,
    onAddToCollection: () -> Unit,
    onRemoveFromCollection: (String) -> Unit,
    onApplyBookAction: (BookAction, List<String>) -> Unit,
    onDelete: (() -> Unit)?,
) {
    VersoRow(
        title = tr("book-action-add-collection"),
        icon = DesignIcons.Heart,
        showArrow = false,
        onClick = onAddToCollection,
    )
    if (collectionId != null) {
        VersoRow(
            title = tr("book-action-remove-collection"),
            icon = DesignIcons.Minus,
            showArrow = false,
            onClick = { onRemoveFromCollection(collectionId) },
        )
    }
    VersoRow(
        title = tr(
            if (statusOptions.allFinished) "library-action-mark-unfinished" else "library-action-mark-finished",
        ),
        icon = DesignIcons.Check,
        showArrow = false,
        onClick = {
            onApplyBookAction(
                if (statusOptions.allFinished) BookAction.MarkUnfinished else BookAction.MarkFinished,
                bookIds,
            )
        },
    )
    if (statusOptions.showDnf) {
        VersoRow(
            title = tr(
                if (statusOptions.allDnf) "library-action-mark-unfinished" else "library-action-mark-dnf",
            ),
            icon = if (statusOptions.allDnf) DesignIcons.Undo else DesignIcons.BookX,
            showArrow = false,
            onClick = {
                onApplyBookAction(
                    if (statusOptions.allDnf) BookAction.MarkUnfinished else BookAction.MarkDidNotFinish,
                    bookIds,
                )
            },
        )
    }
    if (onDelete != null) {
        VersoRow(
            title = tr("book-action-delete-ellipsis"),
            icon = DesignIcons.Trash,
            showArrow = false,
            onClick = onDelete,
        )
    }
}

@Composable
private fun formatSelectionTitle(title: SelectionTitle): String = when (title) {
    is SelectionTitle.Single -> title.name
    is SelectionTitle.Books -> tr("library-book-count", title.count.toLong())
    is SelectionTitle.Groups -> tr(
        if (title.isFolders) "library-selection-folder-count" else "library-selection-group-count",
        title.count.toLong(),
    )
    is SelectionTitle.Mixed -> if (title.isFolders) {
        tr(
            "library-selection-folders-and-books",
            mapOf(
                "folders" to tr("library-selection-folder-count", title.groupCount.toLong()),
                "books" to tr("library-book-count", title.bookCount.toLong()),
            ),
        )
    } else {
        tr(
            "library-selection-groups-and-books",
            mapOf(
                "groups" to tr("library-selection-group-count", title.groupCount.toLong()),
                "books" to tr("library-book-count", title.bookCount.toLong()),
            ),
        )
    }
}

@Composable
private fun displayGroupLabel(group: LibraryGroup, browse: LibraryBrowse): String {
    if (group.name.isNotEmpty()) return group.name
    return when (browse) {
        LibraryBrowse.Authors -> tr("library-unknown-author")
        LibraryBrowse.Series -> tr("library-standalones")
        LibraryBrowse.Status -> when (group.key) {
            "reading" -> tr("book-status-reading")
            "unread" -> tr("book-status-unread")
            "finished" -> tr("book-status-finished")
            "did-not-finish" -> tr("book-status-did-not-finish")
            else -> group.key
        }
        else -> group.key
    }
}
