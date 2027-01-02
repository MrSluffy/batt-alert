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
package dev.battalert.mrsluffy.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import dev.battalert.mrsluffy.domain.model.ChargingStatus
import dev.battalert.mrsluffy.domain.model.ConnectionState
import dev.battalert.mrsluffy.domain.model.DeviceBattery
import dev.battalert.mrsluffy.wearos.R
import java.time.Instant

@Composable
fun CenteredProgress(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun relativeTime(instant: Instant, nowMs: Long): String {
    val ms = instant.toEpochMilli()
    val minuteBucket = nowMs / 60_000L
    return if (nowMs - ms < 60_000L) {
        stringResource(R.string.just_now)
    } else {
        remember(ms, minuteBucket) {
            DateUtils.getRelativeTimeSpanString(
                ms,
                nowMs,
                DateUtils.MINUTE_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_ALL,
            ).toString()
        }
    }
}

/** Lightweight non-interactive card container without clickable/ripple/semantics overhead. */
@Composable
fun WearStaticCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        content = content,
    )
}

@Composable
fun connectionLabel(state: ConnectionState?): String? = when (state) {
    ConnectionState.CONNECTED -> stringResource(R.string.conn_connected)
    ConnectionState.CONNECTING -> stringResource(R.string.conn_connecting)
    ConnectionState.DISCONNECTED -> stringResource(R.string.conn_disconnected)
    ConnectionState.OFFLINE -> stringResource(R.string.conn_offline)
    ConnectionState.PERMISSION_REQUIRED -> stringResource(R.string.conn_permission)
    null -> null
}

@Composable
fun connectionColor(state: ConnectionState?) = when (state) {
    ConnectionState.CONNECTED -> MaterialTheme.colorScheme.primary
    ConnectionState.CONNECTING -> MaterialTheme.colorScheme.secondary
    ConnectionState.DISCONNECTED,
    ConnectionState.OFFLINE,
    ConnectionState.PERMISSION_REQUIRED,
    -> MaterialTheme.colorScheme.error
    null -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun chargingLabel(battery: DeviceBattery?): String = when {
    battery == null -> stringResource(R.string.battery_unknown)
    battery.pluggedIn && battery.status == ChargingStatus.NOT_CHARGING -> stringResource(R.string.plugged_not_charging)
    battery.pluggedIn -> stringResource(R.string.charging)
    else -> stringResource(R.string.not_charging)
}

@Composable
fun WearEmptyText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
