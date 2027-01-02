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

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.domain.repository.DeviceRepository
import dev.battalert.mrsluffy.domain.repository.EventHistoryItem
import dev.battalert.mrsluffy.domain.repository.EventRepository
import dev.battalert.mrsluffy.ui.components.CenteredProgress
import dev.battalert.mrsluffy.ui.components.WearEmptyText
import dev.battalert.mrsluffy.wearos.R
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

data class WearActivityUiState(val items: List<EventHistoryItem>, val names: Map<String, String>, val nowMs: Long)

@HiltViewModel
class WearActivityViewModel @Inject constructor(events: EventRepository, devices: DeviceRepository, clock: Clock) : ViewModel() {
    val uiState: StateFlow<WearActivityUiState?> = combine(events.observeRecent(limit = 100), devices.observeDevices()) { items, list ->
        WearActivityUiState(items, list.associate { it.id to it.name }, clock.millis())
    }.stateInWhileSubscribed(viewModelScope, null)
}

@Composable
fun WearActivityScreen(modifier: Modifier = Modifier, viewModel: WearActivityViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberScalingLazyListState()
    ScreenScaffold(scrollState = listState, modifier = modifier) {
        val s = state
        when {
            s == null -> CenteredProgress()

            else -> ScalingLazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                item { ListHeader { Text(stringResource(R.string.activity_title)) } }
                if (s.items.isEmpty()) {
                    item {
                        WearEmptyText(
                            stringResource(R.string.dashboard_no_activity),
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    items(s.items, key = { it.event.id }) { eventItem ->
                        WearEventCard(eventItem, s.names, s.nowMs)
                    }
                }
            }
        }
    }
}
