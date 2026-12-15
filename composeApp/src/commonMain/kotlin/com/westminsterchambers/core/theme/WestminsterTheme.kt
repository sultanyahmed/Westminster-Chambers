package com.westminsterchambers.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import com.westminsterchambers.core.theme.WestminsterColours as C

@Composable
fun WestminsterTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = C.Link, onPrimary = C.White, primaryContainer = C.Tint, onPrimaryContainer = C.Navy,
        secondary = C.Navy, onSecondary = C.White, secondaryContainer = C.Tint, onSecondaryContainer = C.Navy,
        tertiary = C.Link, onTertiary = C.White,
        background = C.White, onBackground = C.Text, surface = C.White, onSurface = C.Navy,
        surfaceVariant = C.Paper, onSurfaceVariant = C.SecondaryText,
        outline = C.SecondaryText, outlineVariant = C.Border,
        surfaceContainer = C.Paper, surfaceContainerLow = C.Paper, surfaceContainerHigh = C.Tint,
    ),
    typography = WestminsterTypography(), shapes = WestminsterShapes, content = content,
)
