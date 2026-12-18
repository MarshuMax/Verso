package app.versoreader.shared.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.core.ReaderScreen

/** A decoded page; the bitmap is null only in tests without a graphics backend. */
class PageBitmap(val bitmap: ImageBitmap?)

/** Turns RGBA page bytes into a bitmap off the main thread. */
interface PageDecoder {
    suspend fun decodePage(pixels: PagePixels): PageBitmap?
    fun logDebug(component: String, message: String)
}

/** The page area in device pixels with the cutout insets it sits inside. */
data class ReaderViewport(
    val screen: ReaderScreen,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
)

/** A screen rectangle in pixels that should not start the system edge back gesture. */
data class ReaderGestureRect(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Platform pieces the reader screen needs that commonMain can't touch. */
interface ReaderDisplay {
    /** The current page area and cutouts; recomposes when the screen changes. */
    @Composable
    fun viewport(): ReaderViewport

    /** Keeps the system bars hidden while [active], restoring them afterwards. */
    @Composable
    fun immersive(active: Boolean)

    /** Matches system bar icon contrast to a light or dark reader background, restoring on dispose. */
    @Composable
    fun systemBarAppearance(lightBackground: Boolean) {}

    /** Keeps the system edge back gesture out of small touch targets, such as selection handles. */
    @Composable
    fun excludeSystemGestures(rects: List<ReaderGestureRect>) {}
}

