package app.versoreader.shared.test

import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.reader.PageBitmap
import app.versoreader.shared.reader.PageDecoder

/** A page decoder with no graphics backend that records debug log lines. */
class FakePageDecoder : PageDecoder {
    val logs = mutableListOf<String>()

    override suspend fun decodePage(pixels: PagePixels): PageBitmap? = PageBitmap(null)

    override fun logDebug(component: String, message: String) {
        logs += "$component: $message"
    }
}
