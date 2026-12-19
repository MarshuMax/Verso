package app.versoreader

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import app.versoreader.shared.App
import app.versoreader.shared.core.AppLanguageState
import app.versoreader.shared.core.PhoneSettings
import app.versoreader.shared.core.resolveAppLanguage
import app.versoreader.shared.design.InterfaceMode
import app.versoreader.shared.imports.AndroidImporter
import app.versoreader.shared.reader.AndroidReaderDisplay
import java.util.Locale
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        (application as VersoApplication).importer.onPickerResult(uris)
    }
    private var systemReducedMotion by mutableStateOf(false)
    private var startup by mutableStateOf<Startup?>(null)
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
        app.importer.attachPicker(this) {
            openDocuments.launch(AndroidImporter.MIME_TYPES)
        }
        if (savedInstanceState == null && !launch.handled) {
            app.importer.onIntent(intent)
        }
        // Suspend for the settings and phone language on the core's background
        // dispatcher before setContent, so the first frame has the saved look.
        lifecycleScope.launch {
            val settings = app.core.settings()
            val language = resolveAppLanguage(app.core, app.languagePlatform, settings?.language)
            if (isDestroyed || isFinishing) return@launch
            startup = Startup(app.core.hashCode(), settings, language)
            setContent {
                val generation by app.coreGeneration.collectAsState()
                val overrides by app.displayOverrides.collectAsState()
                val mode = when (overrides.theme) {
                    "dark" -> InterfaceMode.Dark
                    "light" -> InterfaceMode.Light
                    else -> null
                }
                val reducedMotion = overrides.reducedMotion == true || systemReducedMotion
                val initial = startup?.takeIf { it.coreKey == app.core.hashCode() }
                key(generation) {
                    App(
                        core = app.core,
                        importer = app.importer,
                        sharing = app.sharing,
                        imageLoader = app.imageLoader,
                        pageDecoder = app.pageDecoder,
                        linkOpener = app.linkOpener,
                        readerDisplay = readerDisplay,
                        battery = app.battery,
                        mode = mode,
                        reducedMotion = reducedMotion,
                        languagePlatform = app.languagePlatform,
                        initialSettings = initial?.settings,
                        initialLanguage = initial?.language,
                        appVersion = app.appVersion,
                    )
                }
            }
        }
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

    override fun onDestroy() {
        (application as VersoApplication).importer.detachPicker(this)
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

private data class Startup(
    val coreKey: Int,
    val settings: PhoneSettings?,
    val language: AppLanguageState?,
)
