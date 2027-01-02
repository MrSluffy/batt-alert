package dev.battalert.mrsluffy.ui.theme

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

private val BattAlertColorScheme = ColorScheme(
    primary = GreenPrimary,
    onPrimary = OnGreenPrimary,
    primaryContainer = GreenPrimaryContainer,
    onPrimaryContainer = OnGreenPrimaryContainer,
    secondary = GreenSecondary,
    tertiary = TealTertiary,
)

@Composable
fun BattAlertTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BattAlertColorScheme,
        typography = Typography,
        content = content,
    )
}
