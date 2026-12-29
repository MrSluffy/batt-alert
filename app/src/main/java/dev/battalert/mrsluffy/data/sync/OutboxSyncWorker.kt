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
package dev.battalert.mrsluffy.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.battalert.mrsluffy.domain.sync.RetryPolicy
import java.time.Duration
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Deferred delivery when the monitoring service is not running (disabled, killed, or the
 * process was started only by a power broadcast). Not used for battery detection.
 *
 * No network constraint on purpose: WorkManager's CONNECTED constraint can be unmet on a Wi-Fi
 * network without internet, which is exactly BattAlert's main use case.
 */
@HiltWorker
class OutboxSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val processor: OutboxProcessor,
    private val discovery: dev.battalert.mrsluffy.platform.network.LocalDeviceDiscovery,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        var result = processor.runOnce()
        if (result.needsDiscovery) {
            withTimeoutOrNull(DISCOVERY_WINDOW.toMillis() + 2_000) { discovery.discover(DISCOVERY_WINDOW) }
            result = processor.runOnce()
        }
        return when {
            result.nextAttemptAtMs == null -> Result.success()

            runAttemptCount + 1 >= RetryPolicy.MAX_ATTEMPTS -> Result.success()

            // rows keep their own state; stop rescheduling
            else -> Result.retry()
        }
    }

    companion object {
        const val UNIQUE_NAME = "battalert-outbox-sync"
        val DISCOVERY_WINDOW: Duration = Duration.ofSeconds(12)
    }
}
