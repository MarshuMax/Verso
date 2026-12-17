package app.versoreader

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.versoreader.shared.imports.AndroidImporter
import app.versoreader.shared.imports.ImportNotice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidImporterTest {
    @Test
    fun onlyFreshContentUrisStartAnImport() = runBlocking {
        val importer = AndroidImporter(InstrumentationRegistry.getInstrumentation().targetContext)
        fun share(uri: String) = Intent(Intent.ACTION_SEND)
            .setType("application/epub+zip")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))

        importer.onIntent(share("file:///data/data/app.versoreader/files/verso/settings.json"))
        importer.onIntent(
            share("content://example/recent.epub").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY),
        )
        importer.onIntent(share("content://example/book.epub"))

        val batch = withTimeout(5_000) { importer.incoming.first() }
        assertEquals(listOf("book.epub"), batch.map { it.displayName })
    }

    @Test
    fun aShareWithNoContentUriReportsNothingToImport() = runBlocking {
        val importer = AndroidImporter(InstrumentationRegistry.getInstrumentation().targetContext)
        importer.onIntent(
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "https://example.com"),
        )

        val notice = withTimeout(5_000) { importer.notices.first() }
        assertEquals(ImportNotice.NothingShared, notice)
    }
}
