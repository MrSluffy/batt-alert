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
package dev.battalert.mrsluffy.feature.licenses

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.battalert.mrsluffy.common.stateInWhileSubscribed
import dev.battalert.mrsluffy.domain.model.OssLibrary
import dev.battalert.mrsluffy.domain.model.OssLicense
import dev.battalert.mrsluffy.domain.repository.LicensesRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** A license that appears in the report, with how many libraries use it. [key] is stable for filtering. */
data class LicenseFilter(val key: String, val label: String, val count: Int)

sealed interface LicensesUiState {
    data object Loading : LicensesUiState
    data object Empty : LicensesUiState
    data class Content(
        val totalLibraries: Int,
        val filters: List<LicenseFilter>,
        val selectedFilter: String?,
        val libraries: List<OssLibrary>,
    ) : LicensesUiState
}

/** Short, recognizable label for chips and list badges. */
fun OssLicense.shortLabel(): String = when (val id = spdxId) {
    "Apache-2.0" -> "Apache 2.0"

    "BSD-3-Clause" -> "BSD 3-Clause"

    null -> when {
        url?.contains("ml-kit") == true -> "ML Kit Terms"
        url?.contains("developer.android.com") == true -> "Android SDK"
        else -> name
    }

    else -> id
}

fun OssLicense.filterKey(): String = spdxId ?: url ?: name

@HiltViewModel
class LicensesViewModel @Inject constructor(private val repository: LicensesRepository, private val savedState: SavedStateHandle) :
    ViewModel() {

    private val all = MutableStateFlow<List<OssLibrary>?>(null)
    private val selected = savedState.getStateFlow<String?>(KEY_FILTER, null)

    val uiState: StateFlow<LicensesUiState> = combine(all, selected) { libraries, filter ->
        when {
            libraries == null -> LicensesUiState.Loading

            libraries.isEmpty() -> LicensesUiState.Empty

            else -> LicensesUiState.Content(
                totalLibraries = libraries.size,
                filters = filtersOf(libraries),
                selectedFilter = filter,
                libraries = if (filter == null) libraries else libraries.filter { lib -> lib.licenses.any { it.filterKey() == filter } },
            )
        }
    }.stateInWhileSubscribed(viewModelScope, LicensesUiState.Loading)

    init {
        viewModelScope.launch { all.value = repository.libraries() }
    }

    /** Selecting the active filter again clears it. */
    fun selectFilter(key: String?) {
        savedState[KEY_FILTER] = if (key == selected.value) null else key
    }

    private fun filtersOf(libraries: List<OssLibrary>): List<LicenseFilter> = libraries
        .flatMap { lib -> lib.licenses.distinctBy { it.filterKey() } }
        .groupBy { it.filterKey() }
        .map { (key, licenses) -> LicenseFilter(key, licenses.first().shortLabel(), licenses.size) }
        .sortedByDescending { it.count }

    private companion object {
        const val KEY_FILTER = "license_filter"
    }
}
