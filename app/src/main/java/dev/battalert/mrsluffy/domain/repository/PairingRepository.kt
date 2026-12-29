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
package dev.battalert.mrsluffy.domain.repository

import java.time.Instant
import kotlinx.coroutines.flow.SharedFlow

enum class PairingUnavailableReason { PERMISSION_REQUIRED, NO_LOCAL_NETWORK, BACKGROUND_SERVICE_DISABLED, SERVER_NOT_RUNNING }

sealed interface InvitationResult {
    data class Ready(val qrPayload: String, val expiresAt: Instant) : InvitationResult
    data class Unavailable(val reason: PairingUnavailableReason) : InvitationResult
}

enum class PairingFailure {
    INVALID_CODE,
    OWN_CODE,
    EXPIRED,
    PERMISSION_REQUIRED,
    UNREACHABLE,
    REJECTED,
    IDENTITY_MISMATCH,
}

sealed interface PairingResult {
    data class Success(val deviceName: String) : PairingResult
    data class Failure(val reason: PairingFailure) : PairingResult
}

/** Emitted on the inviting phone when another phone completed pairing with it. */
data class PairedEvent(val deviceId: String, val deviceName: String)

interface PairingRepository {
    val pairedEvents: SharedFlow<PairedEvent>
    suspend fun createInvitation(): InvitationResult
    fun cancelInvitation()
    suspend fun acceptInvitation(qrPayload: String): PairingResult
}
