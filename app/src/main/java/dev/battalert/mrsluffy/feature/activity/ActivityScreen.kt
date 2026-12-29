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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.R
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.designsystem.BackButton
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.EventHistoryItem
import dev.battalert.mrsluffy.domain.repository.EventRepository
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

data class ActivityUiState(val items: List<EventHistoryItem>, val names: Map<String, String>, val nowMs: Long)

@HiltViewModel
class ActivityViewModel @Inject constructor(events: EventRepository, devices: DeviceRepository, clock: Clock) : ViewModel() {
    val uiState: StateFlow<ActivityUiState?> = combine(events.observeRecent(limit = 200), devices.observeDevices()) { items, list ->
        ActivityUiState(items, list.associate { it.id to it.name }, clock.millis())
    }.stateInWhileSubscribed(viewModelScope, null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: ActivityViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.activity_title)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        val s = state
        if (s == null || s.items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), Alignment.Center) {
                Text(stringResource(R.string.dashboard_no_activity), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                items(s.items, key = { it.event.id }) {
                    EventRow(it, s.names, s.nowMs)
                    HorizontalDivider()
                }
            }
        }
    }
}
