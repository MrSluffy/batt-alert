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
package dev.battalert.mrsluffy.feature.pairing

import androidx.lifecycle.SavedStateHandle
import dev.battalert.mrsluffy.domain.model.ConnectionState
import dev.battalert.mrsluffy.domain.repository.ConnectivityRepository
import dev.battalert.mrsluffy.domain.repository.InvitationResult
import dev.battalert.mrsluffy.domain.repository.LanStatus
import dev.battalert.mrsluffy.domain.repository.PairedEvent
import dev.battalert.mrsluffy.domain.repository.PairingFailure
import dev.battalert.mrsluffy.domain.repository.PairingRepository
import dev.battalert.mrsluffy.domain.repository.PairingResult
import dev.battalert.mrsluffy.domain.repository.PeerCheckResult
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = Clock.fixed(Instant.ofEpochSecond(1_000), ZoneOffset.UTC)

    private class FakePairing : PairingRepository {
        val paired = MutableSharedFlow<PairedEvent>(extraBufferCapacity = 1)
        var acceptCalls = 0
        var acceptResult = CompletableDeferred<PairingResult>()
        var cancelled = 0
        override val pairedEvents = paired
        override suspend fun createInvitation() = InvitationResult.Ready("battalert://pair?i=x", Instant.ofEpochSecond(1_300))
        override fun cancelInvitation() {
            cancelled++
        }
        override suspend fun acceptInvitation(qrPayload: String): PairingResult {
            acceptCalls++
            return acceptResult.await()
        }
    }

    private val connectivity = object : ConnectivityRepository {
        override fun observePeerConnections(): Flow<Map<String, ConnectionState>> = emptyFlow()
        override fun observeLanStatus(): Flow<LanStatus> = emptyFlow()
        override fun requestDiscovery() = Unit
        override suspend fun checkPeer(deviceId: String) = PeerCheckResult.REACHABLE
        override suspend fun checkAllPeers(onlyUnconfirmed: Boolean) = emptyMap<String, PeerCheckResult>()
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `opening the screen shows a code and paired event is surfaced`() = runTest(dispatcher) {
        val pairing = FakePairing()
        val vm = PairingViewModel(pairing, connectivity, SavedStateHandle(), clock)
        val job = launch { vm.uiState.collect { } }
        runCurrent()
        assertTrue(vm.uiState.value.show is ShowCodeState.Ready)
        pairing.paired.emit(PairedEvent("id", "Phone C"))
        runCurrent()
        assertEquals("Phone C", vm.uiState.value.pairedWith)
        job.cancel()
    }

    @Test fun `repeated scans while connecting trigger a single pairing attempt`() = runTest(dispatcher) {
        val pairing = FakePairing()
        val vm = PairingViewModel(pairing, connectivity, SavedStateHandle(), clock)
        val job = launch { vm.uiState.collect { } }
        vm.selectTab(PairingTab.SCAN)
        repeat(5) { vm.onCodeScanned("code") }
        runCurrent()
        assertEquals(1, pairing.acceptCalls)
        assertEquals(ScanState.Connecting, vm.uiState.value.scan)
        pairing.acceptResult.complete(PairingResult.Failure(PairingFailure.UNREACHABLE))
        runCurrent()
        assertEquals(ScanState.Failed(PairingFailure.UNREACHABLE), vm.uiState.value.scan)
        assertTrue("scanning cancels our own invitation", pairing.cancelled >= 1)
        job.cancel()
    }
}
