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
package dev.battalert.mrsluffy.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/**
 * How long a screen's state keeps its upstream alive after the last collector stops. Covers
 * configuration changes (rotation) without restarting work, and stops it soon after the user leaves.
 */
const val STOP_TIMEOUT_MILLIS = 5_000L

/** Standard conversion of a screen's upstream flow into UI state (`WhileSubscribed` with [STOP_TIMEOUT_MILLIS]). */
fun <T> Flow<T>.stateInWhileSubscribed(scope: CoroutineScope, initialValue: T): StateFlow<T> =
    stateIn(scope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), initialValue)

/**
 * Emits immediately and then every [periodMillis] for as long as it is collected. Used to re-evaluate
 * time-based UI ("2 min ago", countdowns); collect it with `WhileSubscribed` so it stops off screen.
 */
fun tickerFlow(periodMillis: Long): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(periodMillis)
    }
}
