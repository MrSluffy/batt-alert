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
package dev.battalert.mrsluffy.data.network

import dev.battalert.mrsluffy.data.local.db.DeviceEntity
import dev.battalert.mrsluffy.data.remote.Endpoint
import dev.battalert.mrsluffy.platform.network.LocalDeviceDiscovery
import javax.inject.Inject

/** Candidate addresses for a peer, freshest first: a current mDNS sighting, then the last one that worked. */
class EndpointResolver @Inject constructor(private val discovery: LocalDeviceDiscovery) {
    fun candidates(device: DeviceEntity): List<Endpoint> = buildList {
        discovery.endpoints.value[device.id]?.let { add(Endpoint(it.host, it.port)) }
        val host = device.lastHost
        val port = device.lastPort
        if (host != null && port != null) add(Endpoint(host, port))
    }.distinct()
}
