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
package dev.battalert.mrsluffy.domain.charging

import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.BatteryState
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import java.time.Duration
import java.time.Instant
import kotlinx.serialization.Serializable

/** Persisted tracker memory. Survives process death so sessions and dedup state are not lost. */
@Serializable
data class TrackerState(
    val sessionId: String? = null,
    val pluggedIn: Boolean = false,
    val lastPercentage: Int? = null,
    val lastTimestampMs: Long? = null,
    val notifiedThresholds: Set<Int> = emptySet(),
    val unpluggedAtMs: Long? = null,
)

/** An event the tracker decided to emit. Ids/timestamps are attached by the caller. */
data class DetectedEvent(
    val type: BatteryEventType,
    val sessionId: String,
    val percentage: Int?,
    val status: ChargingStatus,
    val threshold: Int?,
    val occurredAt: Instant,
)

data class TrackerResult(val state: TrackerState, val events: List<DetectedEvent>)

/**
 * Pure state machine that turns a stream of battery snapshots into charging events.
 *
 * Guarantees:
 * - Out-of-order or older snapshots are ignored.
 * - CHARGING_STARTED fires once per session. A reconnect within [reconnectGrace] resumes the
 *   previous session (loose cable, wireless pad misalignment) instead of starting a new one.
 * - Each threshold fires at most once per session. Jumps past several thresholds emit one
 *   event for the highest one and mark all lower ones as done.
 * - A new session clears threshold state.
 */
class ChargingSessionTracker(private val newSessionId: () -> String, private val reconnectGrace: Duration = Duration.ofSeconds(90)) {

    fun process(previous: TrackerState, input: BatteryState, thresholds: Set<Int>): TrackerResult {
        val ts = input.timestamp
        val lastTs = previous.lastTimestampMs
        if (lastTs != null && ts.toEpochMilli() < lastTs) return TrackerResult(previous, emptyList())

        val pluggedNow = input.isPluggedIn ?: previous.pluggedIn
        val events = mutableListOf<DetectedEvent>()
        var state = previous

        if (!previous.pluggedIn && pluggedNow) {
            val unpluggedAt = previous.unpluggedAtMs
            val resume = previous.sessionId != null && unpluggedAt != null &&
                Duration.ofMillis(ts.toEpochMilli() - unpluggedAt) <= reconnectGrace
            state = if (resume) {
                state.copy(pluggedIn = true, unpluggedAtMs = null)
            } else {
                val session = newSessionId()
                events += DetectedEvent(
                    BatteryEventType.CHARGING_STARTED,
                    session,
                    input.percentage,
                    input.status,
                    null,
                    ts,
                )
                state.copy(sessionId = session, pluggedIn = true, notifiedThresholds = emptySet(), unpluggedAtMs = null)
            }
        } else if (previous.pluggedIn && !pluggedNow) {
            val session = previous.sessionId ?: newSessionId()
            events += DetectedEvent(
                BatteryEventType.CHARGING_STOPPED,
                session,
                input.percentage,
                input.status,
                null,
                ts,
            )
            state = state.copy(sessionId = session, pluggedIn = false, unpluggedAtMs = ts.toEpochMilli())
        }

        if (pluggedNow) {
            val session = state.sessionId ?: newSessionId().also { state = state.copy(sessionId = it) }
            val effective = effectivePercentage(input)
            if (effective != null) {
                val crossed = thresholds.filter { effective >= it && it !in state.notifiedThresholds }
                val highest = crossed.maxOrNull()
                if (highest != null) {
                    events += DetectedEvent(
                        type = if (highest >= 100) BatteryEventType.BATTERY_FULLY_CHARGED else BatteryEventType.BATTERY_THRESHOLD_REACHED,
                        sessionId = session,
                        percentage = input.percentage,
                        status = input.status,
                        threshold = highest,
                        occurredAt = ts,
                    )
                    state = state.copy(notifiedThresholds = state.notifiedThresholds + crossed)
                }
            }
        }

        state = state.copy(
            lastPercentage = input.percentage ?: previous.lastPercentage,
            lastTimestampMs = ts.toEpochMilli(),
        )
        return TrackerResult(state, events)
    }

    /** Some devices report FULL at 99%; treat FULL as 100 so a 100% threshold still fires. */
    private fun effectivePercentage(input: BatteryState): Int? = if (input.status == ChargingStatus.FULL) 100 else input.percentage
}
