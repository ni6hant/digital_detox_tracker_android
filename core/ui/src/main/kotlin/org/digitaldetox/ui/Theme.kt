package org.digitaldetox.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E6B4F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB2F1CF),
    onPrimaryContainer = Color(0xFF002113),
    secondary = Color(0xFF4E6355),
    background = Color(0xFFF6FBF4),
    surface = Color(0xFFF6FBF4),
    surfaceVariant = Color(0xFFDCE5DC),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF96D5B3),
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF155137),
    onPrimaryContainer = Color(0xFFB2F1CF),
    secondary = Color(0xFFB5CCBA),
    background = Color(0xFF101510),
    surface = Color(0xFF101510),
    surfaceVariant = Color(0xFF3F4942),
)

@Composable
fun DetoxTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
