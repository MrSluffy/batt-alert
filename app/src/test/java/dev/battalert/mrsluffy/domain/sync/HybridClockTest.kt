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

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridClockTest {
    @Test fun `versions are monotonic even if wall clock goes backwards`() {
        var wall = 1_000L
        val clock = HybridClock { wall }
        val a = clock.next()
        wall = 500
        val b = clock.next()
        assertTrue(b > a)
    }

    @Test fun `observing a remote future version makes next local write win`() {
        val clock = HybridClock { 1_000L }
        val remote = (5_000L shl 8)
        clock.observe(remote)
        assertTrue(clock.next() > remote)
    }

    @Test fun `ties are broken by writer id deterministically`() {
        assertTrue(HybridClock.wins(10, "b", 10, "a"))
        assertFalse(HybridClock.wins(10, "a", 10, "b"))
        assertFalse(HybridClock.wins(9, "z", 10, "a"))
    }
}
