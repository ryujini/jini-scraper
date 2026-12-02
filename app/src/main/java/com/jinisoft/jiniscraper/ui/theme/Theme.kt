package com.jinisoft.jiniscraper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 지니스크랩 색. 깊은 남색 바탕에 민트(링크)와 앰버(다운로드) 포인트. */
object JiniColors {
    val Background = Color(0xFF070D14)
    val Surface = Color(0xFF0E1722)
    val SurfaceHigh = Color(0xFF152333)
    val Outline = Color(0xFF253A4C)
    val Mint = Color(0xFF3FE0C5)
    val MintDeep = Color(0xFF0F3D36)
    val Amber = Color(0xFFFFB347)
    val OnDark = Color(0xFFE9F2F7)
    val Muted = Color(0xFF93A9BA)
    val Danger = Color(0xFFFF7A7A)
}

private val DarkScheme = darkColorScheme(
    primary = JiniColors.Mint,
    onPrimary = Color(0xFF00251F),
    primaryContainer = JiniColors.MintDeep,
    onPrimaryContainer = Color(0xFFB8FFF2),
    secondary = JiniColors.Amber,
    onSecondary = Color(0xFF2B1800),
    background = JiniColors.Background,
    onBackground = JiniColors.OnDark,
    surface = JiniColors.Surface,
    onSurface = JiniColors.OnDark,
    surfaceVariant = JiniColors.SurfaceHigh,
    onSurfaceVariant = JiniColors.Muted,
    outline = JiniColors.Outline,
    error = JiniColors.Danger,
)

private val JiniTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

@Composable
fun JiniScraperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = JiniTypography,
        content = content,
    )
}
