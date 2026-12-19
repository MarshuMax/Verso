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
    val Search = outline("Search", "m21 21-4.34-4.34", "M19 11a8 8 0 1 1-16 0 8 8 0 1 1 16 0")
    val Close = outline("Close", "M6 6l12 12M6 18 18 6")
    val Chart = outline("Chart", "M3 3v16a2 2 0 0 0 2 2h16M8 17v-3m5 3V5m5 12V9")
    val Goal = outline("Goal", "M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M8 12l3 3 5-6")
    val Check = outline("Check", "M20 6 9 17l-5-5")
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
    val BookOpen = outline(
        "BookOpen",
        "M12 5v16",
        "M20.001 19A2 2 0 0 0 22 17V5a2 2 0 0 0-1.999-2L16 3.002A5 5 0 0 0 12 5a5 5 0 0 0-4-2H4a2 2 0 0 0-2 2v12a2 2 0 0 0 1.999 2H8a5 5 0 0 1 4 2 5 5 0 0 1 4-2z",
    )
    val Typeface = outline(
        "Type",
        "M12 4v16",
        "M4 7V5a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v2",
        "M9 20h6",
    )
    val BookText = outline(
        "BookText",
        "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H19a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H6.5a1 1 0 0 1 0-5H20",
        "M8 11h8",
        "M8 7h6",
    )
    val BookA = outline(
        "BookA",
        "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H19a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H6.5a1 1 0 0 1 0-5H20",
        "m8 13 4-7 4 7",
        "M9.1 11h5.7",
    )
    val Minus = outline("Minus", "M5 12h14")
    val Plus = outline("Plus", "M5 12h14", "M12 5v14")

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
