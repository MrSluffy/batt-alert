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
package dev.battalert.mrsluffy.feature.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.battalert.mrsluffy.domain.model.BatteryEventType
import dev.battalert.mrsluffy.domain.model.NotificationOutcome
import dev.battalert.mrsluffy.domain.repository.DeliveryState
import dev.battalert.mrsluffy.domain.repository.EventHistoryItem
import dev.battalert.mrsluffy.ui.components.WearStaticCard
import dev.battalert.mrsluffy.ui.components.relativeTime
import dev.battalert.mrsluffy.wearos.R

@Composable
fun WearEventCard(
    item: EventHistoryItem,
    deviceNames: Map<String, String>,
    nowMs: Long,
    modifier: Modifier = Modifier,
    showDeviceName: Boolean = true,
) {
    val e = item.event
    val pct = e.batteryPercentage?.let { stringResource(R.string.battery_percent, it) } ?: "—"
    val (icon, text) = when (e.type) {
        BatteryEventType.CHARGING_STARTED -> Icons.Filled.Power to stringResource(R.string.event_started, pct)

        BatteryEventType.CHARGING_STOPPED -> Icons.Filled.PowerOff to stringResource(R.string.event_stopped, pct)

        BatteryEventType.BATTERY_THRESHOLD_REACHED ->
            Icons.Filled.BatteryChargingFull to
                stringResource(R.string.event_threshold, e.thresholdPercentage?.let { stringResource(R.string.battery_percent, it) } ?: pct)

        BatteryEventType.BATTERY_FULLY_CHARGED -> Icons.Filled.BatteryFull to stringResource(R.string.event_full)
    }
    val unknown = stringResource(dev.battalert.mrsluffy.common.R.string.unknown_device)
    val name = deviceNames[e.sourceDeviceId] ?: unknown
    WearStaticCard(modifier = modifier) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (showDeviceName) "$name · $text" else text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(relativeTime(e.occurredAt, nowMs), deliverySummary(item, deviceNames, unknown)).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun deliverySummary(item: EventHistoryItem, names: Map<String, String>, unknown: String): String? {
    if (item.localOutcome == NotificationOutcome.SHOWN) return stringResource(R.string.delivery_shown_here)
    val alertCopies = item.deliveries.filter { it.notifyRequested }
    val displayed = alertCopies.firstOrNull { it.displayed == true }
    if (displayed != null) {
        val name = names[displayed.destinationDeviceId] ?: unknown
        return if (displayed.isFallback) {
            stringResource(R.string.delivery_fallback, name)
        } else {
            stringResource(R.string.delivery_delivered_to, name)
        }
    }
    val pending = alertCopies.firstOrNull { it.state == DeliveryState.PENDING }
    if (pending != null) return stringResource(R.string.delivery_pending_to, names[pending.destinationDeviceId] ?: "?")
    val failed = alertCopies.firstOrNull { it.state == DeliveryState.FAILED || it.state == DeliveryState.EXPIRED }
    if (failed != null) return stringResource(R.string.delivery_failed_to, names[failed.destinationDeviceId] ?: "?")
    val reason = when (item.localOutcome) {
        NotificationOutcome.SUPPRESSED_EXPIRED -> stringResource(R.string.reason_expired)
        NotificationOutcome.SUPPRESSED_BY_SETTINGS -> stringResource(R.string.reason_settings)
        NotificationOutcome.SUPPRESSED_NO_PERMISSION,
        NotificationOutcome.SUPPRESSED_CHANNEL_DISABLED,
        -> stringResource(R.string.reason_permission)
        else -> null
    }
    return if (reason != null) {
        stringResource(R.string.delivery_suppressed, reason)
    } else {
        stringResource(R.string.delivery_history_only)
    }
}
