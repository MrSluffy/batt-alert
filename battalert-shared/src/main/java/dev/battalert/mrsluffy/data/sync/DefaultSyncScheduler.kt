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
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.battalert.mrsluffy.domain.repository.SyncScheduler
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Two delivery paths:
 * 1. Immediate: a conflated signal consumed by the sync loop inside the monitoring service.
 *    A CONFLATED channel (not a SharedFlow) so a request made while a run is in progress is
 *    never lost.
 * 2. Backup: a unique, delayed WorkManager job (KEEP policy, so frequent calls are cheap) that
 *    delivers if the service is not running. If the service already delivered, the job finds
 *    nothing due and finishes immediately.
 */
@Singleton
class DefaultSyncScheduler @Inject constructor(@param:ApplicationContext private val context: Context) : SyncScheduler {
    private val signals = Channel<Unit>(Channel.CONFLATED)

    override fun requestSync() {
        signals.trySend(Unit)
        val request = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setInitialDelay(BACKUP_DELAY_SECONDS, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(OutboxSyncWorker.UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }

    /** Suspends until a sync is requested or [timeoutMs] passes (null = wait indefinitely). */
    suspend fun awaitRequest(timeoutMs: Long?) {
        if (timeoutMs == null) signals.receive() else withTimeoutOrNull(timeoutMs) { signals.receive() }
    }

    private companion object {
        const val BACKUP_DELAY_SECONDS = 60L
    }
}
