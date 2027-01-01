package com.jhaiian.lucky.torrent

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

internal data class TorrentNetwork(val online: Boolean, val metered: Boolean, val vpn: Network?)

private fun NetworkCapabilities.isUnmetered(): Boolean = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

internal fun watchTorrentNetwork(context: Context): Flow<TorrentNetwork> = callbackFlow {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val handler = Handler(Looper.getMainLooper())
    val carriers = mutableMapOf<Network, Boolean>()
    var active: Pair<Network, NetworkCapabilities>? = null
    var settled = false

    fun publish() {
        val current = active
        if (current == null) {
            trySend(TorrentNetwork(online = false, metered = false, vpn = null))
            return
        }
        val (network, capabilities) = current
        val vpn = network.takeIf { capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
        val unmetered = capabilities.isUnmetered() || vpn != null && carriers.values.any { it }
        trySend(TorrentNetwork(online = true, metered = !unmetered, vpn = vpn))
    }

    val activeCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            active = network to networkCapabilities
            settled = true
            publish()
        }

        override fun onLost(network: Network) {
            active = null
            publish()
        }
    }
    val carrierCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            carriers[network] = networkCapabilities.isUnmetered()
            if (settled) publish()
        }

        override fun onLost(network: Network) {
            carriers.remove(network)
            if (settled) publish()
        }
    }
    val carrierRequest = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
    connectivity.registerNetworkCallback(carrierRequest, carrierCallback, handler)
    connectivity.registerDefaultNetworkCallback(activeCallback, handler)
    if (connectivity.activeNetwork == null) {
        settled = true
        publish()
    }
    awaitClose {
        connectivity.unregisterNetworkCallback(activeCallback)
        connectivity.unregisterNetworkCallback(carrierCallback)
    }
}.conflate().distinctUntilChanged()
