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

import android.annotation.SuppressLint
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.data.remote.protocol.Protocol
import dev.battalert.mrsluffy.domain.model.DeviceIdentifiers
import java.io.IOException
import java.net.Inet4Address
import java.time.Clock
import java.time.Duration
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class DiscoveredEndpoint(val deviceId: String, val host: String, val port: Int, val discoveredAtMs: Long)

interface LocalDeviceDiscovery {
    /** Most recent resolved endpoint per device id (from mDNS TXT record "id"). */
    val endpoints: StateFlow<Map<String, DiscoveredEndpoint>>
    fun advertise(deviceId: String, port: Int)
    fun stopAdvertising()

    /** Runs one bounded discovery window. Concurrent callers wait for the running window. */
    suspend fun discover(window: Duration)
}

/**
 * DNS-SD over mDNS via NsdManager. Advertises only a random service name, the random device UUID,
 * the protocol version and the port: no user-chosen names or hardware details go on the LAN.
 *
 * Discovery is on-demand in bounded windows rather than continuous, because continuous multicast
 * querying costs battery and Wi-Fi chips filter multicast while the screen is off anyway.
 * Endpoints are also learned from every authenticated inbound connection, so delivery keeps
 * working on networks that block multicast once two phones have talked.
 */
@Singleton
class NsdLocalDeviceDiscovery @Inject constructor(@param:ApplicationContext private val context: Context, private val clock: Clock) :
    LocalDeviceDiscovery {

    private val nsd = context.getSystemService(NsdManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()
    private val resolveMutex = Mutex()
    private val discoveryMutex = Mutex()

    private val _endpoints = MutableStateFlow<Map<String, DiscoveredEndpoint>>(emptyMap())
    override val endpoints: StateFlow<Map<String, DiscoveredEndpoint>> = _endpoints.asStateFlow()

    private var registration: NsdManager.RegistrationListener? = null
    private var advertisedPort: Int? = null
    private var selfId: String? = null

    @Synchronized
    override fun advertise(deviceId: String, port: Int) {
        if (registration != null && advertisedPort == port && selfId == deviceId) return
        stopAdvertising()
        selfId = deviceId
        val info = NsdServiceInfo().apply {
            serviceName = "BattAlert-${deviceId.take(8)}"
            serviceType = Protocol.SERVICE_TYPE
            setPort(port)
            setAttribute(TXT_ID, deviceId)
            setAttribute(TXT_VERSION, Protocol.VERSION.toString())
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                Log.i(TAG, "Advertising on port $port")
            }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "Advertise failed: $errorCode")
            }
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        try {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            registration = listener
            advertisedPort = port
        } catch (e: RuntimeException) {
            Log.w(TAG, "Advertise rejected", e)
        }
    }

    @Synchronized
    override fun stopAdvertising() {
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        advertisedPort = null
    }

    @SuppressLint("MissingPermission") // CHANGE_WIFI_MULTICAST_STATE is a normal, install-time permission.
    override suspend fun discover(window: Duration) {
        if (discoveryMutex.isLocked) {
            discoveryMutex.withLock { } // join the running window instead of starting another
            return
        }
        discoveryMutex.withLock {
            // Lifts Wi-Fi multicast filtering only for the window; always released.
            val lock = wifi?.createMulticastLock(TAG)?.apply { setReferenceCounted(false) }
            lock?.acquire()
            try {
                withTimeoutOrNull(window.toMillis()) {
                    services().collect { found -> resolve(found)?.let(::record) }
                }
            } catch (e: IOException) {
                Log.w(TAG, "Discovery failed", e)
            } finally {
                lock?.release()
            }
        }
    }

    private fun record(endpoint: DiscoveredEndpoint) {
        if (endpoint.deviceId == selfId) return
        _endpoints.update { it + (endpoint.deviceId to endpoint) }
    }

    private fun services(): Flow<NsdServiceInfo> = callbackFlow {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close(IOException("Discovery start failed: $errorCode"))
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) {
                trySend(info)
            }
            override fun onServiceLost(info: NsdServiceInfo) = Unit
        }
        nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    /** Pre-34 NsdManager allows a single in-flight resolve, so resolves are serialized. */
    private suspend fun resolve(info: NsdServiceInfo): DiscoveredEndpoint? = resolveMutex.withLock {
        withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) resolveModern(info) else resolveLegacy(info)
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveLegacy(info: NsdServiceInfo): DiscoveredEndpoint? = suspendCancellableCoroutine { cont ->
        nsd.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    if (cont.isActive) cont.resume(null)
                }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (cont.isActive) cont.resume(toEndpoint(serviceInfo, serviceInfo.host?.hostAddress))
                }
            },
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun resolveModern(info: NsdServiceInfo): DiscoveredEndpoint? = suspendCancellableCoroutine { cont ->
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                if (cont.isActive) cont.resume(null)
            }
            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                val host = serviceInfo.hostAddresses.firstOrNull { it is Inet4Address } ?: serviceInfo.hostAddresses.firstOrNull()
                if (cont.isActive) cont.resume(toEndpoint(serviceInfo, host?.hostAddress))
                runCatching { nsd.unregisterServiceInfoCallback(this) }
            }
            override fun onServiceLost() = Unit
            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        try {
            nsd.registerServiceInfoCallback(info, executor, callback)
        } catch (e: IllegalArgumentException) {
            if (cont.isActive) cont.resume(null)
        }
        cont.invokeOnCancellation { runCatching { nsd.unregisterServiceInfoCallback(callback) } }
    }

    private fun toEndpoint(info: NsdServiceInfo, host: String?): DiscoveredEndpoint? {
        val id = info.attributes[TXT_ID]?.decodeToString()?.takeIf(DeviceIdentifiers::isDeviceId) ?: return null
        val version = info.attributes[TXT_VERSION]?.decodeToString()?.toIntOrNull()
        if (version != null && version > Protocol.VERSION + MAX_FORWARD_VERSIONS) return null
        if (host == null || info.port !in 1..65535) return null
        return DiscoveredEndpoint(id, host, info.port, clock.millis())
    }

    private companion object {
        const val TAG = "BattAlertNsd"
        const val TXT_ID = "id"
        const val TXT_VERSION = "v"
        const val RESOLVE_TIMEOUT_MS = 5_000L
        const val MAX_FORWARD_VERSIONS = 10
    }
}
