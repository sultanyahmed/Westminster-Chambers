package com.westminsterchambers.core.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.westminsterchambers.resources.*
import org.jetbrains.compose.resources.Font

@Composable
fun WestminsterTypography(): Typography {
    val family = FontFamily(
        Font(Res.font.jakarta_400, FontWeight.Normal),
        Font(Res.font.jakarta_500, FontWeight.Medium),
        Font(Res.font.jakarta_600, FontWeight.SemiBold),
        Font(Res.font.jakarta_700, FontWeight.Bold),
    )
    fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)
    return Typography(
        headlineLarge = type(34, 42, FontWeight.SemiBold),
        headlineMedium = type(27, 35, FontWeight.SemiBold),
        headlineSmall = type(22, 30, FontWeight.SemiBold),
        titleLarge = type(20, 27, FontWeight.SemiBold),
        titleMedium = type(16, 23, FontWeight.SemiBold),
        labelLarge = type(14, 20, FontWeight.Bold),
        labelMedium = type(12, 18, FontWeight.SemiBold),
        bodyLarge = type(16, 25),
        bodyMedium = type(14, 22),
        bodySmall = type(12, 18),
    )
}
