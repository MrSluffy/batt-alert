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
package dev.battalert.mrsluffy.domain.sync

import kotlin.math.min
import kotlin.random.Random

/**
 * Bounded exponential backoff with jitter: 5 s, 10 s, 20 s ... capped at 15 min, at most
 * [MAX_ATTEMPTS] attempts. Jitter keeps three phones from retrying in lockstep after a router
 * restart. Connectivity changes and inbound contact reset the backoff (see OutboxDao).
 */
object RetryPolicy {
    const val MAX_ATTEMPTS = 40
    private const val BASE_MS = 5_000L
    private const val CAP_MS = 15 * 60_000L

    fun delayMs(attempt: Int, random: Random = Random.Default): Long {
        val exp = BASE_MS shl (attempt - 1).coerceIn(0, 20)
        val capped = min(exp, CAP_MS)
        val jitter = (capped * 0.2 * (random.nextDouble() * 2 - 1)).toLong()
        return (capped + jitter).coerceAtLeast(1_000)
    }

    fun exhausted(attempts: Int) = attempts >= MAX_ATTEMPTS
}
