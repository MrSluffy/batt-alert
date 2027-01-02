package dev.battalert.mrsluffy.feature.dashboard

data class DashboardActions(
    val openSettings: () -> Unit = {},
    val openDevice: (String) -> Unit = {},
    val openPairing: () -> Unit = {},
    val openActivity: () -> Unit = {},
    val setActive: (String) -> Unit = {},
    val enableService: () -> Unit = {},
    val requestNotifications: () -> Unit = {},
    val requestLocalNetwork: () -> Unit = {},
    val openNotificationSettings: () -> Unit = {},
    val refresh: () -> Unit = {},
)
