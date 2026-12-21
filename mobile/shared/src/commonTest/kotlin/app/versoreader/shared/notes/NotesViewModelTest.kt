package app.versoreader.shared.notes

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.AnnotationKind
import app.versoreader.shared.core.HighlightColor
import app.versoreader.shared.core.HighlightStyle
import app.versoreader.shared.core.NOTES_PAGE
import app.versoreader.shared.core.NoteEntry
import app.versoreader.shared.core.NotesBook
import app.versoreader.shared.core.NotesBookLine
import app.versoreader.shared.core.NotesBookSort
import app.versoreader.shared.core.NotesBooks
import app.versoreader.shared.core.NotesCounts
import app.versoreader.shared.core.NotesEntries
import app.versoreader.shared.core.NotesEvent
import app.versoreader.shared.core.NotesScope
import app.versoreader.shared.core.NotesShow
import app.versoreader.shared.core.NotesSort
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
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val waves = NotesBook(key = "waves", bookId = "w1", available = true, title = "The Waves", authors = "Virginia Woolf")

    private fun entry(id: String, book: NotesBook = waves) = NoteEntry(
        id = id,
        book = book,
        kind = AnnotationKind.Highlight,
        style = HighlightStyle.Highlight,
        color = HighlightColor.Yellow,
        quotation = "quote $id",
        note = null,
        chapter = "Chapter 1",
        created = "2026-12-01 10:00",
        startPosition = "/p[1]",
        endPosition = "/p[1]",
    )

    private fun entries(
        list: Long,
        offset: Int = 0,
        total: Int,
        items: List<NoteEntry>,
        book: NotesBook? = null,
    ) = NotesEntries(
        list = list,
        offset = offset,
        total = total,
        entries = items,
        counts = NotesCounts(highlights = items.size),
        book = book,
    )

    private fun books(list: Long, lines: List<NotesBookLine>) =
        NotesBooks(list = list, total = lines.size, lines = lines)

    private fun line(book: NotesBook, highlights: Int, bookmarks: Int, notes: Int) = NotesBookLine(
        book = book,
        counts = NotesCounts(highlights = highlights, bookmarks = bookmarks, notes = notes),
        latest = "2026-12-01 10:00",
    )

    @Test
    fun staleRepliesAreDroppedWhileTheNewestQueryRuns() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = NotesViewModel(core)
        viewModel.onShown()
        advanceUntilIdle()
        assertEquals(1, core.notesEntriesRequests.size)

        core.notesEvents.emit(NotesEvent.Entries(1, entries(list = 1, total = 2, items = listOf(entry("one"), entry("two")))))
        advanceUntilIdle()
        assertEquals(listOf("one", "two"), viewModel.state.value.entries.entries.map { it.id })

        viewModel.setShow(NotesShow.Bookmarks)
        advanceUntilIdle()
        assertEquals(2, core.notesEntriesRequests.size)

        // The replaced list's reply, and one never asked for, change nothing.
        core.notesEvents.emit(NotesEvent.Entries(1, entries(list = 9, total = 1, items = listOf(entry("stale")))))
        core.notesEvents.emit(NotesEvent.Entries(99, entries(list = 9, total = 1, items = listOf(entry("unknown")))))
        advanceUntilIdle()
        assertEquals(listOf("one", "two"), viewModel.state.value.entries.entries.map { it.id })

        core.notesEvents.emit(NotesEvent.Entries(2, entries(list = 2, total = 1, items = listOf(entry("bookmark")))))
        advanceUntilIdle()
        assertEquals(listOf("bookmark"), viewModel.state.value.entries.entries.map { it.id })
        assertEquals(2L, viewModel.state.value.entries.list)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aChangedFilterCoalescesBehindTheReplyAndOnlyTheNewestListShows() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = NotesViewModel(core)
        viewModel.onShown()
        advanceUntilIdle()
        core.notesEvents.emit(NotesEvent.Entries(1, entries(list = 1, total = 2, items = listOf(entry("one"), entry("two")))))
        advanceUntilIdle()

        // Four changes in a row: one query goes out, the rest wait as one.
        viewModel.setShow(NotesShow.Highlights)
        viewModel.setColor(HighlightColor.Blue)
        viewModel.setSort(NotesSort.Oldest)
        viewModel.setQuery("sea")
        advanceUntilIdle()
        assertEquals(2, core.notesEntriesRequests.size)

        // The superseded first query's reply is dropped, and the newest filters run.
        core.notesEvents.emit(NotesEvent.Entries(2, entries(list = 2, total = 2, items = listOf(entry("old")))))
        advanceUntilIdle()
        assertEquals(3, core.notesEntriesRequests.size)
        val sent = core.notesEntriesRequests.last()
        assertEquals(NotesShow.Highlights, sent.show)
        assertEquals(HighlightColor.Blue, sent.color)
        assertEquals(NotesSort.Oldest, sent.sort)
        assertEquals("sea", sent.text)

        core.notesEvents.emit(NotesEvent.Entries(3, entries(list = 3, total = 1, items = listOf(entry("sea")))))
        advanceUntilIdle()
        assertEquals(listOf("sea"), viewModel.state.value.entries.entries.map { it.id })
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun scrollingToTheEndAsksForTheNextPageOfTheSameList() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = NotesViewModel(core)
        viewModel.onShown()
        advanceUntilIdle()
        core.notesEvents.emit(NotesEvent.Entries(1, entries(list = 5, total = 3, items = listOf(entry("a"), entry("b")))))
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.entries.hasMore)

        viewModel.loadMoreEntries()
        advanceUntilIdle()
        assertEquals(listOf(Triple(5L, 2, NOTES_PAGE)), core.notesEntriesPageRequests)

        core.notesEvents.emit(NotesEvent.Entries(2, entries(list = 5, offset = 2, total = 3, items = listOf(entry("c")))))
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.state.value.entries.entries.map { it.id })
        assertEquals(false, viewModel.state.value.entries.hasMore)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun theAllListsFiltersSortsAndScrollReturnAfterAScopedVisit() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = NotesViewModel(core)
        viewModel.onShown()
        advanceUntilIdle()
        core.notesEvents.emit(NotesEvent.Entries(1, entries(list = 1, total = 2, items = listOf(entry("one"), entry("two")))))
        advanceUntilIdle()
        viewModel.rememberPosition("notes:all", NotesPosition(7, 12))

        viewModel.setShow(NotesShow.Highlights)
        advanceUntilIdle()
        core.notesEvents.emit(NotesEvent.Entries(2, entries(list = 2, total = 1, items = listOf(entry("one")))))
        advanceUntilIdle()
        viewModel.setColor(HighlightColor.Blue)
        advanceUntilIdle()
        core.notesEvents.emit(NotesEvent.Entries(3, entries(list = 3, total = 1, items = listOf(entry("one")))))
        advanceUntilIdle()
        viewModel.setQuery("sea")
        advanceUntilIdle()
        core.notesEvents.emit(NotesEvent.Entries(4, entries(list = 4, total = 1, items = listOf(entry("one")))))
        advanceUntilIdle()

        // The scoped view opens unfiltered, in book order, named by the row that opened it.
        viewModel.openScoped(NotesScope.Book(waves.key), waves)
        advanceUntilIdle()
        val scopedRequest = core.notesEntriesRequests.last()
        assertEquals(NotesScope.Book(waves.key), scopedRequest.scope)
        assertEquals(NotesShow.All, scopedRequest.show)
        assertEquals(null, scopedRequest.color)
        assertEquals(NotesSort.BookOrder, scopedRequest.sort)
        core.notesEvents.emit(
            NotesEvent.Entries(5, entries(list = 5, total = 1, items = listOf(entry("scoped", waves)), book = waves)),
        )
        advanceUntilIdle()
        assertEquals(waves, viewModel.state.value.scoped?.book)

        viewModel.closeScoped()
        val state = viewModel.state.value
        assertNull(state.scoped)
        assertEquals(NotesShow.Highlights, state.show)
        assertEquals(HighlightColor.Blue, state.color)
        assertEquals("sea", state.query)
        assertEquals(listOf("one"), state.entries.entries.map { it.id })
        assertEquals(NotesPosition(7, 12), viewModel.savedPosition("notes:all"))
        viewModel.viewModelScope.cancel()
    }


    @Test
    fun aSaveAfterTheListMakesTheNextShowAskAgain() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = NotesViewModel(core)
        core.noteSavesCount = 4
        viewModel.onShown()
        advanceUntilIdle()
        assertEquals(1, core.notesEntriesRequests.size)
        core.notesEvents.emit(NotesEvent.Entries(1, entries(list = 1, total = 1, items = listOf(entry("one")))))
        advanceUntilIdle()

        // Nothing was saved since the list: showing it again asks for nothing.
        viewModel.onShown()
        advanceUntilIdle()
        assertEquals(1, core.notesEntriesRequests.size)

        // A save lands after the list was made: the next show asks again.
        core.noteSavesCount = 5
        viewModel.onShown()
        advanceUntilIdle()
        assertEquals(2, core.notesEntriesRequests.size)
        viewModel.viewModelScope.cancel()
    }
    @Test
    fun theBooksTabAsksWithItsSortAndKeepsItsLines() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = NotesViewModel(core)
        viewModel.setTab(NotesTab.Books)
        viewModel.onShown()
        advanceUntilIdle()
        assertEquals(listOf("" to NotesBookSort.Recent), core.notesBooksRequests)

        val dune = NotesBook(key = "dune", bookId = null, available = false, title = "Dune", authors = "Frank Herbert")
        core.notesEvents.emit(
            NotesEvent.Books(
                1,
                books(
                    list = 3,
                    lines = listOf(line(waves, 2, 1, 0), line(dune, 1, 1, 1)),
                ),
            ),
        )
        advanceUntilIdle()
        assertEquals(listOf("waves", "dune"), viewModel.state.value.books.lines.map { it.book.key })
        assertEquals(true, viewModel.state.value.books.lines[1].book.removed)

        viewModel.setBooksSort(NotesBookSort.Title)
        advanceUntilIdle()
        assertEquals(NotesBookSort.Title, core.notesBooksRequests.last().second)
        viewModel.viewModelScope.cancel()
    }
}