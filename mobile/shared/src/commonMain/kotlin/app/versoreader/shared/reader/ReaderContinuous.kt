package app.versoreader.shared.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.versoreader.shared.core.AreaPixels
import app.versoreader.shared.core.FixedArea
import app.versoreader.shared.core.FixedAreaPage
import app.versoreader.shared.core.FixedLayout
import app.versoreader.shared.core.FixedViewport
import app.versoreader.shared.core.ReaderLayout
import app.versoreader.shared.core.ReaderSession
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Whether the book is a PDF or comic scrolling through its pages. */
internal val ReaderLayout.continuous: Boolean
    get() = fixed && fixedView?.layout == FixedLayout.Continuous

/**
 * A place of a Continuous book in the area drawn around it: [page] leading, at [panX] of its sideways
 * travel and [panY] of its slot. Moving the place moves the drawing; nothing is drawn again.
 */
data class FixedPlaceImage(
    val area: FixedArea,
    val bitmap: ImageBitmap?,
    val page: Int,
    val panX: Float,
    val panY: Float,
) {
    /** The bitmap's row at the top of the view; the bitmap may end before the view does. */
    val row: Int
        get() = area.pages.first { it.page == page }.let { (it.top + panY * it.slotHeight).roundToInt() }

    /** Where [drawn]'s drawn part goes, across the view. */
    fun left(drawn: FixedAreaPage): Int = if (drawn.travelX > 0.5f) {
        (drawn.drawnX - panX * drawn.travelX).roundToInt()
    } else {
        ((area.viewWidth - drawn.width) / 2f).roundToInt().coerceAtLeast(0)
    }
}

/** [viewport]'s place in this area; null when it is of another layout or zoom, or its page isn't here. */
internal fun FixedArea.placeOf(viewport: FixedViewport, bitmap: ImageBitmap?): FixedPlaceImage? =
    if (viewport.generation == generation && viewport.zoomId == zoomId && pages.any { it.page == viewport.page }) {
        FixedPlaceImage(this, bitmap, viewport.page, viewport.panX, viewport.panY)
    } else {
        null
    }

/** Draws the place, moved sideways by [xOffset]; where nothing is drawn yet the paper color shows. */
internal fun DrawScope.drawFixedPlace(shown: FixedPlaceImage, viewport: ReaderViewport, paper: Color, xOffset: Float) {
    val area = shown.area
    val left = viewport.left + xOffset.roundToInt()
    drawRect(
        color = Color(area.marginColor),
        topLeft = Offset(left.toFloat(), viewport.top.toFloat()),
        size = Size(viewport.screen.width.toFloat(), viewport.screen.height.toFloat()),
    )
    val viewLeft = left + area.viewLeft
    val viewTop = viewport.top + area.viewTop
    val row = shown.row
    clipRect(
        left = viewLeft.toFloat(),
        top = viewTop.toFloat(),
        right = (viewLeft + area.viewWidth).toFloat(),
        bottom = (viewTop + area.viewHeight).toFloat(),
    ) {
        drawRect(color = Color(area.gapColor))
        for (page in area.pages) {
            val top = page.top - row
            if (top >= area.viewHeight || top + page.height <= 0f) continue
            val x = if (page.travelX > 0.5f) 0 else shown.left(page)
            val width = if (page.travelX > 0.5f) area.viewWidth else page.width.roundToInt()
            drawRect(
                color = paper,
                topLeft = Offset((viewLeft + x).toFloat(), (viewTop + top.roundToInt()).toFloat()),
                size = Size(width.toFloat(), page.height),
            )
            val bitmap = shown.bitmap ?: continue
            if (page.drawnHeight <= 0) continue
            drawImage(
                image = bitmap,
                srcOffset = IntOffset(0, page.drawnTop),
                srcSize = IntSize(page.drawnWidth, page.drawnHeight),
                dstOffset = IntOffset(viewLeft + shown.left(page), viewTop + page.drawnTop - row),
                dstSize = IntSize(page.drawnWidth, page.drawnHeight),
                filterQuality = FilterQuality.None,
            )
        }
    }
}

/**
 * Copies drawn areas into bitmaps, one at a time and always the latest. Two bitmaps are all there
 * are: the one on the screen, and the one the next area is copied into. That one is free again only
 * once the screen has shown the other ([onFrame]).
 */
internal class FixedAreaLoader(
    private val scope: CoroutineScope,
    private val decoder: PageDecoder,
    /** Shows the area; false when the place to show isn't in it. */
    private val show: (FixedArea, ImageBitmap?) -> Boolean,
) {
    private var next: Pair<ReaderSession, FixedArea>? = null
    private var job: Job? = null
    private var shownId: Long? = null
    private var shown: ImageBitmap? = null
    private var spare: ImageBitmap? = null
    /** Waits for the screen to leave [spare]; null when it already has. */
    private var leaving: CompletableDeferred<Unit>? = null

    fun load(session: ReaderSession, area: FixedArea) {
        next = session to area
        if (job?.isActive == true) return
        job = scope.launch {
            while (next != null) {
                leaving?.await()
                val (from, latest) = next ?: break
                next = null
                copy(from, latest)
            }
        }
    }

    private suspend fun copy(session: ReaderSession, area: FixedArea) {
        val start = TimeSource.Monotonic.markNow()
        val pixels: AreaPixels = session.areaPixels(area.id) ?: return
        val loaded = pixels.use {
            try {
                decoder.loadArea(it, spare)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                decoder.logDebug("Reader", "copying an area failed: $e")
                null
            }
        } ?: return
        decoder.logDebug(
            "ReaderPerf",
            "area id=${area.id} ${area.width}x${area.height} copy=${start.elapsedNow().inWholeMicroseconds}us",
        )
        if (!show(area, loaded.bitmap)) {
            // The place moved on while it was copied, and another area is coming.
            spare = loaded.bitmap
            return
        }
        spare = shown
        if (shownId != null) leaving = CompletableDeferred()
        shown = loaded.bitmap
        shownId = area.id
    }

    /** The screen drew a frame with area [id]. */
    fun onFrame(id: Long) {
        if (id != shownId) return
        leaving?.complete(Unit)
        leaving = null
    }

    /** Lets both bitmaps go: the book closed or no longer scrolls. */
    fun clear() {
        job?.cancel()
        job = null
        next = null
        shownId = null
        shown = null
        spare = null
        leaving = null
    }
}
