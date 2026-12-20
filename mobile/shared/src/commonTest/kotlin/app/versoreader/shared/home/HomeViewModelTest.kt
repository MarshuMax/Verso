package app.versoreader.shared.home

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.BookAction
import app.versoreader.shared.core.BookItem
import app.versoreader.shared.core.HomeBook
import app.versoreader.shared.core.HomeSnapshot
import app.versoreader.shared.core.ImportError
import app.versoreader.shared.core.LinkedScan
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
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
    fun continueReadingFollowsTheLastOpenedBook() = runTest(dispatcher) {
        val core = FakeVersoCore()
        core.homeSnapshot.value = HomeSnapshot(
            current = HomeBook(book("a", "First"), progress = 2500, lastOpened = 10),
        )
        val viewModel = HomeViewModel(core)
        advanceUntilIdle()
        assertEquals("a", viewModel.state.value.current?.book?.id)

        core.homeSnapshot.value = HomeSnapshot(
            current = HomeBook(book("b", "Second"), progress = 6000, lastOpened = 20, started = false),
        )
        advanceUntilIdle()
        assertEquals("b", viewModel.state.value.current?.book?.id)
        assertEquals(6000, viewModel.state.value.current?.progress)
        assertEquals(false, viewModel.state.value.current?.started)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun homeShowsOthersWhileKeepingCurrentExclusive() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val pinned = HomeBook(
            book("p", "Pinned"),
            progress = 5000,
            lastOpened = 30,
            pinned = true,
            finished = true,
        )
        val recent = HomeBook(book("r", "Recent"), progress = 7500, lastOpened = 20)
        core.homeSnapshot.value = HomeSnapshot(
            current = HomeBook(book("a", "First"), progress = 2500, lastOpened = 10),
            others = listOf(pinned, recent),
        )
        val viewModel = HomeViewModel(core)
        advanceUntilIdle()
        assertEquals("a", viewModel.state.value.current?.book?.id)
        assertEquals(listOf("p", "r"), viewModel.state.value.others.map { it.book.id })
        assertEquals(true, viewModel.state.value.others.first().pinned)
        assertEquals(true, viewModel.state.value.others.first().finished)
        assertEquals(false, viewModel.state.value.others.last().pinned)

        core.homeSnapshot.value = HomeSnapshot(
            current = HomeBook(book("b", "Second"), progress = 6000, lastOpened = 40),
        )
        advanceUntilIdle()
        assertEquals("b", viewModel.state.value.current?.book?.id)
        assertEquals(emptyList(), viewModel.state.value.others)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun bookActionsAndUndoGoThroughTheCore() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = HomeViewModel(core)
        viewModel.applyBookAction(BookAction.Pin, listOf("a", "b"))
        viewModel.applyBookAction(BookAction.HideFromHome, emptyList())
        viewModel.undoBookAction(77L)
        advanceUntilIdle()
        assertEquals(listOf(BookAction.Pin to listOf("a", "b")), core.bookActions)
        assertEquals(listOf(77L), core.undoRequests)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun findingBooksShowsOnlyAfterASlowScanUpdatesLiveAndDisappearsAtTheEnd() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = HomeViewModel(core)
        advanceUntilIdle()
        assertEquals(null, viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = true, found = 1, automatic = true)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)
        advanceTimeBy(1_499)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(HomeDiscovery(running = true, found = 1, skipped = 0), viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = true, found = 7, automatic = true)
        runCurrent()
        assertEquals(HomeDiscovery(running = true, found = 7, skipped = 0), viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = false, found = 7, automatic = true)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun skippedAndErrorNoticesShowOnlyAfterAskedScansAndANewScanClearsThem() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = HomeViewModel(core)
        advanceUntilIdle()

        core.linkedScan.value = LinkedScan(running = false, failed = 2, automatic = true)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)
        core.linkedScan.value = LinkedScan(running = false, error = ImportError.Io("disk"), automatic = true)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = false, failed = 2, automatic = false)
        runCurrent()
        assertEquals(HomeDiscovery(running = false, found = 0, skipped = 2), viewModel.state.value.discovery)

        // A new scan clears the old notice before its own result is known.
        core.linkedScan.value = LinkedScan(running = true, automatic = false)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = false, error = ImportError.Io("disk"), automatic = false)
        runCurrent()
        assertEquals(HomeDiscovery(running = false, found = 0, skipped = 0, failed = true), viewModel.state.value.discovery)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun openingDiscoveryFromTheNoticeDismissesItUntilANewScan() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = HomeViewModel(core)
        advanceUntilIdle()

        core.linkedScan.value = LinkedScan(running = false, failed = 2, automatic = false)
        runCurrent()
        assertEquals(HomeDiscovery(running = false, found = 0, skipped = 2), viewModel.state.value.discovery)
        viewModel.onDiscoveryOpened()
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)

        // Updates to the same finished scan don't bring the dismissed notice back.
        core.linkedScan.value = LinkedScan(running = false, failed = 3, automatic = false)
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = true, automatic = false)
        runCurrent()
        core.linkedScan.value = LinkedScan(running = false, failed = 1, automatic = false)
        runCurrent()
        assertEquals(HomeDiscovery(running = false, found = 0, skipped = 1), viewModel.state.value.discovery)
        viewModel.onDiscoveryOpened()
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)

        core.linkedScan.value = LinkedScan(running = true, automatic = false)
        runCurrent()
        core.linkedScan.value = LinkedScan(running = false, error = ImportError.Io("disk"), automatic = false)
        runCurrent()
        assertEquals(HomeDiscovery(running = false, found = 0, skipped = 0, failed = true), viewModel.state.value.discovery)
        viewModel.onDiscoveryOpened()
        runCurrent()
        assertEquals(null, viewModel.state.value.discovery)
        viewModel.viewModelScope.cancel()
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
