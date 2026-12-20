package app.versoreader.shared.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookDetails
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibraryGroupSort
import app.versoreader.shared.core.LibraryQuery
import app.versoreader.shared.core.LibrarySort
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

data class LibraryUiState(
    /** The visible books; null until the first listing arrives. */
    val books: List<BookItem>? = null,
    val groups: List<LibraryGroup> = emptyList(),
    val viewMode: LibraryViewMode = LibraryViewMode.Grid,
    val browse: LibraryBrowse = LibraryBrowse.AllBooks,
    val selectedGroup: LibraryGroup? = null,
    val sort: LibrarySort = LibrarySort.Title,
    /** The current view's group sort; each tab keeps its own in [groupSorts]. */
    val groupSort: LibraryGroupSort = LibraryGroupSort.Name,
    val groupSorts: Map<LibraryBrowse, LibraryGroupSort> = emptyMap(),
    /** Books are in series order rather than [sort]. */
    val seriesOrder: Boolean = false,
    val searchActive: Boolean = false,
    val query: String = "",
    val detailsBook: BookItem? = null,
    val details: BookDetails? = null,
    val detailsLoading: Boolean = false,
    /** Title of a book whose delete failed, shown in a snackbar until cleared. */
    val deleteFailedTitle: String? = null,
)

class LibraryViewModel(private val core: VersoCore) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var listingJob: Job? = null
    private var queryJob: Job? = null
    private var listingSequence = 0L
    private var detailsSequence = 0L

    /** The library changed under an open book. */
    private var listingStale = false
    private val pendingDeletes = mutableMapOf<String, PendingDelete>()
    private val pendingFinishes = mutableMapOf<Long, String>()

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
                libraryChanged()
            }
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            core.reader.collect { reader -> if (reader == null && listingStale) refreshListing() }
        }
    }

    private fun queryFor(state: LibraryUiState): LibraryQuery =
        if (state.searchActive) {
            LibraryQuery(
                query = state.query,
                sort = state.sort,
                groupSort = state.groupSort,
                browse = LibraryBrowse.AllBooks,
                group = null,
            )
        } else {
            LibraryQuery(
                query = "",
                sort = state.sort,
                groupSort = state.groupSort,
                browse = state.browse,
                group = state.selectedGroup?.key,
            )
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
            val listing = core.libraryListing(query) ?: return@launch
            if (sequence != listingSequence) return@launch
            val visible = listing.books.filterNot { pendingDeletes.containsKey(it.id) }
            _state.update { current ->
                // A nested group's listing contains its series sub-folders, not the group itself.
                current.copy(books = visible, groups = listing.groups, seriesOrder = listing.seriesOrder)
            }
        }
    }

    fun toggleViewMode() {
        _state.update {
            it.copy(viewMode = if (it.viewMode == LibraryViewMode.Grid) LibraryViewMode.List else LibraryViewMode.Grid)
        }
    }

    fun setBrowse(browse: LibraryBrowse) {
        _state.update {
            it.copy(
                browse = browse,
                selectedGroup = null,
                searchActive = false,
                query = "",
                groupSort = it.groupSorts[browse] ?: LibraryGroupSort.Name,
            )
        }
        refreshListing()
    }

    fun openGroup(group: LibraryGroup) {
        _state.update { it.copy(books = null, selectedGroup = group, searchActive = false, query = "") }
        refreshListing()
    }

    fun closeGroup() {
        _state.update { it.copy(selectedGroup = null) }
        refreshListing()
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
        _state.update { it.copy(books = null, searchActive = true, query = "") }
        refreshListing()
    }

    fun closeSearch() {
        // A short result list would clamp the scroll restored for the page underneath.
        _state.update { it.copy(books = null, searchActive = false, query = "") }
        refreshListing()
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        queryJob?.cancel()
        queryJob = viewModelScope.launch {
            delay(QUERY_DEBOUNCE_MS)
            queryJob = null
            refreshListing()
        }
    }

    fun openBook(book: BookItem) {
        val sequence = ++detailsSequence
        _state.update { it.copy(detailsBook = book, details = null, detailsLoading = true) }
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

    fun closeDetails() {
        detailsSequence++
        _state.update { it.copy(detailsBook = null, details = null, detailsLoading = false) }
    }

    /** Removes the book from the visible list immediately, then asks the core to delete it. */
    fun deleteBook(id: String) {
        if (pendingDeletes.containsKey(id)) return
        val title = _state.value.books?.firstOrNull { it.id == id }?.title
            ?: _state.value.details?.book?.takeIf { it.id == id }?.title
            ?: _state.value.detailsBook?.takeIf { it.id == id }?.title
            ?: ""
        pendingDeletes[id] = PendingDelete(null, title)
        detailsSequence++
        _state.update { current ->
            val showsDeleted = current.detailsBook?.id == id || current.details?.book?.id == id
            current.copy(
                books = current.books?.filterNot { it.id == id },
                detailsBook = if (showsDeleted) null else current.detailsBook,
                details = if (showsDeleted) null else current.details,
                detailsLoading = if (showsDeleted) false else current.detailsLoading,
            )
        }
        viewModelScope.launch {
            val requestId = core.deleteBooks(listOf(id))
            if (requestId == null) {
                pendingDeletes.remove(id)
                _state.update { it.copy(deleteFailedTitle = title) }
                refreshListing()
            } else if (pendingDeletes.containsKey(id)) {
                pendingDeletes[id] = PendingDelete(requestId, title)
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
            else -> {}
        }
    }

    private fun reloadDetails(id: String) {
        val sequence = ++detailsSequence
        viewModelScope.launch {
            val details = core.bookDetails(id)
            if (sequence != detailsSequence || details == null) return@launch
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
