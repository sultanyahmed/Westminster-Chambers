package com.westminsterchambers.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.westminsterchambers.core.theme.WestminsterColours as C

private val LightColours = lightColorScheme(
        primary = C.Link, onPrimary = C.White, primaryContainer = C.Tint, onPrimaryContainer = C.Navy,
        secondary = C.Navy, onSecondary = C.White, secondaryContainer = C.Tint, onSecondaryContainer = C.Navy,
        tertiary = C.Link, onTertiary = C.White,
        background = C.White, onBackground = C.Text, surface = C.White, onSurface = C.Navy,
        surfaceVariant = C.Paper, onSurfaceVariant = C.SecondaryText,
        outline = C.SecondaryText, outlineVariant = C.Border,
        surfaceContainer = C.Paper, surfaceContainerLow = C.Paper, surfaceContainerHigh = C.Tint,
)

private val DarkColours = darkColorScheme(
    primary = Color(0xFF8BCBFF), onPrimary = Color(0xFF08243A),
    primaryContainer = Color(0xFF203F59), onPrimaryContainer = Color(0xFFD9EEFF),
    secondary = Color(0xFFAFC9E2), onSecondary = Color(0xFF142B40),
    secondaryContainer = Color(0xFF283D52), onSecondaryContainer = Color(0xFFE3F0FF),
    tertiary = Color(0xFFA4D7FF), onTertiary = Color(0xFF102A43),
    background = Color(0xFF0C1521), onBackground = Color(0xFFEDF4FA),
    surface = Color(0xFF121F2D), onSurface = Color(0xFFEDF4FA),
    surfaceVariant = Color(0xFF213142), onSurfaceVariant = Color(0xFFC2D2E2),
    outline = Color(0xFF91A7BE), outlineVariant = Color(0xFF4D667F),
    surfaceContainerLow = Color(0xFF172535), surfaceContainer = Color(0xFF1D2C3D),
    surfaceContainerHigh = Color(0xFF26384B),
    surfaceContainerLowest = Color(0xFF09121D), surfaceContainerHighest = Color(0xFF31465B),
    error = Color(0xFFFFB4AB), onError = Color(0xFF48100E),
)

@Composable
fun WestminsterTheme(darkMode: Boolean = false, content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (darkMode) DarkColours else LightColours,
    typography = WestminsterTypography(), shapes = WestminsterShapes, content = content,
)
