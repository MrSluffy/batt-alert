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

import kotlin.random.Random
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {
    @Test fun `delays grow and stay within cap plus jitter`() {
        val r = Random(1)
        val first = RetryPolicy.delayMs(1, r)
        val fifth = RetryPolicy.delayMs(5, r)
        assertTrue(first in 4_000..6_000)
        assertTrue(fifth > first)
        repeat(50) { assertTrue(RetryPolicy.delayMs(30, r) <= 15 * 60_000 * 1.2) }
    }

    @Test fun `retries are bounded`() {
        assertFalse(RetryPolicy.exhausted(1))
        assertTrue(RetryPolicy.exhausted(RetryPolicy.MAX_ATTEMPTS))
    }
}
