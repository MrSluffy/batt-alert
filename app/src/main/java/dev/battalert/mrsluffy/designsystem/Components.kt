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
package dev.battalert.mrsluffy.designsystem

import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.domain.model.ConnectionState
import java.time.Instant

object BatteryColors {
    val Low = Color(0xFFD93F3F)
    val Medium = Color(0xFFE5A100)
    val Good = Color(0xFF2E9E6A)
}

fun batteryColor(percentage: Int?): Color = when {
    percentage == null -> Color.Gray
    percentage < 20 -> BatteryColors.Low
    percentage < 50 -> BatteryColors.Medium
    else -> BatteryColors.Good
}

/** Horizontal battery glyph with animated fill. Stale data is drawn faded. */
@Composable
fun BatteryGauge(percentage: Int?, charging: Boolean, stale: Boolean, modifier: Modifier = Modifier, width: Dp = 56.dp) {
    val fraction by animateFloatAsState((percentage ?: 0) / 100f, tween(600), label = "battery")
    val outline = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (stale) 0.4f else 1f)
    val fill = batteryColor(percentage).copy(alpha = if (stale) 0.35f else 1f)
    val description = when {
        percentage == null -> stringResource(R.string.battery_unknown)
        charging -> stringResource(R.string.cd_battery_charging, percentage)
        else -> stringResource(R.string.cd_battery, percentage)
    }
    Box(modifier.size(width, width / 2).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 2.dp.toPx()
            val capW = size.width * 0.07f
            val bodyW = size.width - capW
            drawRoundRect(outline, size = Size(bodyW, size.height), cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(stroke))
            drawRoundRect(
                outline,
                topLeft = Offset(bodyW, size.height * 0.3f),
                size = Size(capW, size.height * 0.4f),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            val inset = stroke * 2
            drawRoundRect(
                fill,
                topLeft = Offset(inset, inset),
                size = Size(((bodyW - inset * 2) * fraction).coerceAtLeast(0f), size.height - inset * 2),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
        if (charging) {
            Icon(
                Icons.Filled.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(width / 3),
            )
        }
    }
}

@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(50),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(6.dp)) { drawCircle(color) }
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun ConnectionPill(state: ConnectionState?, modifier: Modifier = Modifier) {
    val (label, color) = when (state) {
        null -> stringResource(R.string.this_device) to MaterialTheme.colorScheme.primary
        ConnectionState.CONNECTED -> stringResource(R.string.conn_connected) to BatteryColors.Good
        ConnectionState.CONNECTING -> stringResource(R.string.conn_connecting) to BatteryColors.Medium
        ConnectionState.DISCONNECTED -> stringResource(R.string.conn_disconnected) to MaterialTheme.colorScheme.outline
        ConnectionState.OFFLINE -> stringResource(R.string.conn_offline) to MaterialTheme.colorScheme.outline
        ConnectionState.PERMISSION_REQUIRED -> stringResource(R.string.conn_permission) to BatteryColors.Low
    }
    StatusPill(label, color, modifier)
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp),
    )
}

/** "3 min ago" style text; recomposed by the screen's ticker-driven state. */
@Composable
fun relativeTime(instant: Instant?, now: Long = System.currentTimeMillis()): String = when {
    instant == null -> stringResource(R.string.never)

    // DateUtils renders anything under a minute as "0 minutes ago".
    now - instant.toEpochMilli() < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.just_now)

    else -> DateUtils.getRelativeTimeSpanString(instant.toEpochMilli(), now, DateUtils.MINUTE_IN_MILLIS).toString()
}

@Preview
@Composable
private fun GaugePreview() {
    BattAlertTheme(dynamicColor = false) {
        Row {
            BatteryGauge(82, charging = true, stale = false)
            BatteryGauge(15, charging = false, stale = true)
        }
    }
}
