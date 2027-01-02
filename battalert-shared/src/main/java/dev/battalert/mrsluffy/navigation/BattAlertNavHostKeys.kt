package dev.battalert.mrsluffy.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable data object DashboardKey : NavKey

@Serializable data object SettingsKey : NavKey

@Serializable data object PairingKey : NavKey

@Serializable data object ActivityKey : NavKey

@Serializable data class DeviceDetailKey(val deviceId: String) : NavKey

@Serializable data object LicensesKey : NavKey

@Serializable data object AppLicenseKey : NavKey
