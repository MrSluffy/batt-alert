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
package dev.battalert.mrsluffy.data.local.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemePreference { SYSTEM, LIGHT, DARK }

data class LocalSettings(
    val theme: ThemePreference,
    val dynamicColor: Boolean,
    /** User-controlled: run the background connection service. */
    val backgroundServiceEnabled: Boolean,
    val onboardingCompleted: Boolean,
)

/** Device-local (non-replicated) preferences. */
@Singleton
class LocalPreferences @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val settings: Flow<LocalSettings> = dataStore.data.map { p ->
        LocalSettings(
            theme = p[THEME]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() } ?: ThemePreference.SYSTEM,
            dynamicColor = p[DYNAMIC_COLOR] ?: true,
            backgroundServiceEnabled = p[SERVICE_ENABLED] ?: true,
            onboardingCompleted = p[ONBOARDING_DONE] ?: false,
        )
    }

    /** Stable per-installation UUID, created atomically on first use. */
    suspend fun selfDeviceId(): String {
        dataStore.data.first()[SELF_ID]?.let { return it }
        var id = ""
        dataStore.edit { p -> id = p[SELF_ID] ?: UUID.randomUUID().toString().also { p[SELF_ID] = it } }
        return id
    }

    suspend fun setTheme(theme: ThemePreference) = dataStore.edit { it[THEME] = theme.name }
    suspend fun setDynamicColor(enabled: Boolean) = dataStore.edit { it[DYNAMIC_COLOR] = enabled }
    suspend fun setBackgroundServiceEnabled(enabled: Boolean) = dataStore.edit { it[SERVICE_ENABLED] = enabled }
    suspend fun setOnboardingCompleted() = dataStore.edit { it[ONBOARDING_DONE] = true }

    private companion object {
        val SELF_ID = stringPreferencesKey("self_device_id")
        val THEME = stringPreferencesKey("theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SERVICE_ENABLED = booleanPreferencesKey("background_service_enabled")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
    }
}
