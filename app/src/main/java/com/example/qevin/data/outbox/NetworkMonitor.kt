package com.example.qevin.data.outbox

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.example.qevin.core.logging.logSafely
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Tells whether the device has a network connection. */
@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext context: Context
) {

    private val manager = context.getSystemService(ConnectivityManager::class.java)

    private val _isOnline = MutableStateFlow(currentlyOnline())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    init {
        try {
            manager?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities
                    ) {
                        _isOnline.value =
                            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    }

                    override fun onLost(network: Network) {
                        _isOnline.value = currentlyOnline()
                    }
                }
            )
        } catch (exception: SecurityException) {
            // Missing ACCESS_NETWORK_STATE. Assume online and rely on retries.
            logSafely(TAG, "Network state unavailable. Add ACCESS_NETWORK_STATE.", exception)
            _isOnline.value = true
        }
    }

    private fun currentlyOnline(): Boolean =
        try {
            val network = manager?.activeNetwork
            val capabilities = network?.let { manager?.getNetworkCapabilities(it) }
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (exception: SecurityException) {
            true
        }

    private companion object {
        const val TAG = "QEVIN_NETWORK"
    }
}