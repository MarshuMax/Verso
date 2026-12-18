package app.versoreader

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.versoreader.shared.core.AndroidBatteryMonitor
import app.versoreader.shared.core.AndroidNetworkMonitor
import app.versoreader.shared.core.AndroidSharing
import app.versoreader.shared.core.BatteryMonitor
import app.versoreader.shared.core.AndroidVersoCore
import app.versoreader.shared.core.Sharing
import app.versoreader.shared.core.VersoCore
import app.versoreader.shared.covers.CoverLoader
import app.versoreader.shared.covers.versoImageLoader
import app.versoreader.shared.imports.AndroidImporter
import app.versoreader.shared.reader.AndroidLinkOpener
import app.versoreader.shared.reader.AndroidPageDecoder
import app.versoreader.shared.reader.LinkOpener
import app.versoreader.shared.reader.PageDecoder
import coil3.ImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the bridge objects in app scope, never in an activity. */
class VersoApplication : Application() {
    lateinit var core: VersoCore
        private set
    lateinit var importer: AndroidImporter
        private set
    lateinit var sharing: Sharing
        private set
    lateinit var coverLoader: CoverLoader
        private set
    lateinit var imageLoader: ImageLoader
        private set
    lateinit var pageDecoder: PageDecoder
        private set
    lateinit var linkOpener: LinkOpener
        private set
    lateinit var battery: BatteryMonitor
        private set
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        importer = AndroidImporter(this)
        sharing = AndroidSharing(this)
        battery = AndroidBatteryMonitor(this)
        core = AndroidVersoCore(
            filesDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath,
            assets = assets,
            engineMarker = engineMarker(),
            network = AndroidNetworkMonitor(this),
        )
        coverLoader = CoverLoader(core)
        imageLoader = versoImageLoader(this, coverLoader)
        pageDecoder = AndroidPageDecoder(this)
        linkOpener = AndroidLinkOpener(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                core.reader.value?.foreground()
            }

            override fun onStop(owner: LifecycleOwner) {
                val session = core.reader.value ?: return
                appScope.launch { session.background() }
            }
        })
    }

    /** Version name plus install time, so a reinstalled dev build re-extracts. */
    private fun engineMarker(): String {
        @Suppress("DEPRECATION")
        val info = packageManager.getPackageInfo(packageName, 0)
        return "${info.versionName ?: "0"}:${info.lastUpdateTime}"
    }
}
