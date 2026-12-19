package app.versoreader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.versoreader.shared.design.InterfaceMode
import app.versoreader.shared.design.Layout
import app.versoreader.shared.design.Palette
import app.versoreader.shared.design.VersoIcons
import app.versoreader.shared.design.VersoTheme

/** adb shell am start -n app.versoreader/.GalleryActivity */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val reading = remember { FontFamily(Font("engine/fonts/Lora-Regular.ttf", assets)) }
            VersoTheme {
                Surface(Modifier.fillMaxSize()) {
                    Gallery(reading)
                }
            }
        }
    }
}

@Composable
private fun Gallery(reading: FontFamily) {
    BoxWithConstraints(Modifier.safeDrawingPadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Layout.gutter(maxWidth)),
            verticalArrangement = Arrangement.spacedBy(Layout.gap),
        ) {
            val modes = listOf(InterfaceMode.Light, InterfaceMode.Dark, InterfaceMode.Black, InterfaceMode.System)
            for (palette in Palette.entries) {
                for (mode in modes) {
                    VersoTheme(palette, mode) { Specimen(palette, mode, reading) }
                }
            }
        }
    }
}

@Composable
private fun Specimen(palette: Palette, mode: InterfaceMode, reading: FontFamily) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(shape = Layout.hero, shadowElevation = Layout.coverElevation) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Verso", style = type.displaySmall, color = colors.primary)
            Text(palette.name, style = type.headlineSmall)
            Text(mode.name, color = colors.onSurfaceVariant, style = type.labelMedium)
            val swatchWidth = 48.dp * LocalDensity.current.fontScale
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, color) in listOf(
                    "base" to colors.surface, "ink" to colors.onSurface, "accent" to colors.primary,
                    "dye" to colors.primaryContainer, "shade" to colors.onSurfaceVariant,
                )) {
                    Column(Modifier.weight(1f).widthIn(min = swatchWidth)) {
                        val shape = MaterialTheme.shapes.small
                        Box(Modifier.fillMaxWidth().height(50.dp).background(color, shape).border(1.dp, colors.outlineVariant, shape))
                        Spacer(Modifier.height(6.dp))
                        Text(name, style = type.labelSmall)
                    }
                }
            }
            Text(
                "We had come down to the shore early that morning.",
                fontFamily = reading, fontWeight = FontWeight.Normal, fontSize = 18.sp, lineHeight = 30.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Layout.gap)) {
                for (icon in listOf(VersoIcons.Home, VersoIcons.Library, VersoIcons.Notes)) {
                    Icon(icon, icon.name, tint = colors.primary)
                }
            }
            Text("Съешь ещё этих мягких французских булок", style = type.bodyMedium)
            Text("قِرَاءَةُ الْكُتُبِ بِاللُّغَةِ الْعَرَبِيَّةِ", style = type.bodyMedium)
        }
    }
}
