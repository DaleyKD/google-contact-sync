package com.delyk.contactcopy.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC4EEF2),
    onPrimaryContainer = Color(0xFF002023),
    secondary = Navy,
    secondaryContainer = Color(0xFFCDE8EC),
    onSecondaryContainer = Color(0xFF05282C),
    tertiary = Coral,
    background = Color(0xFFF6FAFA),
    surface = Color(0xFFF6FAFA),
    surfaceContainer = Color(0xFFEAF2F3),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE3EDEE),
)

private val DarkColors = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF00363C),
    primaryContainer = Color(0xFF004F57),
    onPrimaryContainer = Color(0xFFC4EEF2),
    secondary = NavyLight,
    secondaryContainer = Color(0xFF1F4A50),
    onSecondaryContainer = Color(0xFFCDE8EC),
    tertiary = CoralLight,
)

@Composable
fun ContactCopierTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
