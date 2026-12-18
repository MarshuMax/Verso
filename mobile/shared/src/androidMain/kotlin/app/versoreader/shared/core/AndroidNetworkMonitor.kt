package app.versoreader.shared.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import uniffi.verso_mobile.NetworkLink

/** Android's default network as the core's [NetworkLink]; reports each change to [onChange]. */
class AndroidNetworkMonitor(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun current(): NetworkLink {
        val manager = manager ?: return NetworkLink.OFF
        val network = manager.activeNetwork ?: return NetworkLink.OFF
        val capabilities = manager.getNetworkCapabilities(network) ?: return NetworkLink.OFF
        return if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            NetworkLink.CONNECTED
        } else {
            NetworkLink.OFF
        }
    }

    /** Starts reporting; [onChange] runs on a system thread. */
    fun start(onChange: (NetworkLink) -> Unit) {
        val manager = manager ?: return
        stop()
        val next = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onChange(current())
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = onChange(current())
            override fun onLost(network: Network) = onChange(current())
        }
        callback = next
        manager.registerDefaultNetworkCallback(next)
    }

    fun stop() {
        val registered = callback ?: return
        callback = null
        try {
            manager?.unregisterNetworkCallback(registered)
        } catch (_: IllegalArgumentException) {
        }
    }
}
