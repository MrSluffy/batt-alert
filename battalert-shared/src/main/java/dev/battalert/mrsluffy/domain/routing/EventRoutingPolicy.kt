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
package dev.battalert.mrsluffy.domain.routing

/** One outbound copy of an event. [notify] = destination should alert; otherwise history only. */
data class Delivery(val destinationDeviceId: String, val notify: Boolean)

data class RoutePlan(val notifyLocally: Boolean, val deliveries: List<Delivery>)

/**
 * Decides who alerts for an event produced on [selfId].
 *
 * - Every paired peer receives every event so dashboards/history stay consistent.
 * - Only the active device alerts. If it is this device, we alert locally.
 * - If no valid active device is known, everyone alerts: an important event is never dropped
 *   because of a missing or stale selection.
 *
 * Fallback after a failed/undisplayed delivery is time-based and handled by [FallbackPolicy].
 */
object EventRoutingPolicy {
    fun route(selfId: String, activeDeviceId: String?, peerIds: Collection<String>): RoutePlan {
        val known = activeDeviceId != null && (activeDeviceId == selfId || activeDeviceId in peerIds)
        return if (!known) {
            RoutePlan(notifyLocally = true, deliveries = peerIds.map { Delivery(it, notify = true) })
        } else {
            RoutePlan(
                notifyLocally = activeDeviceId == selfId,
                deliveries = peerIds.map { Delivery(it, notify = it == activeDeviceId) },
            )
        }
    }
}

/**
 * When an alert to the active device has not been confirmed as displayed after the fallback delay,
 * decide which other devices should alert instead. The source device is excluded (the user is
 * not holding the phone that is charging) unless it is the only option.
 */
object FallbackPolicy {
    fun fallbackTargets(
        sourceDeviceId: String,
        failedDestinationId: String,
        peerIds: Collection<String>,
        onlinePeerIds: Set<String>,
    ): List<String> {
        val others = peerIds.filter { it != failedDestinationId && it != sourceDeviceId }
        val online = others.filter { it in onlinePeerIds }
        // Prefer devices that are reachable now; if none are, queue for all so whichever comes back first alerts.
        return online.ifEmpty { others }
    }
}
