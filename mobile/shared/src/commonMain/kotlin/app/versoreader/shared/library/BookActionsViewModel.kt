package app.versoreader.shared.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookAction
import app.versoreader.shared.core.BookActionError
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.BookStatus
import app.versoreader.shared.core.CollectionAction
import app.versoreader.shared.core.CollectionError
import app.versoreader.shared.core.CollectionResult
import app.versoreader.shared.core.CollectionSummary
import app.versoreader.shared.core.HomeSnapshot
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibraryQuery
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Which Home-specific menu actions apply to a book right now. */
internal data class HomeMenuOptions(
    val showPin: Boolean,
    val pinned: Boolean,
    val showHide: Boolean,
    val hidden: Boolean,
)

/** Which status menu actions apply to one or more books right now. */
internal data class StatusMenuOptions(
    val allFinished: Boolean,
    val showDnf: Boolean,
    val allDnf: Boolean,
)

internal fun homeMenuOptions(book: BookItem, home: HomeSnapshot?): HomeMenuOptions {
    if (book.status == BookStatus.DidNotFinish) {
        return HomeMenuOptions(showPin = false, pinned = false, showHide = false, hidden = false)
    }
    val pinned = book.pinned ||
        home?.current?.takeIf { it.book.id == book.id }?.pinned == true ||
        home?.others?.any { it.book.id == book.id && it.pinned } == true
    val onHome = home?.current?.book?.id == book.id ||
        home?.others?.any { it.book.id == book.id } == true
    val shown = onHome || (!book.hidden && book.status == BookStatus.Reading)
    return HomeMenuOptions(
        showPin = true,
        pinned = pinned,
        showHide = book.hidden || shown,
        hidden = book.hidden,
    )
}

internal fun statusMenuOptions(books: List<BookItem>): StatusMenuOptions {
    val allFinished = books.isNotEmpty() && books.all { it.status == BookStatus.Finished }
    val allDnf = books.isNotEmpty() && books.all { it.status == BookStatus.DidNotFinish }
    return StatusMenuOptions(
        allFinished = allFinished,
        showDnf = !allFinished,
        allDnf = allDnf,
    )
}

/** Whether file deletion is offered for a single book or batch selection. */
internal fun canDeleteBooks(
    books: List<BookItem>,
    selectedGroupsCount: Int = 0,
    browse: LibraryBrowse = LibraryBrowse.AllBooks,
): Boolean {
    if (books.isEmpty()) return false
    if (selectedGroupsCount > 0 && browse != LibraryBrowse.Folders) return false
    return books.none { it.linked }
}

/** How the title of a batch actions sheet is formed. */
sealed interface SelectionTitle {
    data class Single(val name: String) : SelectionTitle
    data class Books(val count: Int) : SelectionTitle
    data class Groups(val count: Int, val isFolders: Boolean) : SelectionTitle
    data class Mixed(val groupCount: Int, val bookCount: Int, val isFolders: Boolean) : SelectionTitle
}

sealed interface UndoKind {
    data class Book(val requestId: Long) : UndoKind
    data class Collection(val requestId: Long) : UndoKind
}

data class ActionNotice(
    val id: Long,
    val messageId: String,
    val args: Map<String, String> = emptyMap(),
    val undo: UndoKind? = null,
)

sealed interface ActionsSheet {
    data class BookMenu(
        val book: BookItem,
        val fromDetails: Boolean = false,
        val fromHome: Boolean = false,
        val collectionId: String? = null,
    ) : ActionsSheet

    data class GroupMenu(
        val group: LibraryGroup,
        val browse: LibraryBrowse,
        val path: List<LibrarySegment>,
        val books: List<BookItem>? = null,
        val loading: Boolean = true,
        val isCurrentOpen: Boolean = false,
    ) : ActionsSheet

    data class BatchMenu(
        val title: SelectionTitle,
        val books: List<BookItem> = emptyList(),
        val loading: Boolean = true,
        val collectionId: String? = null,
        val allowFileDelete: Boolean = false,
        val deleteCollection: LibraryGroup? = null,
    ) : ActionsSheet

    data class AddToCollection(
        val bookIds: List<String>,
        val collections: List<CollectionSummary> = emptyList(),
        val holdingIds: Set<String> = emptySet(),
        val loading: Boolean = true,
        val error: CollectionError? = null,
    ) : ActionsSheet

    data class CreateCollection(
        val bookIds: List<String> = emptyList(),
        val name: String = "",
        val error: CollectionError? = null,
    ) : ActionsSheet

    data class RenameCollection(
        val collectionId: String,
        val originalName: String,
        val name: String,
        val error: CollectionError? = null,
    ) : ActionsSheet

    data class ConfirmDeleteCollection(
        val collectionId: String,
        val name: String,
    ) : ActionsSheet

    data class ConfirmDeleteBooks(
        val title: SelectionTitle,
        val bookIds: List<String>,
        val singleBookTitle: String? = null,
        val titlesById: Map<String, String> = emptyMap(),
    ) : ActionsSheet
}

data class BookActionsUiState(
    val sheet: ActionsSheet? = null,
    val home: HomeSnapshot? = null,
    val notice: ActionNotice? = null,
)

/** Builds the scope query for resolving all books inside a Library group. */
internal fun groupScopeQuery(
    browse: LibraryBrowse,
    path: List<LibrarySegment>,
    group: LibraryGroup,
): LibraryQuery = when (browse) {
    LibraryBrowse.Folders -> LibraryQuery(browse = LibraryBrowse.Folders, folder = group.key)
    LibraryBrowse.Authors, LibraryBrowse.Genres -> if (path.isEmpty()) {
        LibraryQuery(browse = browse, group = group.key)
    } else {
        LibraryQuery(browse = browse, group = path[0].key, series = group.key)
    }
    LibraryBrowse.Series, LibraryBrowse.Status, LibraryBrowse.Collections ->
        LibraryQuery(browse = browse, group = group.key)
    LibraryBrowse.AllBooks -> LibraryQuery(browse = LibraryBrowse.AllBooks)
}

/** Shared menus, collection management, batch actions and Undo across Home, Library and search. */
class BookActionsViewModel(
    private val core: VersoCore,
    private val onAfterMutation: (deletedCollectionId: String?) -> Unit = {},
) : ViewModel() {
    private val _state = MutableStateFlow(BookActionsUiState(home = core.homeSnapshot.value))
    val state: StateFlow<BookActionsUiState> = _state.asStateFlow()

    private var scopeJob: Job? = null
    private var collectionsJob: Job? = null
    private var noticeSeq = 0L
    private val pendingBookActions = mutableMapOf<Long, BookAction>()
    private val pendingCollectionEdits = mutableMapOf<Long, CollectionAction>()

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.homeSnapshot.collect { home ->
                _state.update { it.copy(home = home) }
            }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.libraryEvents.collect(::onLibraryEvent)
        }
    }

    fun openBookMenu(
        book: BookItem,
        fromDetails: Boolean = false,
        fromHome: Boolean = false,
        collectionId: String? = null,
    ) {
        scopeJob?.cancel()
        _state.update {
            it.copy(
                sheet = ActionsSheet.BookMenu(
                    book = book,
                    fromDetails = fromDetails,
                    fromHome = fromHome,
                    collectionId = collectionId,
                ),
            )
        }
    }

    fun openGroupMenu(
        group: LibraryGroup,
        browse: LibraryBrowse,
        path: List<LibrarySegment>,
        isCurrentOpen: Boolean = false,
    ) {
        scopeJob?.cancel()
        val query = if (isCurrentOpen) {
            when (browse) {
                LibraryBrowse.Folders -> LibraryQuery(browse = browse, folder = path.lastOrNull()?.key)
                LibraryBrowse.Authors, LibraryBrowse.Genres -> LibraryQuery(
                    browse = browse,
                    group = path.getOrNull(0)?.key,
                    series = path.getOrNull(1)?.key,
                )
                else -> LibraryQuery(browse = browse, group = path.getOrNull(0)?.key)
            }
        } else {
            groupScopeQuery(browse, path, group)
        }
        _state.update {
            it.copy(
                sheet = ActionsSheet.GroupMenu(
                    group = group,
                    browse = browse,
                    path = path,
                    books = null,
                    loading = true,
                    isCurrentOpen = isCurrentOpen,
                ),
            )
        }
        scopeJob = viewModelScope.launch {
            val books = core.scopeBooks(query).orEmpty()
            _state.update { current ->
                val sheet = current.sheet as? ActionsSheet.GroupMenu ?: return@update current
                if (sheet.group.key != group.key || sheet.browse != browse) return@update current
                current.copy(sheet = sheet.copy(books = books, loading = false))
            }
        }
    }

    fun openSelectionActions(
        browse: LibraryBrowse,
        path: List<LibrarySegment>,
        selectedBooks: List<BookItem>,
        selectedGroups: List<LibraryGroup>,
        collectionId: String? = null,
    ) {
        if (selectedBooks.isEmpty() && selectedGroups.isEmpty()) return
        scopeJob?.cancel()
        val isFolders = browse == LibraryBrowse.Folders
        val initialTitle = selectionTitle(
            selectedGroups = selectedGroups,
            looseBookCount = selectedBooks.size,
            singleBookTitle = selectedBooks.singleOrNull()?.title,
            isFolders = isFolders,
        )
        if (selectedGroups.isEmpty()) {
            val uniqueBooks = selectedBooks.distinctBy { it.id }
            _state.update {
                it.copy(
                    sheet = ActionsSheet.BatchMenu(
                        title = initialTitle,
                        books = uniqueBooks,
                        loading = false,
                        collectionId = collectionId,
                        allowFileDelete = canDeleteBooks(uniqueBooks, selectedGroupsCount = 0, browse = browse),
                    ),
                )
            }
            return
        }
        val singleCollection = if (
            browse == LibraryBrowse.Collections &&
            selectedBooks.isEmpty() &&
            selectedGroups.size == 1
        ) {
            selectedGroups.single()
        } else {
            null
        }
        _state.update {
            it.copy(
                sheet = ActionsSheet.BatchMenu(
                    title = initialTitle,
                    books = emptyList(),
                    loading = true,
                    collectionId = collectionId,
                    allowFileDelete = false,
                    deleteCollection = singleCollection,
                ),
            )
        }
        scopeJob = viewModelScope.launch {
            val groupBookIds = linkedSetOf<String>()
            val resolved = linkedMapOf<String, BookItem>()
            for (group in selectedGroups) {
                val books = core.scopeBooks(groupScopeQuery(browse, path, group)).orEmpty()
                for (book in books) {
                    groupBookIds += book.id
                    resolved.putIfAbsent(book.id, book)
                }
            }
            val looseBooks = selectedBooks.filter { it.id !in groupBookIds }
            for (book in looseBooks) {
                resolved.putIfAbsent(book.id, book)
            }
            val finalTitle = selectionTitle(
                selectedGroups = selectedGroups,
                looseBookCount = looseBooks.size,
                singleBookTitle = looseBooks.singleOrNull()?.title,
                isFolders = isFolders,
            )
            val resolvedBooks = resolved.values.toList()
            _state.update { current ->
                val sheet = current.sheet as? ActionsSheet.BatchMenu ?: return@update current
                current.copy(
                    sheet = sheet.copy(
                        title = finalTitle,
                        books = resolvedBooks,
                        loading = false,
                        allowFileDelete = canDeleteBooks(
                            books = resolvedBooks,
                            selectedGroupsCount = selectedGroups.size,
                            browse = browse,
                        ),
                    ),
                )
            }
        }
    }

    fun openAddToCollection(bookIds: List<String>) {
        if (bookIds.isEmpty()) return
        collectionsJob?.cancel()
        val ids = bookIds.distinct()
        _state.update {
            it.copy(
                sheet = ActionsSheet.AddToCollection(
                    bookIds = ids,
                    loading = true,
                ),
            )
        }
        collectionsJob = viewModelScope.launch {
            val listResult = core.collections()
            val holdingResult = core.collectionsHolding(ids)
            _state.update { current ->
                val sheet = current.sheet as? ActionsSheet.AddToCollection ?: return@update current
                if (sheet.bookIds != ids) return@update current
                when {
                    listResult is CollectionResult.Failed -> current.copy(
                        sheet = sheet.copy(loading = false, error = listResult.error),
                    )
                    holdingResult is CollectionResult.Failed -> current.copy(
                        sheet = sheet.copy(loading = false, error = holdingResult.error),
                    )
                    listResult is CollectionResult.Loaded && holdingResult is CollectionResult.Loaded -> current.copy(
                        sheet = sheet.copy(
                            collections = listResult.value,
                            holdingIds = holdingResult.value.toSet(),
                            loading = false,
                            error = null,
                        ),
                    )
                    else -> current
                }
            }
        }
    }

    fun openCreateCollection(bookIds: List<String> = emptyList()) {
        _state.update {
            it.copy(sheet = ActionsSheet.CreateCollection(bookIds = bookIds.distinct()))
        }
    }

    fun openRenameCollection(collectionId: String, currentName: String) {
        _state.update {
            it.copy(
                sheet = ActionsSheet.RenameCollection(
                    collectionId = collectionId,
                    originalName = currentName,
                    name = currentName,
                ),
            )
        }
    }

    fun openDeleteCollection(collectionId: String, name: String) {
        _state.update {
            it.copy(sheet = ActionsSheet.ConfirmDeleteCollection(collectionId = collectionId, name = name))
        }
    }

    fun openDeleteBooks(
        title: SelectionTitle,
        bookIds: List<String>,
        singleBookTitle: String? = null,
        titlesById: Map<String, String> = emptyMap(),
    ) {
        if (bookIds.isEmpty()) return
        _state.update {
            it.copy(
                sheet = ActionsSheet.ConfirmDeleteBooks(
                    title = title,
                    bookIds = bookIds.distinct(),
                    singleBookTitle = singleBookTitle,
                    titlesById = titlesById,
                ),
            )
        }
    }

    fun updateCollectionName(name: String) {
        val trimmed = name.take(COLLECTION_NAME_MAX_CHARS)
        _state.update { current ->
            when (val sheet = current.sheet) {
                is ActionsSheet.CreateCollection ->
                    current.copy(sheet = sheet.copy(name = trimmed, error = null))
                is ActionsSheet.RenameCollection ->
                    current.copy(sheet = sheet.copy(name = trimmed, error = null))
                else -> current
            }
        }
    }

    fun submitCreateCollection() {
        val sheet = _state.value.sheet as? ActionsSheet.CreateCollection ?: return
        val name = sheet.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(sheet = sheet.copy(error = CollectionError.InvalidName)) }
            return
        }
        viewModelScope.launch {
            val requestId = core.createCollection(name, sheet.bookIds)
            if (requestId == null) {
                _state.update { it.copy(sheet = sheet.copy(error = CollectionError.Failed("unavailable"))) }
            } else {
                pendingCollectionEdits[requestId] = CollectionAction.Create
            }
        }
    }

    fun submitRenameCollection() {
        val sheet = _state.value.sheet as? ActionsSheet.RenameCollection ?: return
        val name = sheet.name.trim()
        if (name.isEmpty()) {
            _state.update { it.copy(sheet = sheet.copy(error = CollectionError.InvalidName)) }
            return
        }
        if (name == sheet.originalName) {
            dismissSheet()
            return
        }
        viewModelScope.launch {
            val requestId = core.renameCollection(sheet.collectionId, name)
            if (requestId == null) {
                _state.update { it.copy(sheet = sheet.copy(error = CollectionError.Failed("unavailable"))) }
            } else {
                pendingCollectionEdits[requestId] = CollectionAction.Rename
            }
        }
    }

    fun confirmDeleteCollection() {
        val sheet = _state.value.sheet as? ActionsSheet.ConfirmDeleteCollection ?: return
        dismissSheet()
        viewModelScope.launch {
            val requestId = core.deleteCollection(sheet.collectionId)
            if (requestId == null) {
                postNotice("collection-error-failed")
            } else {
                pendingCollectionEdits[requestId] = CollectionAction.Delete
            }
        }
    }

    fun toggleCollectionMembership(collectionId: String) {
        val sheet = _state.value.sheet as? ActionsSheet.AddToCollection ?: return
        val removing = collectionId in sheet.holdingIds
        dismissSheet()
        viewModelScope.launch {
            val requestId = if (removing) {
                core.removeFromCollection(collectionId, sheet.bookIds)
            } else {
                core.addToCollection(collectionId, sheet.bookIds)
            }
            if (requestId == null) {
                postNotice("collection-error-failed")
            } else {
                pendingCollectionEdits[requestId] =
                    if (removing) CollectionAction.RemoveBooks else CollectionAction.AddBooks
            }
        }
    }

    fun removeFromCollection(collectionId: String, bookIds: List<String>) {
        if (bookIds.isEmpty()) return
        dismissSheet()
        viewModelScope.launch {
            val requestId = core.removeFromCollection(collectionId, bookIds.distinct())
            if (requestId == null) {
                postNotice("collection-error-failed")
            } else {
                pendingCollectionEdits[requestId] = CollectionAction.RemoveBooks
            }
        }
    }

    fun applyBookAction(action: BookAction, bookIds: List<String>) {
        if (bookIds.isEmpty()) return
        dismissSheet()
        viewModelScope.launch {
            val requestId = core.applyBookAction(action, bookIds.distinct())
            if (requestId == null) {
                postNotice("action-failed")
            } else {
                pendingBookActions[requestId] = action
            }
        }
    }

    fun undo(kind: UndoKind) {
        viewModelScope.launch {
            val requestId = when (kind) {
                is UndoKind.Book -> core.undoBookAction(kind.requestId)
                is UndoKind.Collection -> core.undoCollectionAction(kind.requestId)
            }
            if (requestId == null) {
                postNotice("action-failed")
            }
        }
    }

    fun dismissSheet() {
        scopeJob?.cancel()
        collectionsJob?.cancel()
        _state.update { it.copy(sheet = null) }
    }

    fun noticeShown(id: Long) {
        _state.update { if (it.notice?.id == id) it.copy(notice = null) else it }
    }

    private fun onLibraryEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.Action -> {
                val action = pendingBookActions.remove(event.requestId) ?: return
                when (event.error) {
                    BookActionError.PinLimit -> postNotice("action-pin-limit")
                    is BookActionError.Failed -> postNotice("action-failed")
                    null -> {
                        onAfterMutation(null)
                        if (event.changed.isNotEmpty()) {
                            postNotice(
                                messageId = bookActionMessageId(action),
                                undo = UndoKind.Book(event.requestId),
                            )
                        }
                    }
                }
            }
            is LibraryEvent.Undo -> {
                if (event.error != null) {
                    postNotice("action-failed")
                } else {
                    onAfterMutation(null)
                }
            }
            is LibraryEvent.CollectionEdited -> {
                val action = pendingCollectionEdits.remove(event.requestId) ?: return
                if (event.error != null) {
                    val currentSheet = _state.value.sheet
                    when (currentSheet) {
                        is ActionsSheet.CreateCollection ->
                            _state.update { it.copy(sheet = currentSheet.copy(error = event.error)) }
                        is ActionsSheet.RenameCollection ->
                            _state.update { it.copy(sheet = currentSheet.copy(error = event.error)) }
                        else -> postNotice(collectionErrorMessageId(event.error))
                    }
                    return
                }
                val change = event.change ?: return
                if (action == CollectionAction.Create || action == CollectionAction.Rename) {
                    dismissSheet()
                }
                val deletedId = if (action == CollectionAction.Delete) change.id else null
                onAfterMutation(deletedId)
                postNotice(
                    messageId = collectionActionMessageId(action),
                    undo = UndoKind.Collection(event.requestId),
                )
            }
            is LibraryEvent.CollectionUndo -> {
                if (event.error != null) {
                    postNotice(collectionErrorMessageId(event.error))
                } else {
                    onAfterMutation(null)
                }
            }
            else -> {}
        }
    }

    private fun postNotice(
        messageId: String,
        args: Map<String, String> = emptyMap(),
        undo: UndoKind? = null,
    ) {
        val id = ++noticeSeq
        _state.update { it.copy(notice = ActionNotice(id = id, messageId = messageId, args = args, undo = undo)) }
    }

    private companion object {
        const val COLLECTION_NAME_MAX_CHARS = 50
    }
}

internal fun selectionTitle(
    selectedGroups: List<LibraryGroup>,
    looseBookCount: Int,
    singleBookTitle: String?,
    isFolders: Boolean,
): SelectionTitle {
    val groupCount = selectedGroups.size
    return when {
        groupCount == 1 && looseBookCount == 0 -> SelectionTitle.Single(selectedGroups[0].name)
        groupCount == 0 && looseBookCount == 1 && singleBookTitle != null -> SelectionTitle.Single(singleBookTitle)
        groupCount > 0 && looseBookCount > 0 -> SelectionTitle.Mixed(groupCount, looseBookCount, isFolders)
        groupCount > 0 -> SelectionTitle.Groups(groupCount, isFolders)
        else -> SelectionTitle.Books(looseBookCount)
    }
}

internal fun bookActionMessageId(action: BookAction): String = when (action) {
    BookAction.Pin -> "action-pinned"
    BookAction.Unpin -> "action-unpinned"
    BookAction.HideFromHome -> "action-hidden"
    BookAction.ShowOnHome -> "action-shown"
    BookAction.MarkFinished -> "action-marked-finished"
    BookAction.MarkUnfinished -> "action-marked-unfinished"
    BookAction.MarkDidNotFinish -> "action-marked-dnf"
}

internal fun collectionActionMessageId(action: CollectionAction): String = when (action) {
    CollectionAction.Create -> "action-collection-created"
    CollectionAction.Rename -> "action-collection-renamed"
    CollectionAction.Delete -> "action-collection-deleted"
    CollectionAction.AddBooks -> "action-collection-added"
    CollectionAction.RemoveBooks -> "action-collection-removed"
    CollectionAction.MoveBooks -> "action-collection-added"
    CollectionAction.Undo -> "action-collection-undone"
}

internal fun collectionErrorMessageId(error: CollectionError): String = when (error) {
    CollectionError.InvalidName -> "collection-error-empty"
    CollectionError.DuplicateName -> "collection-error-duplicate"
    CollectionError.TooManyCollections -> "collection-error-too-many"
    CollectionError.TooManyBooks -> "collection-error-too-many-books"
    CollectionError.NotFound, is CollectionError.Failed -> "collection-error-failed"
}
