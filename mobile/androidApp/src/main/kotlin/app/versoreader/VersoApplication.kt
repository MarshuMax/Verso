package app.versoreader

import android.app.Application
import app.versoreader.shared.core.AndroidVersoCore
import app.versoreader.shared.core.VersoCore

/** Holds the bridge objects in app scope, never in an activity. */
class VersoApplication : Application() {
    lateinit var core: VersoCore
        private set

    override fun onCreate() {
        super.onCreate()
        core = AndroidVersoCore(
            filesDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath,
            assets = assets,
            appVersion = versionName(),
        )
    }

    @Suppress("DEPRECATION")
    private fun versionName(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
}
