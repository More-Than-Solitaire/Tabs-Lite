package com.gbros.tabslite.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.NetworkConditions
import com.gbros.tabslite.utilities.TAG
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether the default network is metered, as the system says; watched from when it's made for the app's lifetime */
class AndroidNetworkConditions(context: Context) : NetworkConditions {
    /** As in [unmetered] */
    private val state = MutableStateFlow(false)

    override val unmetered: StateFlow<Boolean> = state

    init {
        val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
        try {
            connectivityManager?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    state.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                }

                override fun onLost(network: Network) {
                    state.value = false
                }
            })
        } catch (ex: RuntimeException) {
            // e.g. too many callbacks registered: then uploads that wait for it never happen
            AppLog.w(TAG, "Couldn't watch whether the network is metered: ${ex.message}", ex)
        }
    }
}
