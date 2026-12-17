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

/** 해 테마의 밝은 화면. 기본 테마와 같은 자리에 같은 구실의 색을 둡니다([SunRed] 참고). */
private val SunLightColors = lightColorScheme(
    primary = SunRed,
    onPrimary = SunSurface,
    primaryContainer = SunSoft,
    onPrimaryContainer = SunRedDeep,
    secondary = Mint,
    onSecondary = SunSurface,
    secondaryContainer = MintSoft,
    onSecondaryContainer = SunInk,
    tertiary = Amber,
    onTertiary = SunSurface,
    tertiaryContainer = AmberSoft,
    onTertiaryContainer = SunInk,
    error = SunError,
    onError = SunSurface,
    errorContainer = SunErrorSoft,
    onErrorContainer = SunInk,
    background = SunCanvas,
    onBackground = SunInk,
    surface = SunSurface,
    onSurface = SunInk,
    surfaceVariant = SunSurfaceSunken,
    onSurfaceVariant = SunInkMuted,
    outline = SunInkFaint,
    outlineVariant = SunHairline,
    surfaceTint = Color.Transparent,
    inverseSurface = SunInk,
    inverseOnSurface = SunCanvas,
    inversePrimary = SunRedNight,
    surfaceDim = SunSurfaceSunken,
    surfaceBright = SunSurface,
    surfaceContainerLowest = SunSurface,
    surfaceContainerLow = SunSurface,
    surfaceContainer = SunCanvas,
    surfaceContainerHigh = SunSurfaceSunken,
    surfaceContainerHighest = SunSurfaceSunken
)

/** 해 테마의 어두운 화면. */
private val SunDarkColors = darkColorScheme(
    primary = SunRedNight,
    onPrimary = SunCanvasNight,
    primaryContainer = SunSoftNight,
    onPrimaryContainer = SunRedNightDeep,
    secondary = Mint,
    onSecondary = SunCanvasNight,
    secondaryContainer = MintSoftNight,
    onSecondaryContainer = SunInkNight,
    tertiary = Amber,
    onTertiary = SunCanvasNight,
    tertiaryContainer = AmberSoftNight,
    onTertiaryContainer = SunInkNight,
    error = SunErrorNight,
    onError = SunCanvasNight,
    errorContainer = SunErrorSoftNight,
    onErrorContainer = SunInkNight,
    background = SunCanvasNight,
    onBackground = SunInkNight,
    surface = SunSurfaceNight,
    onSurface = SunInkNight,
    surfaceVariant = SunSurfaceSunkenNight,
    onSurfaceVariant = SunInkMutedNight,
    outline = SunInkFaintNight,
    outlineVariant = SunHairlineNight,
    surfaceTint = Color.Transparent,
    inverseSurface = SunInkNight,
    inverseOnSurface = SunCanvasNight,
    inversePrimary = SunRed,
    scrim = Color.Black,
    surfaceDim = SunCanvasNight,
    surfaceBright = SunSurfaceSunkenNight,
    surfaceContainerLowest = SunCanvasNight,
    surfaceContainerLow = SunSurfaceNight,
    surfaceContainer = SunSurfaceNight,
    surfaceContainerHigh = SunSurfaceSunkenNight,
    surfaceContainerHighest = SunSurfaceSunkenNight
)

/**
 * 테마의 얼굴색 — 카드의 은은한 빛, 코치 카드의 테두리, 어제와 견줌 띠처럼 테마 이름(`primary`…)에 없는 꾸밈에 씁니다.
 * [glow]는 글자가 얹히지 않는 곳에만 씁니다. 기본 테마는 예전 그대로(파랑, 어두운 화면에서도 같은 파랑)입니다.
 */
data class Brand(val glow: Color, val soft: Color, val aurora: List<Color>, val palette: ThemePalette = ThemePalette.BLUE)

/** 기본 테마의 글귀 카드 빛 — 파랑·보라·하늘. */
private val BlueAurora: List<Color> = listOf(
    Indigo.copy(alpha = 0.22f),
    Violet.copy(alpha = 0.18f),
    Sky.copy(alpha = 0.16f)
)

/** 해 테마의 글귀 카드 빛 — 아이콘의 빨강·볼의 분홍·햇빛 주황. */
private val SunAurora: List<Color> = listOf(
    SunIconRed.copy(alpha = 0.20f),
    Color(0xFFFF8E8E).copy(alpha = 0.18f),
    Amber.copy(alpha = 0.18f)
)

val LocalBrand = staticCompositionLocalOf { Brand(Indigo, IndigoSoft, BlueAurora) }

/** 고른 색과 밝기의 얼굴색. */
fun brandOf(palette: ThemePalette, dark: Boolean): Brand = when (palette) {
    ThemePalette.BLUE -> Brand(Indigo, if (dark) IndigoSoftNight else IndigoSoft, BlueAurora)
    ThemePalette.SUN -> Brand(SunIconRed, if (dark) SunSoftNight else SunSoft, SunAurora, ThemePalette.SUN)
}

/** 고른 색과 밝기의 색 묶음. */
internal fun colorSchemeOf(palette: ThemePalette, dark: Boolean) = when (palette) {
    ThemePalette.BLUE -> if (dark) DarkColors else LightColors
    ThemePalette.SUN -> if (dark) SunDarkColors else SunLightColors
}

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
 * 앱의 테마. [mode]·[palette]를 주지 않으면 설정에서 고른 밝기와 색([AppThemeState])을 따릅니다 — 시험은 값을 정해 줄 수
 * 있습니다.
 */
@Composable
fun AppGoodWordsTheme(
    mode: ThemeMode? = null,
    palette: ThemePalette? = null,
    content: @Composable () -> Unit
) {
    val chosen by AppThemeState.mode.collectAsState()
    val chosenPalette by AppThemeState.palette.collectAsState()
    val colors = palette ?: chosenPalette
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
    CompositionLocalProvider(LocalDarkTheme provides dark, LocalBrand provides brandOf(colors, dark)) {
        MaterialTheme(
            colorScheme = colorSchemeOf(colors, dark),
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
