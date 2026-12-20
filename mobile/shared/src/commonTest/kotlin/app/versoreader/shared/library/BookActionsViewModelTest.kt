package app.versoreader.shared.library

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookAction
import app.versoreader.shared.core.BookActionError
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.BookStatus
import app.versoreader.shared.core.CollectionAction
import app.versoreader.shared.core.CollectionChange
import app.versoreader.shared.core.CollectionError
import app.versoreader.shared.core.CollectionSummary
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.core.HomeSnapshot
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibraryListing
import app.versoreader.shared.core.LibrarySnapshot
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BookActionsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun deleteProtectionBlocksNonFolderGroupsAndLinkedBooks() = runTest(dispatcher) {
        val local = book("l1", "Local Book", linked = false)
        val linked = book("k1", "Linked Book", linked = true)

        assertTrue(canDeleteBooks(listOf(local)))
        assertFalse(canDeleteBooks(listOf(linked)))
        assertFalse(canDeleteBooks(listOf(local, linked)))
        assertTrue(canDeleteBooks(listOf(local), selectedGroupsCount = 1, browse = LibraryBrowse.Folders))
        assertFalse(canDeleteBooks(listOf(linked), selectedGroupsCount = 1, browse = LibraryBrowse.Folders))
        assertFalse(canDeleteBooks(listOf(local), selectedGroupsCount = 1, browse = LibraryBrowse.Collections))
        assertFalse(canDeleteBooks(listOf(local), selectedGroupsCount = 1, browse = LibraryBrowse.Authors))
        assertFalse(canDeleteBooks(listOf(local), selectedGroupsCount = 1, browse = LibraryBrowse.Series))
        assertFalse(canDeleteBooks(listOf(local), selectedGroupsCount = 1, browse = LibraryBrowse.Genres))
        assertFalse(canDeleteBooks(listOf(local), selectedGroupsCount = 1, browse = LibraryBrowse.Status))

        val core = FakeVersoCore()
        core.onScopeBooks = { listOf(local) }
        val viewModel = BookActionsViewModel(core)

        // Single selected Collection omits file deletion and offers collection deletion instead.
        val col = LibraryGroup(key = "c1", name = "Favorites", bookCount = 1)
        viewModel.openSelectionActions(
            browse = LibraryBrowse.Collections,
            path = emptyList(),
            selectedBooks = emptyList(),
            selectedGroups = listOf(col),
        )
        advanceUntilIdle()
        val colSheet = assertIs<ActionsSheet.BatchMenu>(viewModel.state.value.sheet)
        assertFalse(colSheet.allowFileDelete)
        assertEquals(col, colSheet.deleteCollection)

        // Selected Folder with only local books allows file deletion; adding a linked book disables it.
        val folder = LibraryGroup(key = "/books/SciFi", name = "SciFi", bookCount = 1)
        viewModel.openSelectionActions(
            browse = LibraryBrowse.Folders,
            path = emptyList(),
            selectedBooks = emptyList(),
            selectedGroups = listOf(folder),
        )
        advanceUntilIdle()
        val folderSheet = assertIs<ActionsSheet.BatchMenu>(viewModel.state.value.sheet)
        assertTrue(folderSheet.allowFileDelete)
        assertNull(folderSheet.deleteCollection)

        core.onScopeBooks = { listOf(local, linked) }
        viewModel.openSelectionActions(
            browse = LibraryBrowse.Folders,
            path = emptyList(),
            selectedBooks = emptyList(),
            selectedGroups = listOf(folder),
        )
        advanceUntilIdle()
        val linkedFolderSheet = assertIs<ActionsSheet.BatchMenu>(viewModel.state.value.sheet)
        assertFalse(linkedFolderSheet.allowFileDelete)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun menuOptionsUpdateForPinHideFinishedAndDidNotFinish() {
        val reading = book("r", "The Waves", status = BookStatus.Reading, progress = 4200)
        val pinned = book("p", "The Odyssey", status = BookStatus.Reading, progress = 1500, pinned = true)
        val hidden = book("h", "Dune", status = BookStatus.Reading, progress = 2000, hidden = true)
        val unread = book("u", "Kidnapped", status = BookStatus.Unread)
        val finished = book("f", "Alice", status = BookStatus.Finished, progress = 10_000, pinned = true)
        val dnf = book("d", "Middlemarch", status = BookStatus.DidNotFinish, progress = 1200)
        val home = HomeSnapshot(
            current = HomeBook(reading, progress = 4200, lastOpened = 100),
            others = listOf(HomeBook(pinned, progress = 1500, lastOpened = 90, pinned = true)),
        )

        val readingHome = homeMenuOptions(reading, home)
        assertTrue(readingHome.showPin && !readingHome.pinned)
        assertTrue(readingHome.showHide && !readingHome.hidden)

        val pinnedHome = homeMenuOptions(pinned, home)
        assertTrue(pinnedHome.showPin && pinnedHome.pinned)
        assertTrue(pinnedHome.showHide && !pinnedHome.hidden)

        val hiddenHome = homeMenuOptions(hidden, home)
        assertTrue(hiddenHome.showPin && !hiddenHome.pinned)
        assertTrue(hiddenHome.showHide && hiddenHome.hidden)

        val unreadHome = homeMenuOptions(unread, home)
        assertTrue(unreadHome.showPin && !unreadHome.pinned)
        assertFalse(unreadHome.showHide)

        val dnfHome = homeMenuOptions(dnf, home)
        assertFalse(dnfHome.showPin)
        assertFalse(dnfHome.showHide)

        // Status toggles reflect single and mixed selections.
        val allFinished = statusMenuOptions(listOf(finished))
        assertTrue(allFinished.allFinished)
        assertFalse(allFinished.showDnf)

        val allDnf = statusMenuOptions(listOf(dnf))
        assertFalse(allDnf.allFinished)
        assertTrue(allDnf.showDnf && allDnf.allDnf)

        val mixed = statusMenuOptions(listOf(finished, reading, dnf))
        assertFalse(mixed.allFinished)
        assertTrue(mixed.showDnf && !mixed.allDnf)
    }

    @Test
    fun mixedSelectionDeduplicatesGroupAndLooseBooks() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val dune1 = book("d1", "Dune", status = BookStatus.Reading, progress = 5000)
        val dune2 = book("d2", "Dune Messiah", status = BookStatus.Unread)
        val standalone = book("s1", "The Waves", status = BookStatus.Finished)
        val folder = LibraryGroup(key = "/books/SciFi", name = "SciFi", bookCount = 2)
        core.onScopeBooks = { query ->
            if (query.browse == LibraryBrowse.Folders && query.folder == "/books/SciFi") {
                listOf(dune1, dune2)
            } else {
                emptyList()
            }
        }
        val viewModel = BookActionsViewModel(core)

        // Select the folder plus one book already inside it and one loose book outside it.
        viewModel.openSelectionActions(
            browse = LibraryBrowse.Folders,
            path = emptyList(),
            selectedBooks = listOf(dune1, standalone),
            selectedGroups = listOf(folder),
        )
        advanceUntilIdle()

        val sheet = assertIs<ActionsSheet.BatchMenu>(viewModel.state.value.sheet)
        assertFalse(sheet.loading)
        assertEquals(listOf("d1", "d2", "s1"), sheet.books.map { it.id })
        assertEquals(SelectionTitle.Mixed(groupCount = 1, bookCount = 1, isFolders = true), sheet.title)

        // Applying batch MarkFinished sends the deduplicated ids and exposes Undo.
        viewModel.applyBookAction(BookAction.MarkFinished, sheet.books.map { it.id })
        advanceUntilIdle()
        assertEquals(listOf(BookAction.MarkFinished to listOf("d1", "d2", "s1")), core.bookActions)
        val req = core.lastActionRequest!!
        core.libraryEvents.tryEmit(
            LibraryEvent.Action(
                requestId = req,
                action = BookAction.MarkFinished,
                changed = listOf("d1", "d2"),
                error = null,
            ),
        )
        advanceUntilIdle()

        val notice = viewModel.state.value.notice!!
        assertEquals("action-marked-finished", notice.messageId)
        val undo = assertIs<UndoKind.Book>(notice.undo)
        assertEquals(req, undo.requestId)

        viewModel.undo(undo)
        advanceUntilIdle()
        assertEquals(listOf(req), core.undoRequests)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun pinLimitErrorShowsNoticeWithoutUndo() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = BookActionsViewModel(core)
        viewModel.applyBookAction(BookAction.Pin, listOf("b4"))
        advanceUntilIdle()
        val req = core.lastActionRequest!!
        core.libraryEvents.tryEmit(
            LibraryEvent.Action(
                requestId = req,
                action = BookAction.Pin,
                changed = emptyList(),
                error = BookActionError.PinLimit,
            ),
        )
        advanceUntilIdle()

        val notice = viewModel.state.value.notice!!
        assertEquals("action-pin-limit", notice.messageId)
        assertNull(notice.undo)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun collectionsCreateMembershipRenameDeleteAndUndo() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.collectionList = listOf(
            CollectionSummary("c1", "Favorites", availableCount = 2, coverKeys = emptyList()),
            CollectionSummary("c2", "To read", availableCount = 1, coverKeys = emptyList()),
        )
        core.collectionsHoldingResult = listOf("c1")
        var deletedOpenCollection: String? = null
        val viewModel = BookActionsViewModel(core, onAfterMutation = { deletedOpenCollection = it })

        // Open membership sheet and verify current membership is reflected.
        viewModel.openAddToCollection(listOf("b1"))
        advanceUntilIdle()
        val addSheet = assertIs<ActionsSheet.AddToCollection>(viewModel.state.value.sheet)
        assertEquals(setOf("c1"), addSheet.holdingIds)
        assertEquals(listOf("Favorites", "To read"), addSheet.collections.map { it.name })

        // Tapping a held collection removes from it; tapping an unheld one adds to it.
        viewModel.toggleCollectionMembership("c1")
        advanceUntilIdle()
        assertEquals(listOf("c1" to listOf("b1")), core.collectionRemoves)

        viewModel.openAddToCollection(listOf("b1"))
        advanceUntilIdle()
        viewModel.toggleCollectionMembership("c2")
        advanceUntilIdle()
        assertEquals(listOf("c2" to listOf("b1")), core.collectionAdds)

        // Creating a collection validates empty name and surfaces duplicate-name error inline.
        viewModel.openCreateCollection(listOf("b1"))
        viewModel.submitCreateCollection()
        assertEquals(
            CollectionError.InvalidName,
            assertIs<ActionsSheet.CreateCollection>(viewModel.state.value.sheet).error,
        )
        viewModel.updateCollectionName("Favorites")
        viewModel.submitCreateCollection()
        advanceUntilIdle()
        assertEquals(listOf("Favorites" to listOf("b1")), core.collectionCreates)
        val duplicateReq = core.lastCollectionRequest!!
        core.libraryEvents.tryEmit(
            LibraryEvent.CollectionEdited(
                requestId = duplicateReq,
                change = null,
                error = CollectionError.DuplicateName,
            ),
        )
        advanceUntilIdle()
        assertEquals(
            CollectionError.DuplicateName,
            assertIs<ActionsSheet.CreateCollection>(viewModel.state.value.sheet).error,
        )

        // Rename and delete collection notify onAfterMutation and offer Undo.
        viewModel.openRenameCollection("c1", "Favorites")
        viewModel.updateCollectionName("Best")
        viewModel.submitRenameCollection()
        advanceUntilIdle()
        assertEquals(listOf("c1" to "Best"), core.collectionRenames)

        viewModel.openDeleteCollection("c1", "Best")
        viewModel.confirmDeleteCollection()
        advanceUntilIdle()
        assertEquals(listOf("c1"), core.collectionDeletes)
        val deleteReq = core.lastCollectionRequest!!
        core.libraryEvents.tryEmit(
            LibraryEvent.CollectionEdited(
                requestId = deleteReq,
                change = CollectionChange(
                    action = CollectionAction.Delete,
                    id = "c1",
                    otherId = null,
                    name = "Best",
                    books = listOf("b1"),
                    collections = emptyList(),
                ),
                error = null,
            ),
        )
        advanceUntilIdle()
        assertEquals("c1", deletedOpenCollection)
        val deleteNotice = viewModel.state.value.notice!!
        assertEquals("action-collection-deleted", deleteNotice.messageId)
        val undo = assertIs<UndoKind.Collection>(deleteNotice.undo)
        viewModel.undo(undo)
        advanceUntilIdle()
        assertEquals(listOf(deleteReq), core.collectionUndoRequests)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun librarySelectionAndDeletedOpenCollectionExit() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val bookA = book("a", "First")
        val groupF = LibraryGroup("col-1", "Favorites", bookCount = 1)
        core.librarySnapshot.value = LibrarySnapshot(1, partial = false, cached = false, books = listOf(bookA))
        core.onLibraryListing = { query, _ ->
            if (query.browse == LibraryBrowse.Collections && query.group == null) {
                LibraryListing(books = emptyList(), groups = listOf(groupF))
            } else {
                LibraryListing(books = listOf(bookA), groups = emptyList())
            }
        }
        val library = LibraryViewModel(core)
        advanceUntilIdle()

        library.setBrowse(LibraryBrowse.Collections)
        advanceUntilIdle()
        library.startSelection()
        library.selectAll()
        assertEquals(setOf("col-1"), library.state.value.selectedGroupKeys)
        assertEquals(1, library.state.value.selectedCount)
        library.cancelSelection()
        assertFalse(library.state.value.selectionActive)
        assertEquals(0, library.state.value.selectedCount)

        // Open the collection, then simulate deleting it: path pops back to Collections top.
        library.openGroup(groupF)
        advanceUntilIdle()
        assertEquals("col-1", library.state.value.currentCollectionId)
        library.onAfterMutation(deletedCollectionId = "col-1")
        advanceUntilIdle()
        assertTrue(library.state.value.path.isEmpty())
        library.viewModelScope.cancel()
    }

    private fun book(
        id: String,
        title: String,
        status: BookStatus = BookStatus.Unread,
        progress: Int = 0,
        pinned: Boolean = false,
        hidden: Boolean = false,
        linked: Boolean = false,
    ) = BookItem(
        id = id,
        title = title,
        authors = "Author",
        series = "",
        seriesIndex = "",
        seriesNumber = "",
        format = "EPUB",
        coverKey = null,
        available = true,
        status = status,
        progress = progress,
        linked = linked,
        pinned = pinned,
        hidden = hidden,
    )
}
