package app.versoreader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/** Android shapes missing scripts with its system fallback fonts in the same layout. */
@Composable
internal actual fun interfaceFont(): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) {
        FontFamily((400..800 step 100).map { weight ->
            Font(
                "DMSans.ttf", assets, weight = FontWeight(weight),
                variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
            )
        })
    }
}
