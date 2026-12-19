package app.versoreader.shared.reader

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.versoreader.shared.core.ReaderScreen

// The scrims enableEdgeToEdge uses.
private val LIGHT_SCRIM = Color.argb(0xe6, 0xff, 0xff, 0xff)
private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/** The composition-side reader platform pieces; holds the activity it is shown in. */
class AndroidReaderDisplay(private val activity: Activity) : ReaderDisplay {
    @Composable
    override fun viewport(): ReaderViewport {
        val configuration = LocalConfiguration.current
        return remember(configuration) { computeViewport() }
    }

    private fun computeViewport(): ReaderViewport {
        val dpi = activity.resources.configuration.densityDpi
        val wm = activity.windowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val bounds = metrics.bounds
            val cutout = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout())
            return ReaderViewport(
                screen = ReaderScreen(
                    width = (bounds.width() - cutout.left - cutout.right).coerceAtLeast(1),
                    height = (bounds.height() - cutout.top - cutout.bottom).coerceAtLeast(1),
                    dpi = dpi,
                ),
                left = cutout.left,
                top = cutout.top,
                right = cutout.right,
                bottom = cutout.bottom,
            )
        }
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        var left = 0
        var top = 0
        var right = 0
        var bottom = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val cutout = activity.window.decorView.rootWindowInsets?.displayCutout
            if (cutout != null) {
                left = cutout.safeInsetLeft
                top = cutout.safeInsetTop
                right = cutout.safeInsetRight
                bottom = cutout.safeInsetBottom
            }
        }
        return ReaderViewport(
            screen = ReaderScreen(
                width = (dm.widthPixels - left - right).coerceAtLeast(1),
                height = (dm.heightPixels - top - bottom).coerceAtLeast(1),
                dpi = dpi,
            ),
            left = left,
            top = top,
            right = right,
            bottom = bottom,
        )
    }

    @Composable
    override fun immersive(active: Boolean) {
        val view = LocalView.current
        DisposableEffect(active, view) {
            val window = activity.window
            val controller = WindowCompat.getInsetsController(window, view)
            if (active) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                if (active) controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    @Composable
    override fun systemBarAppearance(lightBackground: Boolean) {
        val view = LocalView.current
        SideEffect {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = lightBackground
            controller.isAppearanceLightNavigationBars = lightBackground
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                // Older phones draw a fixed scrim behind the buttons, which otherwise follows the phone's mode.
                @Suppress("DEPRECATION")
                activity.window.navigationBarColor = if (lightBackground) LIGHT_SCRIM else DARK_SCRIM
            }
        }
    }

    @Composable
    override fun excludeSystemGestures(rects: List<ReaderGestureRect>) {
        val view = LocalView.current
        SideEffect {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                view.systemGestureExclusionRects = rects.map { Rect(it.left, it.top, it.right, it.bottom) }
            }
        }
    }
}
