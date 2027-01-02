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
package dev.battalert.mrsluffy.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dev.battalert.mrsluffy.data.network.DefaultConnectivityRepository
import dev.battalert.mrsluffy.data.network.LanNode
import dev.battalert.mrsluffy.data.pairing.PairingCoordinator
import dev.battalert.mrsluffy.data.remote.IncomingMessageHandler
import dev.battalert.mrsluffy.data.remote.LocalEventTransport
import dev.battalert.mrsluffy.data.sync.PeerMessageHandler
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.PairingRepository
import dev.battalert.mrsluffy.platform.network.LocalDeviceDiscovery
import dev.battalert.mrsluffy.platform.network.NsdLocalDeviceDiscovery
import dev.battalert.mrsluffy.platform.network.TlsTcpTransport
import dev.battalert.mrsluffy.service.LocalNetworkHost

@Module
@InstallIn(SingletonComponent::class)
abstract class NetworkModule {
    @Binds abstract fun bindTransport(impl: TlsTcpTransport): LocalEventTransport

    @Binds abstract fun bindIncomingHandler(impl: PeerMessageHandler): IncomingMessageHandler

    @Binds abstract fun bindDiscovery(impl: NsdLocalDeviceDiscovery): LocalDeviceDiscovery

    @Binds abstract fun bindPairing(impl: PairingCoordinator): PairingRepository

    @Binds abstract fun bindConnectivity(impl: DefaultConnectivityRepository): ConnectivityRepository

    @Binds @IntoSet
    abstract fun bindLanNode(impl: LanNode): LocalNetworkHost
}
