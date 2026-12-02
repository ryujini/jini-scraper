package com.jinisoft.jiniscraper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 지니스크랩 화면 색 한 벌. 깊은 남색(다크)과 밝은 회백(라이트) 두 가지가 있습니다. */
@Immutable
data class JiniPalette(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val mint: Color,
    val mintDeep: Color,
    val onMint: Color,
    val amber: Color,
    val onAmber: Color,
    val onDark: Color,
    val muted: Color,
    val danger: Color,
    val video: Color,
    val news: Color,
    val image: Color,
    val brandGradient: List<Color>,
)

/** 다크 테마(지금까지 쓰던 화면). */
val DarkPalette = JiniPalette(
    background = Color(0xFF070D14),
    surface = Color(0xFF0E1722),
    surfaceHigh = Color(0xFF152333),
    outline = Color(0xFF253A4C),
    mint = Color(0xFF3FE0C5),
    mintDeep = Color(0xFF0F3D36),
    onMint = Color(0xFF00251F),
    amber = Color(0xFFFFB347),
    onAmber = Color(0xFF2B1800),
    onDark = Color(0xFFE9F2F7),
    muted = Color(0xFF93A9BA),
    danger = Color(0xFFFF7A7A),
    video = Color(0xFF8FA9FF),
    news = Color(0xFF9BE38B),
    image = Color(0xFFFF9AC4),
    brandGradient = listOf(Color(0xFF0F2B32), Color(0xFF12202E), Color(0xFF0B1620)),
)

/** 기본(라이트) 테마. */
val LightPalette = JiniPalette(
    background = Color(0xFFF4F8FA),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFEAF1F5),
    outline = Color(0xFFD2DEE7),
    mint = Color(0xFF0B8F7C),
    mintDeep = Color(0xFFD3F1EA),
    onMint = Color(0xFFFFFFFF),
    amber = Color(0xFFB26400),
    onAmber = Color(0xFFFFFFFF),
    onDark = Color(0xFF12232F),
    muted = Color(0xFF5C7385),
    danger = Color(0xFFB3312C),
    video = Color(0xFF3049C7),
    news = Color(0xFF2C7A32),
    image = Color(0xFFAA2E6B),
    brandGradient = listOf(Color(0xFFE7F5F2), Color(0xFFEDF4F9), Color(0xFFF7FAFC)),
)

val LocalJiniPalette = staticCompositionLocalOf { DarkPalette }

/**
 * 화면 코드가 쓰는 색 이름. 테마(라이트/다크)에 따라 값이 바뀌므로
 * 컴포저블 안에서만 읽습니다.
 */
object JiniColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.surface
    val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.surfaceHigh
    val Outline: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.outline
    val Mint: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.mint
    val MintDeep: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.mintDeep
    val OnMint: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.onMint
    val Amber: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.amber
    val OnAmber: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.onAmber
    val OnDark: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.onDark
    val Muted: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.muted
    val Danger: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.danger
    val Video: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.video
    val News: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.news
    val Image: Color @Composable @ReadOnlyComposable get() = LocalJiniPalette.current.image
    val BrandGradient: List<Color> @Composable @ReadOnlyComposable
        get() = LocalJiniPalette.current.brandGradient
}

private fun scheme(palette: JiniPalette, dark: Boolean) = if (dark) {
    darkColorScheme(
        primary = palette.mint,
        onPrimary = palette.onMint,
        primaryContainer = palette.mintDeep,
        onPrimaryContainer = palette.onDark,
        secondary = palette.amber,
        onSecondary = palette.onAmber,
        background = palette.background,
        onBackground = palette.onDark,
        surface = palette.surface,
        onSurface = palette.onDark,
        surfaceVariant = palette.surfaceHigh,
        onSurfaceVariant = palette.muted,
        outline = palette.outline,
        error = palette.danger,
    )
} else {
    lightColorScheme(
        primary = palette.mint,
        onPrimary = palette.onMint,
        primaryContainer = palette.mintDeep,
        onPrimaryContainer = palette.onDark,
        secondary = palette.amber,
        onSecondary = palette.onAmber,
        background = palette.background,
        onBackground = palette.onDark,
        surface = palette.surface,
        onSurface = palette.onDark,
        surfaceVariant = palette.surfaceHigh,
        onSurfaceVariant = palette.muted,
        outline = palette.outline,
        error = palette.danger,
    )
}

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
fun JiniScraperTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    CompositionLocalProvider(LocalJiniPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme(palette, darkTheme),
            typography = JiniTypography,
            content = content,
        )
    }
}
