package app.versoreader.shared.reader

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.versoreader.shared.core.AreaPixels
import app.versoreader.shared.core.PagePixels
import app.versoreader.shared.core.ReaderImage
import app.versoreader.shared.core.VersoLog
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes page pixels off the main thread; app-scoped and keeps no activity. */
class AndroidPageDecoder(context: Context) : PageDecoder {
    private val debug: Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    override suspend fun decodePage(pixels: PagePixels): PageBitmap? =
        decode(pixels.width, pixels.height, pixels.rgba, "page")

    override suspend fun decodeImage(image: ReaderImage): PageBitmap? =
        decode(image.width, image.height, image.rgba, "image")

    override suspend fun loadArea(pixels: AreaPixels, reuse: ImageBitmap?): PageBitmap? =
        withContext(Dispatchers.Default) {
            try {
                val old = reuse?.asAndroidBitmap()?.takeIf { it.allocationByteCount >= pixels.capacity }
                // Big enough for every zoom's area, which are all about as many pixels.
                val rows = ((pixels.capacity / 4 + pixels.width - 1) / pixels.width).coerceAtLeast(pixels.height)
                val bitmap = old ?: Bitmap.createBitmap(pixels.width, rows, Bitmap.Config.ARGB_8888)
                bitmap.reconfigure(pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
                val image = if (old != null) reuse else bitmap.asImageBitmap()
                pixels.copyTo(image)
                // Uploads it as a texture between frames rather than in the one that shows it.
                bitmap.prepareToDraw()
                PageBitmap(image)
            } catch (t: Throwable) {
                VersoLog.e("Reader", "copying an area failed: $t")
                null
            }
        }

    private suspend fun decode(width: Int, height: Int, rgba: ByteArray, what: String): PageBitmap? =
        withContext(Dispatchers.Default) {
            try {
                if (width <= 0 || height <= 0) return@withContext null
                val bytes = width.toLong() * height.toLong() * 4
                if (bytes > Int.MAX_VALUE || rgba.size < bytes.toInt()) return@withContext null
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
                PageBitmap(bitmap.asImageBitmap())
            } catch (t: Throwable) {
                VersoLog.e("Reader", "decoding a $what failed: $t")
                null
            }
        }

    override fun releaseImage(bitmap: ImageBitmap?) {
        val image = bitmap ?: return
        try {
            image.asAndroidBitmap().recycle()
        } catch (t: Throwable) {
            VersoLog.e("Reader", "freeing a picture failed: $t")
        }
    }

    override fun logDebug(component: String, message: String) {
        if (!debug) return
        VersoLog.i(component, message)
    }
}
