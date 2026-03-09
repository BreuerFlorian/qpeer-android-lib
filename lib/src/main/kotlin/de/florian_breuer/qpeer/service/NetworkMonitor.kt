package de.florian_breuer.qpeer.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import de.florian_breuer.qpeer.util.Logger

/**
 * Monitors network connectivity changes and triggers callbacks.
 * Used by [QPeerService] to reconnect when network becomes available.
 */
internal class NetworkMonitor(
    private val context: Context,
    private val onConnectivityChanged: (available: Boolean) -> Unit,
) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            Logger.d("Network available")
            onConnectivityChanged(true)
        }

        override fun onLost(network: Network) {
            Logger.d("Network lost")
            onConnectivityChanged(false)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (hasInternet) {
                onConnectivityChanged(true)
            }
        }
    }

    fun register() {
        if (registered) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        connectivityManager.registerNetworkCallback(request, callback)
        registered = true
    }

    fun unregister() {
        if (!registered) return
        try {
            connectivityManager.unregisterNetworkCallback(callback)
        } catch (e: Exception) {
            Logger.w("Failed to unregister network callback", e)
        }
        registered = false
    }
}
