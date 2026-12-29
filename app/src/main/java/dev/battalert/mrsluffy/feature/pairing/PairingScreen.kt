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

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.designsystem.BackButton
import dev.battalert.mrsluffy.designsystem.QrCode
import dev.battalert.mrsluffy.domain.repository.PairingFailure
import dev.battalert.mrsluffy.domain.repository.PairingUnavailableReason

@Composable
fun PairingRoute(onBack: () -> Unit, viewModel: PairingViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PairingScreen(
        state = state,
        onBack = onBack,
        onTab = viewModel::selectTab,
        onNewCode = viewModel::generateCode,
        onExpire = viewModel::onCodeExpired,
        onScan = viewModel::onCodeScanned,
        onRetryScan = viewModel::resetScan,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    state: PairingUiState,
    onBack: () -> Unit,
    onTab: (PairingTab) -> Unit,
    onNewCode: () -> Unit,
    onExpire: () -> Unit,
    onScan: (String) -> Unit,
    onRetryScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pairing_title)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
                Tab(selected = state.tab == PairingTab.SHOW, onClick = {
                    onTab(PairingTab.SHOW)
                }, text = { Text(stringResource(R.string.pairing_tab_show)) })
                Tab(selected = state.tab == PairingTab.SCAN, onClick = {
                    onTab(PairingTab.SCAN)
                }, text = { Text(stringResource(R.string.pairing_tab_scan)) })
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                when (state.tab) {
                    PairingTab.SHOW -> ShowCode(state, onNewCode, onExpire, onBack)
                    PairingTab.SCAN -> ScanCode(state.scan, onScan, onRetryScan, onBack)
                }
            }
        }
    }
}

/** Emits into the parent [Column] (centered, 16 dp spacing) of [PairingScreen]. */
@Composable
private fun ColumnScope.ShowCode(state: PairingUiState, onNewCode: () -> Unit, onExpire: () -> Unit, onDone: () -> Unit) {
    // Called from an effect keyed on expiry only; always invoke the latest lambda.
    val currentOnExpire by rememberUpdatedState(onExpire)
    val paired = state.pairedWith
    if (paired != null) {
        SuccessMessage(stringResource(R.string.pairing_success, paired), onDone)
        return
    }
    when (val show = state.show) {
        ShowCodeState.Loading -> CircularProgressIndicator()

        is ShowCodeState.Unavailable -> {
            Text(
                stringResource(
                    when (show.reason) {
                        PairingUnavailableReason.PERMISSION_REQUIRED -> R.string.pairing_unavailable_permission
                        PairingUnavailableReason.NO_LOCAL_NETWORK -> R.string.pairing_unavailable_network
                        PairingUnavailableReason.BACKGROUND_SERVICE_DISABLED -> R.string.pairing_unavailable_service
                        PairingUnavailableReason.SERVER_NOT_RUNNING -> R.string.pairing_unavailable_server
                    },
                ),
                textAlign = TextAlign.Center,
            )
            OutlinedButton(onClick = onNewCode) { Text(stringResource(R.string.action_retry)) }
        }

        is ShowCodeState.Ready -> {
            val remainingMs = show.expiresAt.toEpochMilli() - state.nowMs
            LaunchedEffect(remainingMs <= 0) { if (remainingMs <= 0) currentOnExpire() }
            Text(stringResource(R.string.pairing_show_text), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            QrCode(show.payload, stringResource(R.string.pairing_qr_cd))
            val seconds = (remainingMs / 1000).coerceAtLeast(0)
            Text(
                stringResource(R.string.pairing_expires, "%d:%02d".format(seconds / 60, seconds % 60)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = onNewCode) { Text(stringResource(R.string.pairing_new_code)) }
        }
    }
}

/** Emits into the parent [Column] (centered, 16 dp spacing) of [PairingScreen]. */
@Composable
private fun ColumnScope.ScanCode(scan: ScanState, onScan: (String) -> Unit, onRetry: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }

    when (scan) {
        ScanState.Scanning -> {
            Text(stringResource(R.string.pairing_scan_text), textAlign = TextAlign.Center)
            if (hasCamera) {
                QrScanner(
                    onCode = onScan,
                    modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f).clip(RoundedCornerShape(20.dp)),
                )
            } else {
                Text(
                    stringResource(R.string.pairing_camera_needed),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.action_grant)) }
            }
        }

        ScanState.Connecting -> {
            CircularProgressIndicator()
            Text(stringResource(R.string.pairing_connecting))
        }

        is ScanState.Success -> SuccessMessage(stringResource(R.string.pairing_success, scan.deviceName), onDone)

        is ScanState.Failed -> {
            Text(
                stringResource(
                    when (scan.reason) {
                        PairingFailure.INVALID_CODE -> R.string.pairing_error_invalid
                        PairingFailure.OWN_CODE -> R.string.pairing_error_own
                        PairingFailure.EXPIRED -> R.string.pairing_error_expired
                        PairingFailure.PERMISSION_REQUIRED -> R.string.pairing_error_permission
                        PairingFailure.UNREACHABLE -> R.string.pairing_error_unreachable
                        PairingFailure.REJECTED -> R.string.pairing_error_rejected
                        PairingFailure.IDENTITY_MISMATCH -> R.string.pairing_error_identity
                    },
                ),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.error,
            )
            Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
}

@Composable
private fun SuccessMessage(text: String, onDone: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(8.dp),
            )
            Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Button(onClick = onDone) { Text(stringResource(R.string.action_done)) }
        }
    }
}
