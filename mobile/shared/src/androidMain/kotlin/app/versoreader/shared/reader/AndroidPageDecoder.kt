package app.versoreader.shared.reader

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.core.VersoLog
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes page pixels off the main thread; app-scoped and keeps no activity. */
class AndroidPageDecoder(context: Context) : PageDecoder {
    private val debug: Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    override suspend fun decodePage(pixels: PagePixels): PageBitmap? = withContext(Dispatchers.Default) {
        try {
            if (pixels.width <= 0 || pixels.height <= 0) return@withContext null
            val bytes = pixels.width.toLong() * pixels.height.toLong() * 4
            if (bytes > Int.MAX_VALUE || pixels.rgba.size < bytes.toInt()) return@withContext null
            val bitmap = Bitmap.createBitmap(pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels.rgba))
            PageBitmap(bitmap.asImageBitmap())
        } catch (t: Throwable) {
            VersoLog.e("Reader", "decoding a page failed: $t")
            null
        }
    }

    override fun logDebug(component: String, message: String) {
        if (!debug) return
        VersoLog.i(component, message)
    }
}
