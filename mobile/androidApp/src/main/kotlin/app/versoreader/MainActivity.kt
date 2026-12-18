package app.versoreader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import app.versoreader.shared.App
import app.versoreader.shared.imports.AndroidImporter
import app.versoreader.shared.reader.AndroidReaderDisplay

class MainActivity : ComponentActivity() {
    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        (application as VersoApplication).importer.onPickerResult(uris)
    }
    private val readerDisplay by lazy { AndroidReaderDisplay(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as VersoApplication
        app.importer.attachPicker(this) {
            openDocuments.launch(AndroidImporter.MIME_TYPES)
        }
        if (savedInstanceState == null) {
            app.importer.onIntent(intent)
        }
        setContent { App(app.core, app.importer, app.sharing, app.imageLoader, app.pageDecoder, app.linkOpener, readerDisplay, app.battery) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as VersoApplication).importer.onIntent(intent)
    }

    override fun onDestroy() {
        (application as VersoApplication).importer.detachPicker(this)
        super.onDestroy()
    }
}
