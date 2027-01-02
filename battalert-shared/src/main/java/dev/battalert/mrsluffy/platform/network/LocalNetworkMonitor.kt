/*
 * Copyright 2026 John Andrew Camu
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.battalert.mrsluffy.platform.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LanSnapshot(
    /** A Wi-Fi/Ethernet network is connected, or this phone is hosting a hotspot. */
    val available: Boolean,
    /** This phone's private IPv4 addresses on local networks (Wi-Fi client and hotspot). */
    val localAddresses: List<String>,
    /** Increments on every change; used to trigger rediscovery/resync. */
    val generation: Long,
)

/**
 * Tracks local networks without polling (ConnectivityManager callbacks).
 *
 * Important detail: when Wi-Fi has no internet, Android usually keeps mobile data as the default
 * network, so an unbound socket to 192.168.x.x would go out over cellular and fail.
 * [socketFactoryFor] binds to the network whose directly-connected route covers the destination.
 * A phone *hosting* a hotspot has no client Network object for the tether interface; tethering
 * routes live in the local routing table, so the default factory works there.
 */
@Singleton
class LocalNetworkMonitor @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val networks = ConcurrentHashMap<Network, LinkProperties>()
    private val _state = MutableStateFlow(LanSnapshot(available = false, localAddresses = emptyList(), generation = 0))
    val state: StateFlow<LanSnapshot> = _state.asStateFlow()

    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            networks[network] = linkProperties
            refresh()
        }

        override fun onLost(network: Network) {
            networks.remove(network)
            refresh()
        }
    }

    @Synchronized
    fun start() {
        if (registered) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            // Router without internet must still count as a LAN.
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerNetworkCallback(request, callback)
        registered = true
        refresh()
    }

    @Synchronized
    fun stop() {
        if (!registered) return
        runCatching { cm.unregisterNetworkCallback(callback) }
        registered = false
        networks.clear()
    }

    /** Re-read interfaces (hotspot state changes do not produce Network callbacks). */
    fun refresh() {
        val addresses = localIpv4Addresses()
        val previous = _state.value
        _state.value = LanSnapshot(
            available = networks.isNotEmpty() || addresses.isNotEmpty(),
            localAddresses = addresses,
            generation = previous.generation + 1,
        )
    }

    fun socketFactoryFor(destination: InetAddress): SocketFactory {
        val match = networks.entries.firstOrNull { (_, lp) ->
            lp.routes.any { !it.isDefaultRoute && it.matches(destination) }
        }
        return match?.key?.socketFactory ?: SocketFactory.getDefault()
    }

    private fun localIpv4Addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !isCellular(it.name) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }
            .distinct()
    }.getOrDefault(emptyList())

    private fun isCellular(name: String): Boolean = CELLULAR_PREFIXES.any { name.startsWith(it) }

    private companion object {
        val CELLULAR_PREFIXES = listOf("rmnet", "ccmni", "v4-", "clat", "dummy", "tun", "ppp", "pdp", "seth")
    }
}
