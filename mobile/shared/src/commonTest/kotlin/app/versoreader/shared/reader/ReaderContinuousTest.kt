package app.versoreader.shared.reader

import androidx.lifecycle.viewModelScope
import app.versoreader.shared.core.FixedArea
import app.versoreader.shared.core.FixedAreaPage
import app.versoreader.shared.core.FixedLayout
import app.versoreader.shared.core.FixedPageView
import app.versoreader.shared.core.FixedViewport
import app.versoreader.shared.core.ReaderEvent
import app.versoreader.shared.core.ReaderScreen
import app.versoreader.shared.test.FakePageDecoder
import app.versoreader.shared.test.FakeReaderSession
import app.versoreader.shared.test.FakeSharing
import app.versoreader.shared.test.FakeVersoCore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderContinuousTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** Pages 2..4, 1000 px apart; page 3 is wider than the 400 px view and drawn from its 50th px. */
    private fun area(id: Long, generation: Long = 1, zoomId: Long = 0) = FixedArea(
        id = id,
        generation = generation,
        zoomId = zoomId,
        width = 500,
        height = 1600,
        viewLeft = 0,
        viewTop = 40,
        viewWidth = 400,
        viewHeight = 720,
        marginColor = 0xFFFFFFFF,
        gapColor = 0xFFECECEC,
        pages = (2..4).map { page ->
            val wide = page == 3
            FixedAreaPage(
                page = page,
                top = (page - 3) * 1000f + 200f,
                slotHeight = 1000f,
                width = if (wide) 800f else 300f,
                height = 988f,
                travelX = if (wide) 400f else 0f,
                drawnX = if (wide) 50 else 0,
                drawnTop = 0,
                drawnWidth = if (wide) 500 else 300,
                drawnHeight = 100,
            )
        },
    )

    private fun viewport(page: Int, panX: Float = 0f, panY: Float = 0f, generation: Long = 1, zoomId: Long = 0) =
        FixedViewport(
            generation = generation, page = page, baseScale = 1f, scale = 1f, pageWidth = 400f, pageHeight = 988f,
            travelX = 0f, travelY = 1000f, panX = panX, panY = panY, cols = 1, rows = 2, viewIndex = 0, viewCount = 2,
            zoom = 100, canFitWidth = false, drawX = 0, drawY = 0, drawWidth = 400, drawHeight = 720,
            continuous = true, zoomId = zoomId,
        )

    @Test
    fun aPlaceMovesTheDrawnAreaAndNeverAnOldOne() {
        val area = area(1)
        val place = assertNotNull(area.placeOf(viewport(3, panX = 0.25f, panY = 0.5f), null))
        assertEquals(700, place.row)
        val (narrow, wide) = area.pages
        assertEquals(50, place.left(narrow))
        assertEquals(-50, place.left(wide))
        // Another page of the same area, above the row the bitmap starts at.
        assertEquals(-300, area.placeOf(viewport(2, panY = 0.5f), null)?.row)
        assertNull(area.placeOf(viewport(6), null))
        assertNull(area.placeOf(viewport(3, generation = 2), null))
        assertNull(area.placeOf(viewport(3, zoomId = 1), null))
    }

    @Test
    fun twoBitmapsAreReusedAndOneStillOnTheScreenIsNeverDrawnInto() = runTest(dispatcher) {
        val session = FakeReaderSession("pdf-book")
        val decoder = FakePageDecoder()
        val shown = mutableListOf<Long>()
        var fits = true
        val loader = FixedAreaLoader(this, decoder, { area, _ -> fits.also { if (it) shown += area.id } })
        loader.load(session, area(1))
        advanceUntilIdle()
        loader.load(session, area(2))
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), shown)

        // The screen still shows the first; only the latest of those waiting is copied.
        loader.load(session, area(3))
        loader.load(session, area(4))
        loader.onFrame(1)
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), shown)
        loader.onFrame(2)
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L, 4L), shown)
        assertEquals(listOf(1L, 2L, 4L), session.areaRequests)
        assertSame(decoder.areaBitmaps[0], decoder.areaBitmaps[2])
        assertEquals(1, decoder.areaReuses)

        // One the reader zoomed away from meanwhile isn't shown, and holds nothing up.
        loader.onFrame(4)
        fits = false
        loader.load(session, area(5))
        advanceUntilIdle()
        fits = true
        loader.load(session, area(6))
        advanceUntilIdle()
        assertEquals(6L, shown.last())
        assertEquals(2, decoder.areaBitmaps.toSet().size)
        assertEquals(0, session.areasLent)
    }

    @Test
    fun aFailedCopyIsTriedOnceMoreWithoutTheSpareAndThenReported() = runTest(dispatcher) {
        val session = FakeReaderSession("pdf-book")
        val decoder = FakePageDecoder()
        val shown = mutableListOf<Long>()
        val failed = mutableListOf<Long>()
        val loader = FixedAreaLoader(this, decoder, { area, _ -> shown.add(area.id) }, { failed += it.id })
        // Out of memory once, on the very first area: nobody has to scroll to see it.
        decoder.areaFailures = 1
        loader.load(session, area(1))
        advanceUntilIdle()
        assertEquals(listOf(1L), shown)
        assertEquals(emptyList(), failed)

        decoder.areaFailures = 2
        loader.load(session, area(2))
        advanceUntilIdle()
        assertEquals(listOf(1L) to listOf(2L), shown to failed)
        assertEquals(0, session.areasLent)

        // With memory short, the spare goes and the next area makes its own.
        loader.load(session, area(3))
        advanceUntilIdle()
        loader.onFrame(3)
        loader.trim()
        loader.load(session, area(4))
        advanceUntilIdle()
        assertEquals(listOf(1L, 3L, 4L), shown)
        assertEquals(3, decoder.areaBitmaps.toSet().size)
    }

    @Test
    fun rowsOfAnAreaSplitOverItsStrips() {
        assertEquals(listOf(0 to 10..99, 1 to 100..199, 2 to 200..200), stripsOf(10..200, 100))
        assertEquals(listOf(1 to 100..150), stripsOf(100..150, 100))
        assertEquals(emptyList(), stripsOf(5..4, 100))
    }

    @Test
    fun onlyThePlaceTheScreenDrewIsPresented() = runTest(dispatcher) {
        val core = FakeVersoCore()
        val viewModel = ReaderViewModel(core, FakePageDecoder(), FakeSharing())
        viewModel.open("pdf-book", ReaderScreen(400, 800, 160))
        advanceUntilIdle()
        val session = assertNotNull(core.reader.value as? FakeReaderSession)
        val generation = assertNotNull(session.layout.value).generation + 1
        session.layout.value = session.layout.value?.copy(
            generation = generation,
            fixed = true,
            fixedView = FixedPageView(layout = FixedLayout.Continuous),
        )
        session.page.value = assertNotNull(session.page.value).copy(generation = generation, page = 3)
        session.emit(ReaderEvent.FixedViewport(viewport(3, generation = generation)))
        session.emit(ReaderEvent.FixedArea(area(1, generation)))
        advanceUntilIdle()
        val first = assertNotNull(viewModel.state.value.fixedPlace)
        assertEquals(emptyList(), session.presentedPlaces, "drawn, but not on the screen yet")

        viewModel.onFixedFrame(first)
        session.emit(ReaderEvent.FixedViewport(viewport(3, panY = 0.4f, generation = generation)))
        advanceUntilIdle()
        assertEquals(0.4f, viewModel.state.value.fixedPlace?.panY)
        assertEquals(listOf(Triple(1L, 3, 0f)), session.presentedPlaces)

        // A place outside the area waits for the next one, and the last one stays.
        session.emit(ReaderEvent.FixedViewport(viewport(9, generation = generation)))
        advanceUntilIdle()
        assertEquals(3, viewModel.state.value.fixedPlace?.page)

        // Under an app screen nothing is read; back on it, the place on the screen counts.
        viewModel.setAppScreenCovered(true)
        viewModel.onFixedFrame(first.copy(panY = 0.4f))
        advanceUntilIdle()
        assertEquals(1, session.presentedPlaces.size)
        viewModel.setAppScreenCovered(false)
        advanceUntilIdle()
        assertEquals(Triple(1L, 3, 0.4f), session.presentedPlaces.last())
        viewModel.viewModelScope.cancel()
    }
}
