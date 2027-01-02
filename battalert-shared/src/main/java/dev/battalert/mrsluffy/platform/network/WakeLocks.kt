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
import android.os.PowerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Short, always-timed partial wake locks around a single network exchange, so the CPU does not
 * suspend halfway through delivering or receiving an alert. Never held indefinitely.
 */
@Singleton
class WakeLocks @Inject constructor(@ApplicationContext context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)

    suspend fun <T> withShortWakeLock(tag: String, block: suspend () -> T): T {
        val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BattAlert:$tag").apply { setReferenceCounted(false) }
        lock.acquire(MAX_HOLD_MS)
        try {
            return block()
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private companion object {
        const val MAX_HOLD_MS = 20_000L
    }
}
