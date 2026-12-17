package app.versoreader

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Starts the app on the emulator and checks it came to the foreground. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @Test
    fun starts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }
}
