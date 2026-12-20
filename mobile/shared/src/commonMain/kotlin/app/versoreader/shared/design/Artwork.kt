package app.versoreader.shared.design

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import app.versoreader.shared.core.AppearancePalette

/** The four scene palettes Home picks from for a book. */
enum class HomeTone { Sea, Amber, Green, Plum }

/**
 * Picks a book's Home scene tone from its stable book id, so the same book has
 * the same tone on every launch and device.
 */
internal fun homeToneFor(bookId: String): HomeTone {
    var hash = 0xcbf29ce484222325UL
    for (byte in bookId.encodeToByteArray()) {
        hash = (hash xor byte.toUByte().toULong()) * 0x100000001b3UL
    }
    return when ((hash and 3UL).toInt()) {
        0 -> HomeTone.Sea
        1 -> HomeTone.Amber
        2 -> HomeTone.Green
        else -> HomeTone.Plum
    }
}

/** The original scene shared by the appearance preview, the first-launch fan and Home. */
@Composable
internal fun VersoScene(
    palette: AppearancePalette,
    modifier: Modifier = Modifier,
    tone: HomeTone = HomeTone.Sea,
) {
    val colors = sceneColors(palette, tone)
    Canvas(modifier) {
        scale(size.width / 360f, size.height / 270f, pivot = Offset.Zero) {
            drawRect(colors.sky, size = Size(360f, 270f))
            drawCircle(colors.sun, radius = 48f, center = Offset(268f, 89f))
            val farPath = Path().apply {
                moveTo(0f, 56f)
                quadraticTo(54f, 62f, 124f, 130f)
                quadraticTo(194f, 198f, 360f, 90f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(farPath, colors.far)
            val midPath = Path().apply {
                moveTo(0f, 78f)
                cubicTo(102f, 105f, 165f, 215f, 360f, 118f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(midPath, colors.mid)
            val seaPath = Path().apply {
                moveTo(0f, 186f)
                cubicTo(174f, 210f, 258f, 76f, 360f, 166f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(seaPath, colors.sea)
            val deepPath = Path().apply {
                moveTo(0f, 147f)
                cubicTo(139f, 108f, 158f, 225f, 360f, 178f)
                lineTo(360f, 270f)
                lineTo(0f, 270f)
                close()
            }
            drawPath(deepPath, colors.deep)
            for (i in 0 until 8) {
                val offset = i * 6f
                val wave = Path().apply {
                    moveTo(-1f, 132f + offset)
                    cubicTo(122f, 87f + offset, 208f, 249f + offset, 361f, 135f + offset)
                }
                drawPath(wave, Color.White.copy(alpha = 0.26f), style = Stroke(width = 0.7f))
            }
        }
    }
}

internal data class SceneColors(
    val sky: Color,
    val sun: Color,
    val far: Color,
    val mid: Color,
    val sea: Color,
    val deep: Color,
)

internal fun sceneColors(palette: AppearancePalette, tone: HomeTone = HomeTone.Sea): SceneColors = when (palette) {
    AppearancePalette.Warm -> SceneColors(
        sky = Color(0xFFFFDBA7),
        sun = Color(0xFFFFF4CE),
        far = Color(0xFFFFB982),
        mid = Color(0xFFE48C63),
        sea = Color(0xFFB7603C),
        deep = Color(0xFF6F3226),
    )
    AppearancePalette.Modern -> when (tone) {
        HomeTone.Sea -> SceneColors(
            sky = Color(0xFF9CE4DE),
            sun = Color(0xFFFFF2BA),
            far = Color(0xFF6BCACC),
            mid = Color(0xFF2C95AF),
            sea = Color(0xFF2262A4),
            deep = Color(0xFF152D67),
        )
        HomeTone.Amber -> SceneColors(
            sky = Color(0xFFFFDAAA),
            sun = Color(0xFFFFF0B2),
            far = Color(0xFFF8AF7A),
            mid = Color(0xFFE47E4A),
            sea = Color(0xFFB14F30),
            deep = Color(0xFF6C2C21),
        )
        HomeTone.Green -> SceneColors(
            sky = Color(0xFFBCE8CA),
            sun = Color(0xFFFDF5B3),
            far = Color(0xFF7CB697),
            mid = Color(0xFF439583),
            sea = Color(0xFF186759),
            deep = Color(0xFF133D3B),
        )
        HomeTone.Plum -> SceneColors(
            sky = Color(0xFFE5C1ED),
            sun = Color(0xFFFFE4BF),
            far = Color(0xFFC890BC),
            mid = Color(0xFFA269AA),
            sea = Color(0xFF743778),
            deep = Color(0xFF41224E),
        )
    }
}
