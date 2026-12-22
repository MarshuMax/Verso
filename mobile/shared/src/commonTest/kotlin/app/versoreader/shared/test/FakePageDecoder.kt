package app.versoreader.shared.test

import androidx.compose.ui.graphics.ImageBitmap
import app.versoreader.shared.core.AreaPixels
import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.core.ReaderImage
import app.versoreader.shared.reader.PageBitmap
import app.versoreader.shared.reader.PageDecoder

/** A page decoder with no graphics backend that records debug log lines. */
class FakePageDecoder : PageDecoder {
    val logs = mutableListOf<String>()
    var imageDecodeResult: PageBitmap? = PageBitmap(null)
    var imageDecodes = 0
    var releasedImages = 0

    override suspend fun decodePage(pixels: PagePixels): PageBitmap? = PageBitmap(null)

    override suspend fun decodeImage(image: ReaderImage): PageBitmap? {
        imageDecodes += 1
        return imageDecodeResult
    }

    /** The bitmaps areas were copied into, in order, and which of them were reused. */
    val areaBitmaps = mutableListOf<ImageBitmap>()
    var areaReuses = 0

    override suspend fun loadArea(pixels: AreaPixels, reuse: ImageBitmap?): PageBitmap? {
        if (reuse != null) areaReuses += 1
        return PageBitmap((reuse ?: FakeImageBitmap()).also { areaBitmaps += it })
    }

    override fun releaseImage(bitmap: ImageBitmap?) {
        releasedImages += 1
    }

    override fun logDebug(component: String, message: String) {
        logs += "$component: $message"
    }
}
