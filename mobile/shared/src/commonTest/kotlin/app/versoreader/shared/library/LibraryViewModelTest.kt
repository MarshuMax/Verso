package app.versoreader.shared.library

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookDetails
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.BookStatus
import app.versoreader.shared.core.HomeSnapshot
import app.versoreader.shared.core.LibraryEvent
import app.versoreader.shared.core.LibraryBrowse
import app.versoreader.shared.core.LibraryGroup
import app.versoreader.shared.core.LibraryGroupSort
import app.versoreader.shared.core.LibraryQuerySource
import app.versoreader.shared.core.LibrarySnapshot
import app.versoreader.shared.core.LibrarySort
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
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
    fun deleteRemovesTheBookFromTheVisibleListAtOnce() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.librarySnapshot.value = LibrarySnapshot(
            revision = 1,
            partial = false,
            cached = false,
            books = listOf(book("a", "First"), book("b", "Second")),
        )
        val viewModel = LibraryViewModel(core)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.state.value.books?.map { it.id })

        viewModel.deleteBook("a")
        assertEquals(listOf("b"), viewModel.state.value.books?.map { it.id })

        advanceUntilIdle()
        assertEquals(listOf("b"), viewModel.state.value.books?.map { it.id })
        assertEquals(listOf(listOf("a")), core.deletedBatches)

        core.libraryEvents.tryEmit(
            LibraryEvent.Deleted(
                requestId = core.lastDeleteRequest!!,
                deleted = 0,
                removedBooks = emptyList(),
                errors = listOf("permission denied"),
            ),
        )
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.state.value.books?.map { it.id })
        assertEquals("First", viewModel.state.value.deleteFailedTitle)
        viewModel.deleteFailureShown()
        assertNull(viewModel.state.value.deleteFailedTitle)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun finishedRepliesOnlyApplyToTheirRequest() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.librarySnapshot.value = LibrarySnapshot(
            revision = 1,
            partial = false,
            cached = false,
            books = listOf(book("a", "First")),
        )
        val viewModel = LibraryViewModel(core)
        advanceUntilIdle()
        viewModel.openBook(book("a", "First"))
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.details?.finished)

        viewModel.markFinished(true)
        advanceUntilIdle()
        val request = core.lastFinishRequest!!
        assertEquals(true, viewModel.state.value.details?.finished)

        core.libraryEvents.tryEmit(
            LibraryEvent.Finished(
                requestId = request + 1000,
                finished = false,
                changed = emptyList(),
                error = "another request",
            ),
        )
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.details?.finished)

        core.libraryEvents.tryEmit(
            LibraryEvent.Finished(
                requestId = request,
                finished = false,
                changed = emptyList(),
                error = "failed to save",
            ),
        )
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.details?.finished)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun queryChangesAreDebouncedWhileSortIsImmediate() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.librarySnapshot.value = LibrarySnapshot(
            revision = 1,
            partial = false,
            cached = false,
            books = listOf(book("a", "First")),
        )
        val viewModel = LibraryViewModel(core)
        advanceUntilIdle()
        viewModel.openSearch()
        advanceUntilIdle()
        val immediate = core.listingQueries.size

        viewModel.setQuery("f")
        viewModel.setQuery("fi")
        advanceTimeBy(100)
        assertEquals(immediate, core.listingQueries.size)
        advanceUntilIdle()
        assertEquals(immediate + 1, core.listingQueries.size)
        assertEquals("fi", core.listingQueries.last().query)

        viewModel.setSort(LibrarySort.Author)
        advanceUntilIdle()
        assertEquals(immediate + 2, core.listingQueries.size)
        assertEquals(LibrarySort.Author, core.listingQueries.last().sort)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun groupSortIsPerViewWhileBookSortIsShared() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.librarySnapshot.value = LibrarySnapshot(
            revision = 1,
            partial = false,
            cached = false,
            books = listOf(book("a", "First")),
        )
        val model = LibraryViewModel(core)
        advanceUntilIdle()
        assertEquals(LibraryQuerySource.Library, core.listingSources.last())

        model.setBrowse(LibraryBrowse.Authors)
        model.setGroupSort(LibraryGroupSort.MostBooks)
        advanceUntilIdle()
        assertEquals(LibraryGroupSort.MostBooks, core.listingQueries.last().groupSort)
        assertEquals(LibraryBrowse.Authors, core.listingQueries.last().browse)

        model.setBrowse(LibraryBrowse.Series)
        advanceUntilIdle()
        assertEquals(LibraryGroupSort.Name, model.state.value.groupSort)
        assertEquals(LibraryGroupSort.Name, core.listingQueries.last().groupSort)
        model.setGroupSort(LibraryGroupSort.RecentlyAdded)
        model.setSort(LibrarySort.Author)
        advanceUntilIdle()

        model.setBrowse(LibraryBrowse.Authors)
        advanceUntilIdle()
        assertEquals(LibraryGroupSort.MostBooks, core.listingQueries.last().groupSort)
        assertEquals(LibrarySort.Author, core.listingQueries.last().sort, "one book sort is shared by every view")
        model.setBrowse(LibraryBrowse.Series)
        advanceUntilIdle()
        assertEquals(LibraryGroupSort.RecentlyAdded, core.listingQueries.last().groupSort)
        assertEquals(LibrarySort.Author, core.listingQueries.last().sort)
        model.viewModelScope.cancel()
    }

    @Test
    fun detailsUnderTheReaderFollowItsProgress() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val item = book("a", "First")
        val before = BookDetails(item, BookStatus.Unread, progress = 0, lastOpened = 0, finished = false)
        core.detailsById["a"] = before
        val model = LibraryViewModel(core)
        model.openBook(item)
        advanceUntilIdle()
        core.detailsById["a"] = before.copy(status = BookStatus.Reading, progress = 4200)
        core.libraryEvents.tryEmit(LibraryEvent.Home(HomeSnapshot()))
        advanceUntilIdle()
        assertEquals(4200, model.state.value.details?.progress)
        model.viewModelScope.cancel()
    }

    @Test
    fun aLibraryChangedUnderAnOpenBookIsListedOnceItCloses() = runTest(dispatcher) {
        val core = FakeVersoCore()
        fun library(vararg ids: String) = LibrarySnapshot(1, partial = false, cached = false, books = ids.map { book(it, it) })
        core.reader.value = FakeReaderSession("a")
        core.librarySnapshot.value = library("a")
        val model = LibraryViewModel(core)
        advanceUntilIdle()
        assertEquals(listOf("a"), model.state.value.books?.map { it.id }, "nothing was listed before")

        val listed = core.listingQueries.size
        core.librarySnapshot.value = library("a", "b")
        repeat(3) { core.libraryEvents.tryEmit(LibraryEvent.Home(HomeSnapshot())) }
        advanceUntilIdle()
        assertEquals(listed, core.listingQueries.size)

        core.reader.value = null
        advanceUntilIdle()
        assertEquals(listed + 1, core.listingQueries.size)
        assertEquals(listOf("a", "b"), model.state.value.books?.map { it.id })
        model.viewModelScope.cancel()
    }

    @Test
    fun allBookSearchDoesNotDiscardTheGroupUnderIt() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val group = LibraryGroup("author", "An Author", 1)
        core.groups = listOf(group)
        val model = LibraryViewModel(core)
        model.setBrowse(LibraryBrowse.Authors)
        model.openGroup(group)
        advanceUntilIdle()
        core.groups = emptyList()
        model.openSearch()
        advanceUntilIdle()
        core.groups = listOf(group)
        core.librarySnapshot.value = LibrarySnapshot(1, partial = false, cached = false, books = listOf(book("a", "First")))
        advanceUntilIdle()
        model.closeSearch()
        assertNull(model.state.value.books, "search results would clamp the restored scroll")
        advanceUntilIdle()
        assertEquals(group.key, core.listingQueries.last().group)
        model.viewModelScope.cancel()
    }

    private fun book(id: String, title: String) = BookItem(
        id = id,
        title = title,
        authors = "An Author",
        series = "",
        seriesIndex = "",
        seriesNumber = "",
        format = "EPUB",
        coverKey = null,
        available = true,
    )
}
