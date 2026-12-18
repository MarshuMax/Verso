package app.versoreader.shared.reader

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.ReaderEvent
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.test.FakePageDecoder
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeVersoCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val screen = ReaderScreen(width = 400, height = 600, dpi = 160)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.open(
        core: FakeVersoCore,
        viewModel: ReaderViewModel,
        bookId: String = "book",
    ): FakeReaderSession {
        viewModel.open(bookId, screen)
        advanceUntilIdle()
        return core.reader.value as FakeReaderSession
    }

    @Test
    fun aTurnRequestsThePrefetchedNeighbours() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val session = open(core, viewModel)
        advanceUntilIdle()
        assertEquals(listOf(0), session.presented.map { it.page })

        session.neighbourCalls.clear()
        session.pixelRequests.clear()
        viewModel.turn(forward = true)
        advanceUntilIdle()

        val slide = viewModel.state.value.slide
        assertNotNull(slide)
        assertEquals(1, slide.to.page.page)
        assertTrue(session.neighbourCalls.contains(false), "the previous neighbour is requested")
        assertTrue(session.neighbourCalls.contains(true), "the next neighbour is requested")
        assertTrue(session.pixelRequests.any { it.page == 2 }, "the page after the new page is prefetched")
        assertEquals(2, viewModel.state.value.next?.page?.page)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun presentedIsOnlyCalledForTheSettledPage() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val session = open(core, viewModel)
        advanceUntilIdle()
        assertEquals(listOf(0), session.presented.map { it.page })

        viewModel.turn(forward = true)
        advanceUntilIdle()
        val slide = viewModel.state.value.slide
        assertNotNull(slide)
        assertEquals(1, slide.to.page.page)
        assertEquals(listOf(0), session.presented.map { it.page }, "not presented mid-slide")

        viewModel.onSlideFinished(slide.id)
        advanceUntilIdle()
        assertEquals(listOf(0, 1), session.presented.map { it.page })

        // A relayout's new generation is presented once its first page is ready.
        val oldGeneration = session.layout.value!!.generation
        val nextGeneration = oldGeneration + 1
        session.layout.value = session.layout.value!!.copy(generation = nextGeneration)
        session.page.value = session.pageAt(0)
        advanceUntilIdle()
        val last = session.presented.last()
        assertEquals(nextGeneration, last.generation)
        assertEquals(0, last.page)
        assertEquals(listOf(0, 1, 0), session.presented.map { it.page })
        assertTrue(session.presented.all { it.generation == oldGeneration || it.generation == nextGeneration })
        assertFalse(session.presented.dropLast(1).any { it.generation == nextGeneration })
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aFastSecondTurnIsNotLost() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val session = open(core, viewModel)
        advanceUntilIdle()

        viewModel.turn(forward = true)
        advanceUntilIdle()
        val first = viewModel.state.value.slide
        assertNotNull(first)
        assertEquals(1, first.to.page.page)

        viewModel.turn(forward = true)
        advanceUntilIdle()
        val second = viewModel.state.value.slide
        assertNotNull(second)
        assertEquals(2, second.to.page.page)
        assertEquals(listOf(0), session.presented.map { it.page }, "the snapped page was not settled")

        viewModel.onSlideFinished(second.id)
        advanceUntilIdle()
        assertEquals(listOf(0, 2), session.presented.map { it.page })
        assertEquals(2, viewModel.state.value.page?.page?.page)
        assertNull(viewModel.state.value.slide)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun openWithAnotherBookClosesTheFirst() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val first = open(core, viewModel, "first")
        advanceUntilIdle()

        viewModel.open("second", screen)
        advanceUntilIdle()
        assertTrue(first.closed, "the open book is closed before the next opens")
        val second = core.reader.value as FakeReaderSession
        assertEquals("second", second.bookId)
        assertFalse(second.closed)
        assertTrue(viewModel.state.value.visible)
        assertEquals(listOf(0), second.presented.map { it.page })

        // Open with on the book already open just shows it.
        viewModel.open("second", screen)
        advanceUntilIdle()
        assertSame(second, core.reader.value)
        assertFalse(second.closed)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun barsCoverTheReadingTimeAndTurnsHideThemButTheSliderDoesNot() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val session = open(core, viewModel)
        advanceUntilIdle()

        viewModel.onTap(0.5f)
        assertEquals(listOf(true), session.covered)
        assertTrue(viewModel.state.value.barsVisible)

        viewModel.turn(forward = true)
        advanceUntilIdle()
        assertEquals(listOf(true, false), session.covered)
        assertFalse(viewModel.state.value.barsVisible)
        val slide = viewModel.state.value.slide
        assertNotNull(slide)
        viewModel.onSlideFinished(slide.id)
        advanceUntilIdle()

        viewModel.onTap(0.5f)
        assertTrue(viewModel.state.value.barsVisible)
        val coveredBefore = session.covered.size
        viewModel.goToProgress(5_000)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.barsVisible)
        assertEquals(coveredBefore, session.covered.size)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aTurnAfterAFailedPageStillTurns() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val session = open(core, viewModel)
        advanceUntilIdle()

        session.failNextTurn = ReaderEvent.PageFailed(page = 1, detail = "render failed")
        viewModel.turn(forward = true)
        advanceUntilIdle()

        assertNull(viewModel.state.value.slide)
        assertEquals(0, viewModel.state.value.page?.page?.page)
        assertEquals(ReaderMessage.PageFailed, viewModel.state.value.notice?.message)
        assertEquals(listOf(0), session.presented.map { it.page })

        viewModel.noticeShown(viewModel.state.value.notice!!.id)
        viewModel.turn(forward = true)
        advanceUntilIdle()
        val slide = viewModel.state.value.slide
        assertNotNull(slide)
        assertEquals(1, slide.to.page.page)
        viewModel.onSlideFinished(slide.id)
        advanceUntilIdle()
        assertEquals(listOf(0, 1), session.presented.map { it.page })
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aRotationWhileOpeningResizesOnceTheSessionBinds() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val gate = CompletableDeferred<Unit>()
        core.openGate = gate
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val portrait = ReaderScreen(width = 400, height = 600, dpi = 160)
        val landscape = ReaderScreen(width = 600, height = 400, dpi = 160)

        viewModel.open("book", portrait)
        advanceUntilIdle()
        viewModel.resize(landscape)
        gate.complete(Unit)
        advanceUntilIdle()

        val session = core.reader.value as FakeReaderSession
        assertEquals(listOf(landscape), session.sizes)
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun aFailedSaveIsSaidOnceUntilItRecovers() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder())
        val session = open(core, viewModel)
        advanceUntilIdle()

        session.emit(ReaderEvent.SaveFailed("denied"))
        advanceUntilIdle()
        val first = viewModel.state.value.notice
        assertNotNull(first)
        assertEquals(ReaderMessage.SaveFailed, first.message)
        viewModel.noticeShown(first.id)
        session.emit(ReaderEvent.SaveFailed("denied again"))
        advanceUntilIdle()
        assertNull(viewModel.state.value.notice)

        session.emit(ReaderEvent.SaveRecovered)
        session.emit(ReaderEvent.SaveFailed("denied later"))
        advanceUntilIdle()
        assertEquals(ReaderMessage.SaveFailed, viewModel.state.value.notice?.message)
        viewModel.viewModelScope.cancel()
    }
}
