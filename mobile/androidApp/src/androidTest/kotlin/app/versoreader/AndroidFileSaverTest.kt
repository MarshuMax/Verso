package app.versoreader

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.versoreader.shared.core.AndroidFileSaver
import app.versoreader.shared.core.SaveResult
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidFileSaverTest {
    @Test
    fun aCancelledPickerSavesNothing() = runBlocking {
        val saver = AndroidFileSaver(InstrumentationRegistry.getInstrumentation().targetContext)
        saver.attach("test") { saver.onResult(null) }
        val result = withTimeout(5_000) { saver.saveText("notes.md", "text/markdown", "text") }
        assertEquals(SaveResult.Cancelled, result)
    }

    @Test
    fun aFileThatCannotBeWrittenReportsAFailure() = runBlocking {
        val saver = AndroidFileSaver(InstrumentationRegistry.getInstrumentation().targetContext)
        saver.attach("test") { saver.onResult(Uri.parse("content://app.versoreader.test.documents/nowhere")) }
        val result = withTimeout(5_000) { saver.saveText("notes.md", "text/markdown", "text") }
        assertEquals(SaveResult.Failed, result)
    }

    @Test
    fun theChosenFileGetsTheText() {
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val saver = AndroidFileSaver(context)
            val file = File(context.cacheDir, "export-test.md")
            file.writeText("old contents")
            saver.attach("test") { saver.onResult(Uri.fromFile(file)) }
            val result = withTimeout(5_000) { saver.saveText("notes.md", "text/markdown", "the text") }
            assertEquals(SaveResult.Saved, result)
            assertEquals("the text", file.readText())
            file.delete()
        }
    }
}