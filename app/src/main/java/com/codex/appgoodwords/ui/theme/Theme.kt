package com.codex.appgoodwords.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Indigo,
    onPrimary = Surface,
    primaryContainer = IndigoSoft,
    onPrimaryContainer = IndigoDeep,
    secondary = Mint,
    onSecondary = Surface,
    secondaryContainer = MintSoft,
    onSecondaryContainer = Ink,
    tertiary = Amber,
    onTertiary = Surface,
    tertiaryContainer = AmberSoft,
    onTertiaryContainer = Ink,
    error = Rose,
    onError = Surface,
    errorContainer = RoseSoft,
    onErrorContainer = Ink,
    background = Canvas,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = SurfaceSunken,
    onSurfaceVariant = InkMuted,
    outline = InkFaint,
    outlineVariant = Hairline,
    surfaceTint = Color.Transparent,
    surfaceDim = SurfaceSunken,
    surfaceBright = Surface,
    surfaceContainerLowest = Surface,
    surfaceContainerLow = Surface,
    surfaceContainer = Canvas,
    surfaceContainerHigh = SurfaceSunken,
    surfaceContainerHighest = SurfaceSunken
)

/** 어두운 화면. 밝은 쪽과 같은 자리에 같은 구실의 색을 둡니다 — 화면들은 이름(`surface`·`onSurfaceVariant`…)으로만 고릅니다. */
private val DarkColors = darkColorScheme(
    primary = IndigoNight,
    onPrimary = CanvasNight,
    primaryContainer = IndigoSoftNight,
    onPrimaryContainer = IndigoNightDeep,
    secondary = Mint,
    onSecondary = CanvasNight,
    secondaryContainer = MintSoftNight,
    onSecondaryContainer = InkNight,
    tertiary = Amber,
    onTertiary = CanvasNight,
    tertiaryContainer = AmberSoftNight,
    onTertiaryContainer = InkNight,
    error = RoseNight,
    onError = CanvasNight,
    errorContainer = RoseSoftNight,
    onErrorContainer = InkNight,
    background = CanvasNight,
    onBackground = InkNight,
    surface = SurfaceNight,
    onSurface = InkNight,
    surfaceVariant = SurfaceSunkenNight,
    onSurfaceVariant = InkMutedNight,
    outline = InkFaintNight,
    outlineVariant = HairlineNight,
    surfaceTint = Color.Transparent,
    inverseSurface = InkNight,
    inverseOnSurface = CanvasNight,
    inversePrimary = Indigo,
    scrim = Color.Black,
    surfaceDim = CanvasNight,
    surfaceBright = SurfaceSunkenNight,
    surfaceContainerLowest = CanvasNight,
    surfaceContainerLow = SurfaceNight,
    surfaceContainer = SurfaceNight,
    surfaceContainerHigh = SurfaceSunkenNight,
    surfaceContainerHighest = SurfaceSunkenNight
)

/** 지금 어두운 화면으로 그리는지. 테마 이름에 없는 색(걸음마다의 옅은 바탕)을 고를 때 봅니다. */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** 밝은 화면이면 [light], 어두운 화면이면 [dark]. */
@Composable
@ReadOnlyComposable
fun lightOrDark(light: Color, dark: Color): Color = if (LocalDarkTheme.current) dark else light

/**
 * 모서리.
 *
 * 크게 둥글립니다. 카드가 손에 쥐는 물건처럼 보이고, 화면이 부드러워 보입니다.
 * 작은 것(태그·칩)은 덜 둥글려야 글자와 테두리 사이가 답답해 보이지 않습니다.
 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * 앱의 테마. [mode]를 주지 않으면 설정에서 고른 밝기([AppThemeState])를 따릅니다 — 시험은 값을 정해 줄 수 있습니다.
 */
@Composable
fun AppGoodWordsTheme(
    mode: ThemeMode? = null,
    content: @Composable () -> Unit
) {
    val chosen by AppThemeState.mode.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (mode ?: chosen) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    // 상태 막대 글자색도 바탕을 따라야 합니다. 휴대폰은 밝은데 앱만 어둡게 고르면, 그대로 두었을 때 어두운 글자가
    // 어두운 바탕에 묻힙니다(창 테마 `windowLightStatusBar`는 휴대폰의 밝기만 압니다).
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
