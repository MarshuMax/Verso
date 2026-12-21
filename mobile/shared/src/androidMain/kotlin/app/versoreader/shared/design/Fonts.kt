package app.versoreader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/** Lora from the engine assets, the reader's default book typeface. */
@Composable
internal actual fun readingFont(): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) {
        FontFamily(
            Font("engine/fonts/Lora-Regular.ttf", assets),
            Font("engine/fonts/Lora-Bold.ttf", assets, weight = FontWeight.Bold),
            Font("engine/fonts/Lora-Italic.ttf", assets, style = FontStyle.Italic),
        )
    }
}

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
