package app.versoreader

import android.app.Application
import app.versoreader.shared.core.AndroidVersoCore
import app.versoreader.shared.core.VersoCore
import app.versoreader.shared.imports.AndroidImporter

/** Holds the bridge objects in app scope, never in an activity. */
class VersoApplication : Application() {
    lateinit var core: VersoCore
        private set
    lateinit var importer: AndroidImporter
        private set

    override fun onCreate() {
        super.onCreate()
        importer = AndroidImporter(this)
        core = AndroidVersoCore(
            filesDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath,
            assets = assets,
            engineMarker = engineMarker(),
        )
    }

    /** Version name plus install time, so a reinstalled dev build re-extracts. */
    private fun engineMarker(): String {
        @Suppress("DEPRECATION")
        val info = packageManager.getPackageInfo(packageName, 0)
        return "${info.versionName ?: "0"}:${info.lastUpdateTime}"
    }
}
