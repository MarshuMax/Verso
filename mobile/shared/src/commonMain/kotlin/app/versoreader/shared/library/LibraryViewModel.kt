package app.versoreader.shared.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookDetails
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.CollectionChange
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibraryGroupSort
import app.versoreader.shared.core.LibraryQuery
import app.versoreader.shared.core.LibraryQuerySource
import app.versoreader.shared.core.LibrarySort
import app.versoreader.shared.core.LinkedFileChange
import app.versoreader.shared.core.LinkedFileEdit
import app.versoreader.shared.core.LinkedFileTarget
import app.versoreader.shared.core.VersoCore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryViewMode { Grid, List }

/** One step of a Library tab's nested path: a folder, group or series. */
data class LibrarySegment(val key: String, val name: String)

/** A list's remembered first visible item, used when returning to a view. */
data class LibraryPosition(val index: Int = 0, val offset: Int = 0)

private data class LibraryViewOrigin(
    val browse: LibraryBrowse,
    val path: List<LibrarySegment>,
    val paths: Map<LibraryBrowse, List<LibrarySegment>>,
    val sort: LibrarySort,
    val groupSort: LibraryGroupSort,
    val groupSorts: Map<LibraryBrowse, LibraryGroupSort>,
    val searchActive: Boolean,
    val query: String,
    val searchAll: Boolean,
)

private data class DetailsOrigin(val fromHome: Boolean, val view: LibraryViewOrigin)

private data class DetailsDrill(
    val targetBrowse: LibraryBrowse,
    val targetPath: List<LibrarySegment>,
    val origin: DetailsOrigin,
    val detailsBook: BookItem,
    val details: BookDetails?,
    val detailsLoading: Boolean,
)

private fun LibraryUiState.viewOrigin() = LibraryViewOrigin(
    browse = browse,
    path = path,
    paths = paths,
    sort = sort,
    groupSort = groupSort,
    groupSorts = groupSorts,
    searchActive = searchActive,
    query = query,
    searchAll = searchAll,
)

data class LibraryUiState(
    /** The visible books; null until the first listing arrives. */
    val books: List<BookItem>? = null,
    val groups: List<LibraryGroup> = emptyList(),
    /** Layout for views that contain groups; independent from [bookLayout]. */
    val groupLayout: LibraryViewMode = LibraryViewMode.Grid,
    /** Layout for books-only views; independent from [groupLayout]. */
    val bookLayout: LibraryViewMode = LibraryViewMode.Grid,
    val browse: LibraryBrowse = LibraryBrowse.AllBooks,
    /** The current tab's nested path; empty at the top level. */
    val path: List<LibrarySegment> = emptyList(),
    /** Each tab keeps its own nested path while another tab is open. */
    val paths: Map<LibraryBrowse, List<LibrarySegment>> = emptyMap(),
    /** Folders: the core-resolved folder path, including a single root shown at the top. */
    val currentFolder: String? = null,
    val sort: LibrarySort = LibrarySort.Title,
    /** The current view's group sort; each tab keeps its own in [groupSorts]. */
    val groupSort: LibraryGroupSort = LibraryGroupSort.Name,
    val groupSorts: Map<LibraryBrowse, LibraryGroupSort> = emptyMap(),
    /** Books are in series order rather than [sort]. */
    val seriesOrder: Boolean = false,
    val searchActive: Boolean = false,
    val query: String = "",
    /** Search the whole library instead of the current tab/path scope. */
    val searchAll: Boolean = false,
    /** The Library view was opened from Book Details; Back returns to Details. */
    val fromDetails: Boolean = false,
    val detailsBook: BookItem? = null,
    val details: BookDetails? = null,
    val detailsLoading: Boolean = false,
    /** Select mode for batch actions on books and groups. */
    val selectionActive: Boolean = false,
    val selectedBookIds: Set<String> = emptySet(),
    val selectedGroupKeys: Set<String> = emptySet(),
    /** Title of a book whose delete failed, shown in a snackbar until cleared. */
    val deleteFailedTitle: String? = null,
) {
    /** The layout the current listing uses: a view with groups uses the group layout. */
    val viewMode: LibraryViewMode
        get() = if (!searchActive && groups.isNotEmpty()) groupLayout else bookLayout

    val selectedCount: Int
        get() = selectedBookIds.size + selectedGroupKeys.size

    /** The open collection's id when browsing inside a user collection. */
    val currentCollectionId: String?
        get() = if (browse == LibraryBrowse.Collections) path.firstOrNull()?.key else null
}

/** Whether the top of this tab orders groups by its own group sort rather than the book sort. */
internal fun libraryUsesGroupSort(browse: LibraryBrowse, path: List<LibrarySegment>): Boolean =
    path.isEmpty() &&
        (browse == LibraryBrowse.Authors || browse == LibraryBrowse.Series ||
            browse == LibraryBrowse.Genres || browse == LibraryBrowse.Collections)

/** The key for remembering a view's row and scroll position, matching the prototype. */
internal fun LibraryUiState.viewKey(): String {
    val pathKey = path.joinToString("\u001f") { it.key }
    if (searchActive) {
        val scope = if (searchAll) "all" else "here"
        return "search|${browse.name}|$pathKey|$scope|${bookLayout.name}|${sort.name}"
    }
    val hasGroups = groups.isNotEmpty()
    val scrollSort = if (libraryUsesGroupSort(browse, path)) "g:${groupSort.name}" else "b:${sort.name}"
    val layout = if (hasGroups) groupLayout else bookLayout
    val kind = if (hasGroups) "groups" else "books"
    return "${browse.name}|$pathKey|$scrollSort|${layout.name}|$kind"
}

class LibraryViewModel(private val core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var listingJob: Job? = null
    private var queryJob: Job? = null
    private var listingSequence = 0L
    private var detailsSequence = 0L
    private var detailsOrigin: DetailsOrigin? = null
    private var drill: DetailsDrill? = null

    /** The library changed under an open book. */
    private var listingStale = false
    private val pendingDeletes = mutableMapOf<String, PendingDelete>()
    private val pendingFinishes = mutableMapOf<Long, String>()

    /** Scroll positions by [viewKey]; kept out of state so scrolling doesn't recompose. */
    private val scrollPositions = mutableMapOf<String, LibraryPosition>()

    private data class PendingDelete(val requestId: Long?, val title: String)

    init {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.libraryEvents.collect { event -> onLibraryEvent(event) }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.librarySnapshot.collect { snapshot ->
                if (snapshot == null) return@collect
                val present = snapshot.books.mapTo(HashSet()) { it.id }
                pendingDeletes.keys.filter { it !in present }.forEach { pendingDeletes.remove(it) }
                if (!snapshot.partial) {
                    val openDetailsId = _state.value.detailsBook?.id
                    if (openDetailsId != null && openDetailsId !in present) {
                        detailsSequence++
                        detailsOrigin = null
                        drill = null
                        _state.update { current ->
                            if (current.detailsBook?.id == openDetailsId) {
                                current.copy(
                                    detailsBook = null,
                                    details = null,
                                    detailsLoading = false,
                                    fromDetails = false,
                                )
                            } else {
                                current
                            }
                        }
                    }
                }
                libraryChanged()
            }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.reader.collect { reader -> if (reader == null && listingStale) refreshListing() }
        }
    }

    private fun scopedQuery(state: LibraryUiState, query: String): LibraryQuery {
        val folder: String?
        val group: String?
        val series: String?
        when (state.browse) {
            LibraryBrowse.AllBooks -> {
                folder = null
                group = null
                series = null
            }
            LibraryBrowse.Folders -> {
                folder = state.path.lastOrNull()?.key
                group = null
                series = null
            }
            LibraryBrowse.Authors, LibraryBrowse.Genres -> {
                folder = null
                group = state.path.getOrNull(0)?.key
                series = state.path.getOrNull(1)?.key
            }
            LibraryBrowse.Series, LibraryBrowse.Status, LibraryBrowse.Collections -> {
                folder = null
                group = state.path.getOrNull(0)?.key
                series = null
            }
        }
        return LibraryQuery(
            query = query,
            sort = state.sort,
            groupSort = state.groupSort,
            browse = state.browse,
            folder = folder,
            group = group,
            series = series,
        )
    }

    private fun queryFor(state: LibraryUiState): LibraryQuery =
        if (state.searchActive && state.searchAll) {
            LibraryQuery(
                query = state.query,
                sort = state.sort,
                groupSort = state.groupSort,
                browse = LibraryBrowse.AllBooks,
                group = null,
            )
        } else {
            scopedQuery(state, if (state.searchActive) state.query else "")
        }

    /**
     * Lists the library again, but under an open book only once it closes: a large listing holds up
     * page turns, and a scan changes the library all the time.
     */
    private fun libraryChanged() {
        if (core.reader.value != null && _state.value.books != null) listingStale = true else refreshListing()
    }

    private fun refreshListing() {
        listingStale = false
        queryJob?.cancel()
        queryJob = null
        val query = queryFor(_state.value)
        val sequence = ++listingSequence
        listingJob?.cancel()
        listingJob = viewModelScope.launch {
            val listing = core.libraryListing(query, LibraryQuerySource.Library) ?: return@launch
            if (sequence != listingSequence) return@launch
            val visible = listing.books.filterNot { pendingDeletes.containsKey(it.id) }
            val visibleBookIds = visible.mapTo(HashSet()) { it.id }
            val visibleGroupKeys = listing.groups.mapTo(HashSet()) { it.key }
            _state.update { current ->
                // A nested group's listing contains its series sub-folders, not the group itself.
                val prunedBooks = current.selectedBookIds.filterTo(LinkedHashSet()) { it in visibleBookIds }
                val prunedGroups = current.selectedGroupKeys.filterTo(LinkedHashSet()) { it in visibleGroupKeys }
                current.copy(
                    books = visible,
                    groups = listing.groups,
                    seriesOrder = listing.seriesOrder,
                    currentFolder = listing.folder,
                    selectedBookIds = prunedBooks,
                    selectedGroupKeys = prunedGroups,
                )
            }
        }
    }

    fun toggleViewMode() {
        _state.update {
            val hasGroups = !it.searchActive && it.groups.isNotEmpty()
            if (hasGroups) {
                it.copy(
                    groupLayout = if (it.groupLayout == LibraryViewMode.Grid) LibraryViewMode.List else LibraryViewMode.Grid,
                )
            } else {
                it.copy(
                    bookLayout = if (it.bookLayout == LibraryViewMode.Grid) LibraryViewMode.List else LibraryViewMode.Grid,
                )
            }
        }
    }

    /** Changes the current view's layout directly; used by settings or tests. */
    fun setViewMode(groups: Boolean, mode: LibraryViewMode) {
        _state.update {
            if (groups) it.copy(groupLayout = mode) else it.copy(bookLayout = mode)
        }
    }

    fun setBrowse(browse: LibraryBrowse) {
        if (drill != null) {
            drill = null
            detailsOrigin = null
        }
        _state.update { state ->
            val paths = state.paths + (state.browse to state.path)
            val nextPath = paths[browse] ?: emptyList()
            state.copy(
                browse = browse,
                path = nextPath,
                paths = paths,
                currentFolder = if (browse == LibraryBrowse.Folders) nextPath.lastOrNull()?.key else null,
                books = null,
                groups = emptyList(),
                seriesOrder = false,
                searchActive = false,
                query = "",
                searchAll = false,
                selectionActive = false,
                selectedBookIds = emptySet(),
                selectedGroupKeys = emptySet(),
                fromDetails = false,
                groupSort = state.groupSorts[browse] ?: LibraryGroupSort.Name,
            )
        }
        refreshListing()
    }

    private fun setPath(path: List<LibrarySegment>) {
        _state.update { state ->
            state.copy(
                path = path,
                paths = state.paths + (state.browse to path),
                currentFolder = if (state.browse == LibraryBrowse.Folders) path.lastOrNull()?.key else null,
                books = null,
                groups = emptyList(),
                seriesOrder = false,
                searchActive = false,
                query = "",
                searchAll = false,
                selectionActive = false,
                selectedBookIds = emptySet(),
                selectedGroupKeys = emptySet(),
            )
        }
        refreshListing()
    }

    fun openGroup(group: LibraryGroup) {
        setPath(_state.value.path + LibrarySegment(group.key, group.name))
    }

    /** Opens search scoped to [group], navigating into it first if needed. */
    fun searchInGroup(group: LibraryGroup, isCurrentOpen: Boolean) {
        val current = _state.value
        val nextPath = if (isCurrentOpen) {
            current.path
        } else {
            current.path + LibrarySegment(group.key, group.name)
        }
        _state.update { state ->
            state.copy(
                path = nextPath,
                paths = state.paths + (state.browse to nextPath),
                currentFolder = if (state.browse == LibraryBrowse.Folders) nextPath.lastOrNull()?.key else state.currentFolder,
                books = null,
                groups = emptyList(),
                seriesOrder = false,
                searchActive = true,
                query = "",
                searchAll = false,
                selectionActive = false,
                selectedBookIds = emptySet(),
                selectedGroupKeys = emptySet(),
            )
        }
        refreshListing()
    }

    fun startSelection() {
        _state.update {
            it.copy(selectionActive = true, selectedBookIds = emptySet(), selectedGroupKeys = emptySet())
        }
    }

    fun cancelSelection() {
        _state.update {
            if (!it.selectionActive && it.selectedBookIds.isEmpty() && it.selectedGroupKeys.isEmpty()) {
                it
            } else {
                it.copy(selectionActive = false, selectedBookIds = emptySet(), selectedGroupKeys = emptySet())
            }
        }
    }

    fun toggleSelectBook(id: String) {
        _state.update { state ->
            if (!state.selectionActive) return@update state
            val next = if (id in state.selectedBookIds) state.selectedBookIds - id else state.selectedBookIds + id
            state.copy(selectedBookIds = next)
        }
    }

    fun toggleSelectGroup(key: String) {
        _state.update { state ->
            if (!state.selectionActive) return@update state
            val next = if (key in state.selectedGroupKeys) state.selectedGroupKeys - key else state.selectedGroupKeys + key
            state.copy(selectedGroupKeys = next)
        }
    }

    fun selectAll() {
        _state.update { state ->
            if (!state.selectionActive) return@update state
            val visibleGroups = if (state.searchActive) emptySet() else state.groups.mapTo(LinkedHashSet()) { it.key }
            val visibleBooks = state.books.orEmpty().mapTo(LinkedHashSet()) { it.id }
            state.copy(
                selectedGroupKeys = state.selectedGroupKeys + visibleGroups,
                selectedBookIds = state.selectedBookIds + visibleBooks,
            )
        }
    }

    fun selectedBooks(): List<BookItem> {
        val state = _state.value
        val ids = state.selectedBookIds
        return state.books.orEmpty().filter { it.id in ids }
    }

    fun selectedGroups(): List<LibraryGroup> {
        val state = _state.value
        val keys = state.selectedGroupKeys
        return state.groups.filter { it.key in keys }
    }

    /** Applies a linked file edit: moves the visible path, closes deleted details and refreshes. */
    fun onLinkedFileChange(change: LinkedFileChange) {
        val deleted = change.deletedIds.toSet()
        if (change.edits.isNotEmpty()) {
            _state.update { current ->
                val foldersPath = if (current.browse == LibraryBrowse.Folders) {
                    current.path
                } else {
                    current.paths[LibraryBrowse.Folders].orEmpty()
                }
                val rewritten = rewriteFolderPath(foldersPath, change.edits)
                val newPath = if (current.browse == LibraryBrowse.Folders) rewritten else current.path
                val newPaths = if (current.browse == LibraryBrowse.Folders ||
                    current.paths.containsKey(LibraryBrowse.Folders)
                ) {
                    current.paths + (LibraryBrowse.Folders to rewritten)
                } else {
                    current.paths
                }
                current.copy(
                    path = newPath,
                    paths = newPaths,
                    currentFolder = if (current.browse == LibraryBrowse.Folders) {
                        rewritten.lastOrNull()?.key ?: current.currentFolder
                    } else {
                        current.currentFolder
                    },
                )
            }
        }
        if (deleted.isNotEmpty()) {
            val openDetails = _state.value.detailsBook?.id
            if (openDetails != null && openDetails in deleted) {
                detailsSequence++
                detailsOrigin = null
                drill = null
                _state.update { current ->
                    if (current.detailsBook?.id == openDetails) {
                        current.copy(
                            detailsBook = null,
                            details = null,
                            detailsLoading = false,
                            fromDetails = false,
                        )
                    } else {
                        current
                    }
                }
            }
            _state.update { current ->
                current.copy(books = current.books?.filterNot { it.id in deleted })
            }
        }
        cancelSelection()
        refreshListing()
        val details = _state.value.detailsBook
        if (details != null && details.id !in deleted) {
            reloadDetails(details.id)
        }
    }

    /** Refreshes the listing and open details after a book or collection action. */
    fun onAfterMutation(deletedCollectionId: String? = null) {
        cancelSelection()
        val current = _state.value
        if (deletedCollectionId != null &&
            current.browse == LibraryBrowse.Collections &&
            current.path.firstOrNull()?.key == deletedCollectionId
        ) {
            setPath(emptyList())
        } else {
            refreshListing()
        }
        current.detailsBook?.let { reloadDetails(it.id) }
    }

    /** Goes up one level in the current tab; Back and the header arrow call this. */
    fun closeGroup() {
        val state = _state.value
        val active = drill
        if (active != null && (state.path == active.targetPath || state.path.isEmpty())) {
            exitDrillToDetails()
            return
        }
        val path = state.path
        if (path.isEmpty()) return
        setPath(path.dropLast(1))
    }

    /** Back at a tab's top level: returns to Book Details when it was opened from there. */
    fun leaveLibrary(): Boolean {
        if (drill == null) return false
        exitDrillToDetails()
        return true
    }

    /** Leaves a Details drill-down when the user switches to another tab. */
    fun dismissDrill() {
        val active = drill != null || detailsOrigin != null || _state.value.fromDetails
        if (!active) return
        drill = null
        detailsOrigin = null
        detailsSequence++
        _state.update {
            it.copy(detailsBook = null, details = null, detailsLoading = false, fromDetails = false)
        }
    }

    /** Opens a Library group from a Book Details metadata link. */
    fun openFromDetails(browse: LibraryBrowse, path: List<LibrarySegment>) {
        val state = _state.value
        val book = state.detailsBook ?: return
        val origin = detailsOrigin ?: DetailsOrigin(fromHome = false, view = state.viewOrigin())
        detailsOrigin = origin
        drill = DetailsDrill(
            targetBrowse = browse,
            targetPath = path,
            origin = origin,
            detailsBook = book,
            details = state.details,
            detailsLoading = state.detailsLoading,
        )
        _state.update { current ->
            current.copy(
                browse = browse,
                path = path,
                paths = current.paths + (browse to path),
                currentFolder = if (browse == LibraryBrowse.Folders) path.lastOrNull()?.key else null,
                books = null,
                groups = emptyList(),
                seriesOrder = false,
                searchActive = false,
                query = "",
                searchAll = false,
                groupSort = current.groupSorts[browse] ?: LibraryGroupSort.Name,
                detailsBook = null,
                details = null,
                detailsLoading = false,
                fromDetails = true,
            )
        }
        refreshListing()
    }

    private fun exitDrillToDetails() {
        val active = drill ?: return
        drill = null
        val restored = active.origin.view
        _state.update { current ->
            current.copy(
                browse = restored.browse,
                path = restored.path,
                paths = restored.paths,
                currentFolder = if (restored.browse == LibraryBrowse.Folders) restored.path.lastOrNull()?.key else null,
                sort = restored.sort,
                groupSort = restored.groupSort,
                groupSorts = restored.groupSorts,
                searchActive = restored.searchActive,
                query = restored.query,
                searchAll = restored.searchAll,
                books = null,
                groups = emptyList(),
                seriesOrder = false,
                detailsBook = active.detailsBook,
                details = active.details,
                detailsLoading = active.detailsLoading,
                fromDetails = false,
            )
        }
        refreshListing()
    }

    /** Jumps to [depth] steps from the tab's top, as a breadcrumb does. */
    fun goToPath(depth: Int) {
        val path = _state.value.path
        val target = depth.coerceIn(0, path.size)
        if (target == path.size) return
        setPath(path.take(target))
    }

    fun setSort(sort: LibrarySort) {
        _state.update { it.copy(sort = sort) }
        refreshListing()
    }

    /** Changes the group order for the current view; other views keep their own. */
    fun setGroupSort(groupSort: LibraryGroupSort) {
        _state.update { it.copy(groupSort = groupSort, groupSorts = it.groupSorts + (it.browse to groupSort)) }
        refreshListing()
    }

    fun openSearch() {
        _state.update {
            it.copy(
                books = null,
                groups = emptyList(),
                searchActive = true,
                query = "",
                searchAll = false,
                selectionActive = false,
                selectedBookIds = emptySet(),
                selectedGroupKeys = emptySet(),
            )
        }
        refreshListing()
    }

    fun closeSearch() {
        // A short result list would clamp the scroll restored for the page underneath.
        _state.update {
            it.copy(
                books = null,
                groups = emptyList(),
                searchActive = false,
                query = "",
                searchAll = false,
                selectionActive = false,
                selectedBookIds = emptySet(),
                selectedGroupKeys = emptySet(),
            )
        }
        refreshListing()
    }

    /** Switches search between the current tab/path scope and the whole library. */
    fun setSearchAll(all: Boolean) {
        if (!_state.value.searchActive || _state.value.searchAll == all) return
        _state.update { it.copy(books = null, searchAll = all) }
        refreshListing()
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        // Drop any reply for the previous text immediately, then debounce the next listing.
        listingSequence++
        listingJob?.cancel()
        listingJob = null
        queryJob?.cancel()
        queryJob = viewModelScope.launch {
            delay(QUERY_DEBOUNCE_MS)
            queryJob = null
            refreshListing()
        }
    }

    /** The remembered first visible row for [viewKey]. */
    fun savedPosition(viewKey: String = _state.value.viewKey()): LibraryPosition =
        scrollPositions[viewKey] ?: LibraryPosition()

    /** Remembers [viewKey]'s first visible row for when the screen returns to it. */
    fun rememberPosition(viewKey: String, position: LibraryPosition) {
        scrollPositions[viewKey] = LibraryPosition(
            index = position.index.coerceAtLeast(0),
            offset = position.offset.coerceAtLeast(0),
        )
    }

    /** Remembers the current view's first visible row for when the screen returns to it. */
    fun rememberPosition(position: LibraryPosition) = rememberPosition(_state.value.viewKey(), position)

    fun openBook(book: BookItem, fromHome: Boolean = false) {
        val sequence = ++detailsSequence
        detailsOrigin = DetailsOrigin(fromHome = fromHome, view = _state.value.viewOrigin())
        drill = null
        _state.update {
            it.copy(detailsBook = book, details = null, detailsLoading = true, fromDetails = false)
        }
        viewModelScope.launch {
            val details = core.bookDetails(book.id)
            if (sequence != detailsSequence) return@launch
            _state.update { current ->
                if (current.detailsBook?.id != book.id) {
                    current
                } else {
                    current.copy(details = details, detailsLoading = false)
                }
            }
        }
    }

    /** Closes Book Details; true when Back should return to the Home tab. */
    fun closeDetails(): Boolean {
        detailsSequence++
        val fromHome = detailsOrigin?.fromHome == true
        detailsOrigin = null
        drill = null
        _state.update {
            it.copy(detailsBook = null, details = null, detailsLoading = false, fromDetails = false)
        }
        return fromHome
    }

    /** Removes the book from the visible list immediately, then asks the core to delete it. */
    fun deleteBook(id: String, title: String = "") =
        deleteBooks(listOf(id), if (title.isNotBlank()) mapOf(id to title) else emptyMap())

    /** Removes [ids] from the visible list immediately, then asks the core to delete them. */
    fun deleteBooks(ids: List<String>, titlesById: Map<String, String> = emptyMap()) {
        val targets = ids.distinct().filterNot { pendingDeletes.containsKey(it) }
        if (targets.isEmpty()) return
        val state = _state.value
        val titles = targets.associateWith { id ->
            titlesById[id]?.takeIf { it.isNotBlank() }
                ?: state.books?.firstOrNull { it.id == id }?.title
                ?: state.details?.book?.takeIf { it.id == id }?.title
                ?: state.detailsBook?.takeIf { it.id == id }?.title
                ?: ""
        }
        for (id in targets) {
            pendingDeletes[id] = PendingDelete(null, titles[id].orEmpty())
        }
        val targetSet = targets.toSet()
        val showsDeletedBefore = state.detailsBook?.id in targetSet || state.details?.book?.id in targetSet
        if (showsDeletedBefore) {
            detailsSequence++
            detailsOrigin = null
            drill = null
        }
        _state.update { current ->
            val showsDeleted = current.detailsBook?.id in targetSet || current.details?.book?.id in targetSet
            current.copy(
                books = current.books?.filterNot { it.id in targetSet },
                detailsBook = if (showsDeleted) null else current.detailsBook,
                details = if (showsDeleted) null else current.details,
                detailsLoading = if (showsDeleted) false else current.detailsLoading,
                fromDetails = if (showsDeleted) false else current.fromDetails,
                selectionActive = false,
                selectedBookIds = emptySet(),
                selectedGroupKeys = emptySet(),
            )
        }
        viewModelScope.launch {
            val requestId = core.deleteBooks(targets)
            if (requestId == null) {
                for (id in targets) pendingDeletes.remove(id)
                _state.update { it.copy(deleteFailedTitle = titles[targets.first()].orEmpty()) }
                refreshListing()
            } else {
                for (id in targets) {
                    if (pendingDeletes.containsKey(id)) {
                        pendingDeletes[id] = PendingDelete(requestId, titles[id].orEmpty())
                    }
                }
            }
        }
    }

    /** Clears the failed-delete snackbar message after it has been shown. */
    fun deleteFailureShown() {
        _state.update { if (it.deleteFailedTitle == null) it else it.copy(deleteFailedTitle = null) }
    }

    fun markFinished(finished: Boolean) {
        val details = _state.value.details ?: return
        val id = details.book.id
        _state.update { current ->
            current.copy(
                details = current.details?.let { if (it.book.id == id) it.copy(finished = finished) else it },
            )
        }
        viewModelScope.launch {
            val requestId = core.markFinished(listOf(id), finished)
            if (requestId == null) {
                reloadDetails(id)
            } else {
                pendingFinishes[requestId] = id
            }
        }
    }

    private fun onLibraryEvent(event: LibraryEvent) {
        when (event) {
            is LibraryEvent.Deleted -> {
                val matched = pendingDeletes.filterValues { it.requestId == event.requestId }.keys
                val affected = if (matched.isNotEmpty()) matched else pendingDeletes.filterValues { it.requestId == null }.keys
                val removed = event.removedBooks.toSet()
                var restore = false
                var failedTitle: String? = null
                for (id in affected) {
                    val pending = pendingDeletes[id] ?: continue
                    if (id !in removed) {
                        pendingDeletes.remove(id)
                        restore = true
                        failedTitle = failedTitle ?: pending.title
                    } else if (event.errors.isNotEmpty()) {
                        failedTitle = failedTitle ?: pending.title
                    }
                }
                if (failedTitle != null) _state.update { it.copy(deleteFailedTitle = failedTitle) }
                if (restore) refreshListing()
            }
            is LibraryEvent.Finished -> {
                val id = pendingFinishes.remove(event.requestId) ?: return
                if (event.changed.contains(id) || event.error != null) {
                    _state.update { current ->
                        val currentDetails = current.details
                        if (currentDetails?.book?.id != id) {
                            current
                        } else {
                            current.copy(details = currentDetails.copy(finished = event.finished))
                        }
                    }
                    reloadDetails(id)
                }
            }
            is LibraryEvent.Home -> {
                libraryChanged()
                // Reading moves the progress shown by the details under the reader.
                _state.value.details?.let { reloadDetails(it.book.id) }
            }
            is LibraryEvent.Action, is LibraryEvent.Undo -> {
                libraryChanged()
                _state.value.detailsBook?.let { reloadDetails(it.id) }
            }
            is LibraryEvent.CollectionEdited -> {
                event.change?.let(::applyCollectionNames)
                libraryChanged()
            }
            is LibraryEvent.CollectionUndo -> {
                event.change?.let(::applyCollectionNames)
                libraryChanged()
            }
            else -> {}
        }
    }

    private fun applyCollectionNames(change: CollectionChange) {
        val names = buildMap {
            for (summary in change.collections) {
                put(summary.id, summary.name)
            }
            if (change.id.isNotEmpty() && !change.name.isNullOrBlank()) {
                putIfAbsent(change.id, change.name)
            }
        }
        if (names.isEmpty()) return
        _state.update { current ->
            val savedPath = current.paths[LibraryBrowse.Collections]
            val updatedSaved = savedPath?.map { seg ->
                names[seg.key]?.let { seg.copy(name = it) } ?: seg
            }
            val updatedPath = if (current.browse == LibraryBrowse.Collections) {
                current.path.map { seg -> names[seg.key]?.let { seg.copy(name = it) } ?: seg }
            } else {
                current.path
            }
            val updatedPaths = when {
                updatedSaved != null && updatedSaved != savedPath ->
                    current.paths + (LibraryBrowse.Collections to updatedSaved)
                current.browse == LibraryBrowse.Collections && updatedPath != current.path ->
                    current.paths + (LibraryBrowse.Collections to updatedPath)
                else -> current.paths
            }
            if (updatedPath == current.path && updatedPaths == current.paths) {
                current
            } else {
                current.copy(path = updatedPath, paths = updatedPaths)
            }
        }
    }

    private fun reloadDetails(id: String) {
        val sequence = ++detailsSequence
        viewModelScope.launch {
            val details = core.bookDetails(id)
            if (sequence != detailsSequence) return@launch
            if (details == null) {
                _state.update { current ->
                    if (current.details?.book?.id == id || current.detailsBook?.id == id) {
                        detailsOrigin = null
                        drill = null
                        current.copy(
                            detailsBook = null,
                            details = null,
                            detailsLoading = false,
                            fromDetails = false,
                        )
                    } else {
                        current
                    }
                }
                return@launch
            }
            _state.update { current ->
                if (current.details?.book?.id == id || current.detailsBook?.id == id) {
                    current.copy(details = details, detailsLoading = false)
                } else {
                    current
                }
            }
        }
    }

    private companion object {
        const val QUERY_DEBOUNCE_MS = 150L
    }
}

/** Rewrites a visible Folders path when original folders are renamed or moved. */
internal fun rewriteFolderPath(path: List<LibrarySegment>, edits: List<LinkedFileEdit>): List<LibrarySegment> {
    var result = path
    for (edit in edits) {
        val target = edit.target as? LinkedFileTarget.Folder ?: continue
        val moved = edit.result as? LinkedFileTarget.Folder ?: continue
        val from = target.path.trimEnd('/')
        val to = moved.path.trimEnd('/')
        if (from.isEmpty() || from == to) continue
        val rootKey = linkedRootOf(from) ?: continue
        if (to != rootKey && !to.startsWith("$rootKey/")) continue
        val match = result.indexOfFirst { it.key == from || it.key.startsWith("$from/") }
        if (match < 0) continue
        val byKey = result.associateBy { it.key }
        val includeRoot = result.firstOrNull()?.key == rootKey
        val newChain = buildList {
            if (includeRoot) add(result.first())
            if (to != rootKey) {
                var key = rootKey
                for (part in to.removePrefix("$rootKey/").split('/')) {
                    if (part.isEmpty()) continue
                    key = "$key/$part"
                    add(LibrarySegment(key = key, name = byKey[key]?.name ?: part))
                }
            }
        }
        val tail = result.drop(match + 1).map { segment ->
            segment.copy(key = to + segment.key.removePrefix(from))
        }
        result = newChain + tail
    }
    return result
}
