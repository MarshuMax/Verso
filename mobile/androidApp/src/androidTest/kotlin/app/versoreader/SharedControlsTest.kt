package app.versoreader

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.*
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the platform actions available to accessibility services, including modal windows. */
@RunWith(AndroidJUnit4::class)
class SharedControlsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun control(label: String, ready: (AccessibilityNodeInfo) -> Boolean = { true }): AccessibilityNodeInfo {
        fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            node ?: return null
            if (node.text?.toString() == label || node.contentDescription?.toString() == label) {
                var parent: AccessibilityNodeInfo? = node
                while (parent != null) {
                    if ((parent.isClickable || parent.isCheckable) && ready(parent)) return parent
                    parent = parent.parent
                }
            }
            for (index in 0 until node.childCount) find(node.getChild(index))?.let { return it }
            return null
        }

        val deadline = SystemClock.uptimeMillis() + 5000
        do {
            find(instrumentation.uiAutomation.rootInActiveWindow)?.let { return it }
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Control unavailable or in unexpected state: $label")
    }

    private fun click(label: String) {
        assertTrue(label, control(label).performAction(ACTION_CLICK))
    }

    @Suppress("DEPRECATION") // Boolean checked state is also available before API 36.
    @Test
    fun switchAndChoiceExposeStateAndBackKeepsImmediateChanges() {
        ActivityScenario.launch(GalleryActivity::class.java).use {
            click("Show reading statistics")
            control("Show reading statistics") { it.isCheckable && !it.isChecked }
            click("Daily goal")
            control("Off") { it.isChecked }
            click("Time")
            control("Time") { it.isChecked }
            control("Off") { !it.isChecked && it.isClickable }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            control("Daily goal")
            control("Time")
        }
    }

    @Test
    fun renameFocusesTheFieldAndOnlyEnablesSaveForChanges() {
        ActivityScenario.launch(GalleryActivity::class.java).use {
            click("Favorites")
            val field = control("Favorites") { it.isEditable && it.isFocused }
            control("Save") { !it.isEnabled }
            val args = Bundle().apply { putCharSequence(ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Poetry") }
            assertTrue(field.performAction(ACTION_SET_TEXT, args))
            control("Save") { it.isEnabled }
            click("Save")
            control("Poetry")
        }
    }

    @Test
    fun visibleAlternativeToHoldSupportsCancellationAndUndo() {
        ActivityScenario.launch(GalleryActivity::class.java).use {
            val row = control("Favorites")
            assertTrue(row.actionList.any { it.id == ACTION_LONG_CLICK && it.label == "Remove collection" })
            assertTrue(row.performAction(ACTION_LONG_CLICK))
            click("Cancel")
            click("Remove collection")
            click("Remove")
            click("Undo")
            control("Favorites")
        }
    }
}
