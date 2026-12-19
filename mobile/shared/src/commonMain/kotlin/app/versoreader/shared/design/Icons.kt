package app.versoreader.shared.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Lucide outlines, tinted by the enclosing Icon. See assets/licenses/icons-LICENSE. */
object VersoIcons {
    val Back = outline("Back", "M19 12H5m7 7-7-7 7-7")
    val Next = outline("Next", "m9 18 6-6-6-6")
    val Close = outline("Close", "M6 6l12 12M6 18 18 6")
    val Chart = outline("Chart", "M3 3v16a2 2 0 0 0 2 2h16M8 17v-3m5 3V5m5 12V9")
    val Goal = outline("Goal", "M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M8 12l3 3 5-6")
    val More = outline("More", "M5 12h.1M12 12h.1M19 12h.1")
    val Home = outline(
        "House",
        "M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8",
        "M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
    )
    val Library = outline("Library", "m16 6 4 14 M12 6v14 M8 8v12 M4 4v16")
    val Notes = outline(
        "Notebook",
        "M2 6h4 M2 10h4 M2 14h4 M2 18h4 M16 2v20",
        "M6 2h12a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z",
    )

    private fun outline(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 22.dp, 22.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    PathParser().parsePathString(it).toNodes(),
                    stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
}
