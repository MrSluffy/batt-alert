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
package dev.battalert.mrsluffy.feature.pairing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.battalert.mrsluffy.domain.repository.PairingUnavailableReason
import dev.battalert.mrsluffy.ui.components.CenteredProgress
import dev.battalert.mrsluffy.ui.components.WearQrCode
import dev.battalert.mrsluffy.wearos.R

/**
 * Wear OS pairing shows a QR code for the phone to scan (watches generally have no camera).
 */
@Composable
fun WearPairingRoute(onDone: () -> Unit, viewModel: PairingViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()

    LaunchedEffect(state.show, state.nowMs) {
        val ready = state.show as? ShowCodeState.Ready ?: return@LaunchedEffect
        if (ready.expiresAt.toEpochMilli() <= state.nowMs) viewModel.onCodeExpired()
    }

    ScreenScaffold(scrollState = listState) {
        val pairedWith = state.pairedWith
        if (pairedWith != null) {
            ScalingLazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                item {
                    Text(
                        stringResource(R.string.pairing_success, pairedWith),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                item {
                    Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_done))
                    }
                }
            }
            return@ScreenScaffold
        }

        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item { ListHeader { Text(stringResource(R.string.pairing_title)) } }
            when (val show = state.show) {
                ShowCodeState.Loading -> item { CenteredProgress() }

                is ShowCodeState.Ready -> {
                    item {
                        WearQrCode(
                            content = show.payload,
                            contentDescription = stringResource(R.string.pairing_qr_cd),
                        )
                    }
                    item {
                        Text(
                            stringResource(R.string.pairing_show_text),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    item {
                        val remainingSec = ((show.expiresAt.toEpochMilli() - state.nowMs) / 1000L).coerceAtLeast(0L)
                        val formatted = "%d:%02d".format(remainingSec / 60, remainingSec % 60)
                        Text(
                            stringResource(R.string.pairing_expires, formatted),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item {
                        Button(onClick = viewModel::generateCode, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.pairing_new_code))
                        }
                    }
                }

                is ShowCodeState.Unavailable -> {
                    item {
                        Text(
                            unavailableText(show.reason),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    item {
                        Button(onClick = viewModel::generateCode, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun unavailableText(reason: PairingUnavailableReason): String = when (reason) {
    PairingUnavailableReason.PERMISSION_REQUIRED -> stringResource(R.string.pairing_unavailable_permission)
    PairingUnavailableReason.NO_LOCAL_NETWORK -> stringResource(R.string.pairing_unavailable_network)
    PairingUnavailableReason.BACKGROUND_SERVICE_DISABLED -> stringResource(R.string.pairing_unavailable_service)
    PairingUnavailableReason.SERVER_NOT_RUNNING -> stringResource(R.string.pairing_unavailable_server)
}
