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

/**
 * Hybrid logical clock for last-writer-wins replication of small settings between phones whose
 * wall clocks may disagree. Versions encode (milliseconds << 8 | counter) so they stay roughly
 * time-ordered but always move forward past anything already observed.
 */
class HybridClock(private val wallMillis: () -> Long) {
    private var last: Long = 0

    @Synchronized
    fun next(): Long {
        val physical = wallMillis() shl COUNTER_BITS
        last = if (physical > last) physical else last + 1
        return last
    }

    /** Merge a version received from a peer so later local writes win over it. */
    @Synchronized
    fun observe(remote: Long) {
        if (remote > last) last = remote
    }

    companion object {
        private const val COUNTER_BITS = 8

        /**
         * Deterministic LWW comparison. Ties (same version from two devices) are broken by
         * device id so every phone converges to the same winner.
         */
        fun wins(candidateVersion: Long, candidateWriter: String, currentVersion: Long, currentWriter: String): Boolean =
            candidateVersion > currentVersion ||
                (candidateVersion == currentVersion && candidateWriter > currentWriter)
    }
}
