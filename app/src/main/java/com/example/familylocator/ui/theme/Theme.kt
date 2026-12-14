package com.example.familylocator.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    onPrimary = Color(0xFF30204F),
    primaryContainer = Color(0xFF453765),
    onPrimaryContainer = Color(0xFFECE2FF),
    secondary = Color(0xFF7DD9C7),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF14594E),
    onSecondaryContainer = Color(0xFFB6F1E3),
    tertiary = Color(0xFFB7C6FF),
    onTertiary = Color(0xFF26345F),
    tertiaryContainer = Color(0xFF3C4A76),
    onTertiaryContainer = Color(0xFFDCE2FF),
    background = Color(0xFF141218),
    onBackground = Color(0xFFE8E1EA),
    surface = Color(0xFF1C1A21),
    onSurface = Color(0xFFE8E1EA),
    surfaceVariant = Color(0xFF302D35),
    onSurfaceVariant = Color(0xFFCBC4D0),
    outline = Color(0xFF938C99),
    outlineVariant = Color(0xFF49454F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    inverseSurface = Color(0xFFE8E1EA),
    inverseOnSurface = Color(0xFF312F35),
    inversePrimary = Color(0xFF66528F)
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFECE4FF),
    onPrimaryContainer = Color(0xFF26134A),
    secondary = Color(0xFF00796B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F0E9),
    onSecondaryContainer = Color(0xFF003A32),
    tertiary = Color(0xFF53689C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDFE5FF),
    onTertiaryContainer = Color(0xFF15264F),
    background = Color(0xFFFAF8FC),
    onBackground = Color(0xFF211E25),
    surface = Color(0xFFFFFBFF),
    onSurface = Color(0xFF211E25),
    surfaceVariant = Color(0xFFF1EDF4),
    onSurfaceVariant = Color(0xFF4B4650),
    outline = Color(0xFF79737D),
    outlineVariant = Color(0xFFCAC4D0),
    error = Color(0xFFB3261E),
    onError = Color.White,
    inverseSurface = Color(0xFF312F35),
    inverseOnSurface = Color(0xFFF4EFF7),
    inversePrimary = Color(0xFFD9CEFF)
)

@Composable
fun FamilyLocatorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
