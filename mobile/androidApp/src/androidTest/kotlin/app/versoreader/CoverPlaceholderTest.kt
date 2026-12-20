package app.versoreader

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.versoreader.shared.core.Strings
import app.versoreader.shared.covers.BookCover
import app.versoreader.shared.design.VersoTheme
import app.versoreader.shared.i18n.LocalStrings
import coil3.ImageLoader
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A missing cover key or a cover that can't load keeps the shared placeholder. */
@RunWith(AndroidJUnit4::class)
class CoverPlaceholderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun missingAndBrokenCoversShowThePlaceholderInitial() {
        val strings = object : Strings {
            override val code = "en"
            override val name = "English"
            override fun t(id: String): String = id
            override fun fmt(id: String, args: Map<String, String>): String =
                if (id == "book-cover") "Cover of ${args["title"]}" else id
            override fun count(id: String, count: Long): String = id
        }
        var loader: ImageLoader? = null
        ActivityScenario.launch(GalleryActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val imageLoader = ImageLoader.Builder(activity).build()
                loader = imageLoader
                activity.setContent {
                    CompositionLocalProvider(LocalStrings provides strings) {
                        VersoTheme {
                            Column {
                                BookCover(
                                    coverKey = null,
                                    title = "Dune",
                                    imageLoader = imageLoader,
                                    modifier = Modifier.width(90.dp).height(135.dp),
                                )
                                BookCover(
                                    coverKey = "broken-cover",
                                    title = "Emma",
                                    imageLoader = imageLoader,
                                    modifier = Modifier.width(90.dp).height(135.dp),
                                )
                            }
                        }
                    }
                }
            }
            awaitNode { it.contentDescription?.toString() == "Cover of Dune" }
            awaitNode { it.contentDescription?.toString() == "Cover of Emma" }
            awaitNode { it.text?.toString() == "D" }
            awaitNode { it.text?.toString() == "E" }
        }
        loader?.shutdown()
    }

    private fun awaitNode(timeoutMs: Long = 15_000, match: (AccessibilityNodeInfo) -> Boolean) {
        fun walk(node: AccessibilityNodeInfo?): Boolean {
            node ?: return false
            if (match(node)) return true
            for (index in 0 until node.childCount) if (walk(node.getChild(index))) return true
            return false
        }
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        do {
            if (walk(instrumentation.uiAutomation.rootInActiveWindow)) return
            SystemClock.sleep(100)
        } while (SystemClock.uptimeMillis() < deadline)
        assertTrue("placeholder node present", false)
    }
}
