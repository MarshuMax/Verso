package app.versoreader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.versoreader.shared.App
import app.versoreader.shared.core.CreateDocument
import app.versoreader.shared.design.InterfaceMode
import app.versoreader.shared.imports.AndroidImporter
import app.versoreader.shared.reader.AndroidReaderDisplay
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        (application as VersoApplication).importer.onPickerResult(uris)
    }
    private val openFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        (application as VersoApplication).importer.onFolderResult(uri)
    }
    private val createDocument = registerForActivityResult(CreateDocument()) { uri ->
        (application as VersoApplication).fileSaver.onResult(uri)
    }
    private var systemReducedMotion by mutableStateOf(false)
    private val readerDisplay by lazy { AndroidReaderDisplay(this) }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(DebugHarness.applyActivityOverrides(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as VersoApplication
        val launch = if (savedInstanceState == null) app.prepareForIntent(intent) else app.prepareForIntent(null)
        if (needsLocaleRecreate(app.displayOverrides.value.localeTag)) {
            recreate()
            return
        }
        app.importer.attachPicker(
            this,
            launch = { openDocuments.launch(AndroidImporter.MIME_TYPES) },
            launchFolder = { openFolder.launch(null) },
        )
        app.fileSaver.attach(this) { request -> createDocument.launch(request) }
        if (savedInstanceState == null && !launch.handled) {
            app.importer.onIntent(intent)
        }
        // Hold the first draw until the app has the saved look and language, so neither flashes a default.
        var ready = false
        setContent {
            val generation by app.coreGeneration.collectAsState()
            val overrides by app.displayOverrides.collectAsState()
            val mode = when (overrides.theme) {
                "dark" -> InterfaceMode.Dark
                "light" -> InterfaceMode.Light
                else -> null
            }
            val reducedMotion = overrides.reducedMotion == true || systemReducedMotion
            key(generation) {
                App(
                    core = app.core,
                    importer = app.importer,
                    sharing = app.sharing,
                    fileSaver = app.fileSaver,
                    imageLoader = app.imageLoader,
                    pageDecoder = app.pageDecoder,
                    linkOpener = app.linkOpener,
                    readerDisplay = readerDisplay,
                    battery = app.battery,
                    mode = mode,
                    reducedMotion = reducedMotion,
                    languagePlatform = app.languagePlatform,
                    appVersion = app.appVersion,
                    rightToLeft = overrides.localeTag?.let(::isRightToLeft),
                    onReady = { ready = true },
                )
            }
        }
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val app = application as VersoApplication
        val launch = app.prepareForIntent(intent)
        if (needsLocaleRecreate(app.displayOverrides.value.localeTag)) {
            recreate()
            return
        }
        app.languagePlatform.refresh()
        if (!launch.handled) {
            app.importer.onIntent(intent)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        (application as VersoApplication).languagePlatform.refresh()
    }

    override fun onStart() {
        super.onStart()
        readerDisplay.setAppForeground(true)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) readerDisplay.setAppForeground(false)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (readerDisplay.handleVolumeKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        (application as VersoApplication).importer.detachPicker(this)
        (application as VersoApplication).fileSaver.detach(this)
        super.onDestroy()
    }

    private fun needsLocaleRecreate(wantedTag: String?): Boolean {
        if (wantedTag.isNullOrBlank()) return false
        val wanted = Locale.forLanguageTag(wantedTag)
        if (wanted.language.isEmpty()) return false
        val current = resources.configuration.locales[0]
        return !current.toLanguageTag().equals(wanted.toLanguageTag(), ignoreCase = true)
    }

    override fun onResume() {
        super.onResume()
        val scale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        systemReducedMotion = scale == 0f
        (application as VersoApplication).languagePlatform.refresh()
    }
}

private fun isRightToLeft(tag: String): Boolean =
    TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(tag)) == View.LAYOUT_DIRECTION_RTL
