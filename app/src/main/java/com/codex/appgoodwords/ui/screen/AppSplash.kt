package com.codex.appgoodwords.ui.screen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.res.colorResource
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch
import androidx.core.view.WindowCompat
import com.codex.appgoodwords.R
import com.codex.appgoodwords.ui.theme.LocalDarkTheme

internal const val appSplashTag = "app_splash"

private val Cream = Color(0xFFFFF6E4)
private val MoonFace = Color(0xFF3A3F6B)
private val Cheek = Color(0xFFFF8E8E)

/** 하늘·언덕 색이 바뀌는 마디. 새벽 → 낮 → 노을 → 밤. [SplashScene]의 장면 시각(0~1)으로 셉니다. */
private class SkyKey(val at: Float, val top: Color, val bottom: Color, val hillBack: Color, val hillFront: Color)

private val SkyKeys = listOf(
    SkyKey(0.00f, Color(0xFF2A2D5E), Color(0xFFF6A77C), Color(0xFF4A3E66), Color(0xFF33294D)),
    SkyKey(0.20f, Color(0xFF5FA8D6), Color(0xFFFFF3E2), Color(0xFF8CC59A), Color(0xFF68AC80)),
    SkyKey(0.38f, Color(0xFF5FA8D6), Color(0xFFFFF3E2), Color(0xFF8CC59A), Color(0xFF68AC80)),
    SkyKey(0.55f, Color(0xFF43407E), Color(0xFFFF8F5E), Color(0xFF5B4570), Color(0xFF3E2F55)),
    SkyKey(0.70f, Color(0xFF0B1230), Color(0xFF27315F), Color(0xFF1B2347), Color(0xFF121935)),
    SkyKey(1.00f, Color(0xFF0B1230), Color(0xFF27315F), Color(0xFF1B2347), Color(0xFF121935))
)

/** 장면 전체 길이(사용자가 정함, 2026-12-17 — 약 2.5초, 누르면 건너뜀). 맨 앞 [HOLD_FRACTION]은 휴대폰 시작 화면 색에서 풀려나는 때입니다. */
private const val SCENE_MS = 2500

/**
 * 휴대폰의 시작 화면(`Theme.AppGoodWords.Starting` — 새벽 하늘색 한 빛, 그림 없음)이 걷힌 첫 그림과 장면의 첫 그림을 잇는 몫.
 * 이 동안 장면은 새벽에 멈춰 있고 그 위의 같은 색 막이 걷힙니다.
 */
private const val HOLD_FRACTION = 0.08f

/**
 * 앱을 처음 열 때 보이는 장면(사용자가 정함, 2026-12-17 — "아이콘 태양이 떠올랐다 지고 밤이 되며 달이 떠오르는"; 1.42.x의 청록 +
 * 따옴표를 바꿈).
 *
 * 새벽 하늘에서 런처 아이콘의 웃는 해(`ic_launcher_foreground` 그대로)가 왼쪽 언덕 너머로 떠올라 하늘을 가로질러 오른쪽으로 지고,
 * 노을이 지며 밤이 되면 별이 돋고 잠든 얼굴의 달이 가운데 언덕 너머로 떠오릅니다. 끝에 이름과 한 줄이 나타납니다. 약 2.5초이고
 * **누르면 바로 끝납니다**.
 *
 * **장면이 도는 동안에는 앱 화면을 만들지 않습니다**([introDone]이 true가 된 뒤 부르는 쪽이 만듦). 홈은 처음 만들 때 한 프레임이
 * 길어, 밑에서 함께 만들면 장면이 멈췄다 끝으로 튀었습니다(1.42.0 에뮬레이터 녹화). 장면이 끝나 멈춘 그림 위에서 홈을 만들고,
 * 그 프레임이 지나간 뒤에야 걷습니다(걷히는 0.35초도 끊기지 않게). 잠금 여부를 읽는 중([ready] false)이면 끝난 그림으로 기다립니다.
 *
 * **기록 내용은 하나도 보이지 않습니다.** 잠금을 켠 사람도 이 장면을 봅니다.
 * 덮는 동안 누름은 이 장면이 받습니다(보이지 않는 홈을 잘못 누르지 않게) — 장면 중의 누름은 건너뛰기입니다.
 * 화면을 돌리면 다시 틀지 않습니다(부르는 쪽의 [introDone]과 여기의 `settled`를 rememberSaveable로).
 */
@Composable
fun AppSplash(ready: Boolean, introDone: Boolean, onIntroDone: () -> Unit, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(if (introDone) 1f else 0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (!introDone) {
            progress.animateTo(1f, tween(SCENE_MS, easing = LinearEasing))
            onIntroDone()
        }
    }
    val skip: () -> Unit = {
        if (!introDone) {
            scope.launch {
                progress.snapTo(1f)
                onIntroDone()
            }
        }
    }
    var settled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready, introDone) {
        if (ready && introDone && !settled) {
            // 앱 화면을 처음 그리는 긴 프레임이 지나가기를 기다립니다.
            withFrameNanos { }
            withFrameNanos { }
            settled = true
        }
    }
    AnimatedVisibility(
        visible = !settled,
        enter = EnterTransition.None,
        exit = fadeOut(tween(350))
    ) {
        SplashScene(progress.value, skip, modifier)
    }
}

private fun part(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float = FastOutSlowInEasing.transform(x)

private fun skyAt(t: Float): SkyKey {
    val i = SkyKeys.indexOfLast { it.at <= t }.coerceIn(0, SkyKeys.size - 2)
    val a = SkyKeys[i]
    val b = SkyKeys[i + 1]
    val f = easeOut(part(t, a.at, b.at))
    return SkyKey(t, lerp(a.top, b.top, f), lerp(a.bottom, b.bottom, f), lerp(a.hillBack, b.hillBack, f), lerp(a.hillFront, b.hillFront, f))
}

/** 별 자리. 늘 같은 자리여야 해서 씨앗을 고정합니다(x, y는 화면 비율, 셋째는 반짝임의 어긋남). */
private val Stars: List<Triple<Float, Float, Float>> = Random(17).let { r ->
    List(30) { Triple(0.04f + 0.92f * r.nextFloat(), 0.04f + 0.52f * r.nextFloat(), r.nextFloat() * 6.28f) }
}

/** [p]는 장면 전체의 진행(0~1). [onSkip]은 누를 때 부릅니다. */
@Composable
private fun SplashScene(p: Float, onSkip: () -> Unit, modifier: Modifier = Modifier) {
    LightStatusIcons()
    val t = part(p, HOLD_FRACTION, 1f)
    val sky = skyAt(t)
    val startColor = colorResource(R.color.splash_background)
    val currentSkip by rememberUpdatedState(onSkip)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press) currentSkip()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            // 그림 하나하나를 접근성 나무에서 빼고 한 줄로 알립니다. 시험 표식도 이 안에 둡니다(뒤에 붙이면 함께 지워짐).
            .clearAndSetSemantics {
                contentDescription = "오늘의 글귀를 여는 중"
                testTag = appSplashTag
            }
    ) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val horizon = h * 0.70f

        // 해의 길: 왼쪽 언덕 너머에서 떠올라 하늘 위쪽을 지나 오른쪽 언덕 너머로.
        val sunT = part(t, 0.02f, 0.60f)
        val sunR = w * 0.17f
        val sunX = w * (0.12f + 0.76f * sunT)
        val sunY = horizon + sunR - (horizon + sunR - h * 0.24f) * sin(PI.toFloat() * sunT)
        // 달: 밤이 되면 가운데 언덕 너머에서 떠오릅니다.
        val moonT = easeOut(part(t, 0.60f, 0.86f))
        val moonR = w * 0.12f
        val moonX = w * 0.5f
        val moonY = horizon + moonR * 1.3f - (horizon + moonR * 1.3f - h * 0.30f) * moonT

        // 하늘·빛·별
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom), startY = 0f, endY = horizon))
            drawRect(sky.bottom, topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon))
            val sunUp = sin(PI.toFloat() * sunT)
            if (sunT > 0f && sunT < 1f) {
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFD9A0).copy(alpha = 0.55f * sunUp), Color.Transparent), Offset(sunX, sunY), sunR * 3f),
                    radius = sunR * 3f,
                    center = Offset(sunX, sunY)
                )
            }
            val starAlpha = part(t, 0.56f, 0.76f)
            if (starAlpha > 0f) {
                Stars.forEach { (sx, sy, phase) ->
                    val twinkle = 0.55f + 0.45f * sin(phase + t * 18f)
                    drawCircle(Cream.copy(alpha = starAlpha * twinkle), radius = 1.6.dp.toPx() * (0.7f + 0.6f * ((phase * 7f) % 1f)), center = Offset(sx * size.width, sy * size.height))
                }
            }
            if (moonT > 0f) {
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFFFF1C9).copy(alpha = 0.35f * moonT), Color.Transparent), Offset(moonX, moonY), moonR * 2.6f),
                    radius = moonR * 2.6f,
                    center = Offset(moonX, moonY)
                )
            }
        }

        // 해 — 런처 아이콘 그림 그대로(108 화폭에서 빛살 끝이 반지름 약 32).
        if (sunT > 0f && sunT < 1f) {
            val iconPx = sunR * 108f / 32f
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(with(density) { iconPx.toDp() })
                    .graphicsLayer {
                        translationX = sunX - iconPx / 2f
                        translationY = sunY - iconPx / 2f
                    }
            )
        }

        // 달 — 잠든 얼굴(해의 웃는 얼굴과 짝).
        if (moonT > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(moonX, moonY)
                drawCircle(Color(0xFFFFF1C9), radius = moonR, center = c)
                drawCircle(Color(0xFFF1DFA8), radius = moonR * 0.16f, center = c + Offset(moonR * 0.42f, -moonR * 0.38f))
                drawCircle(Color(0xFFF1DFA8), radius = moonR * 0.10f, center = c + Offset(-moonR * 0.48f, -moonR * 0.46f))
                drawCircle(Cheek.copy(alpha = 0.7f), radius = moonR * 0.13f, center = c + Offset(-moonR * 0.48f, moonR * 0.24f))
                drawCircle(Cheek.copy(alpha = 0.7f), radius = moonR * 0.13f, center = c + Offset(moonR * 0.48f, moonR * 0.24f))
                val stroke = Stroke(width = moonR * 0.09f, cap = StrokeCap.Round)
                // 감은 눈(아래로 둥근 선)과 작은 입.
                listOf(-0.30f, 0.30f).forEach { ex ->
                    val eye = Path().apply {
                        moveTo(c.x + moonR * (ex - 0.14f), c.y)
                        quadraticTo(c.x + moonR * ex, c.y + moonR * 0.14f, c.x + moonR * (ex + 0.14f), c.y)
                    }
                    drawPath(eye, MoonFace, style = stroke)
                }
                val mouth = Path().apply {
                    moveTo(c.x - moonR * 0.08f, c.y + moonR * 0.30f)
                    quadraticTo(c.x, c.y + moonR * 0.38f, c.x + moonR * 0.08f, c.y + moonR * 0.30f)
                }
                drawPath(mouth, MoonFace, style = stroke)
            }
        }

        // 언덕 두 겹. 해와 달이 이 뒤로 들고 납니다.
        Canvas(Modifier.fillMaxSize()) {
            val back = Path().apply {
                moveTo(0f, horizon - h * 0.01f)
                cubicTo(w * 0.25f, horizon - h * 0.06f, w * 0.45f, horizon + h * 0.01f, w * 0.62f, horizon - h * 0.025f)
                cubicTo(w * 0.78f, horizon - h * 0.055f, w * 0.92f, horizon - h * 0.02f, w, horizon - h * 0.035f)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(back, sky.hillBack)
            val front = Path().apply {
                moveTo(0f, horizon + h * 0.05f)
                cubicTo(w * 0.22f, horizon + h * 0.015f, w * 0.40f, horizon + h * 0.055f, w * 0.58f, horizon + h * 0.045f)
                cubicTo(w * 0.78f, horizon + h * 0.03f, w * 0.90f, horizon + h * 0.01f, w, horizon + h * 0.03f)
                lineTo(w, h); lineTo(0f, h); close()
            }
            drawPath(front, sky.hillFront)
        }

        // 이름이 한 글자씩 아래에서 올라오며 나타납니다(밤이 된 뒤).
        val title = "오늘의 글귀"
        Row(Modifier.align(Alignment.TopCenter).offset(y = with(density) { (h * 0.30f + moonR * 1.55f).toDp() })) {
            title.forEachIndexed { index, ch ->
                val a = ((t - 0.74f) / 0.18f * title.length - index).coerceIn(0f, 1f)
                Text(
                    text = ch.toString(),
                    style = TextStyle(color = Cream, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
                    modifier = Modifier.graphicsLayer {
                        alpha = a
                        translationY = with(density) { 10.dp.toPx() } * (1f - easeOut(a))
                    }
                )
            }
        }

        Text(
            text = "좋은 말을 곁에 두는 하루",
            style = TextStyle(color = Cream, fontSize = 14.sp, letterSpacing = 1.sp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 56.dp)
                .graphicsLayer { alpha = 0.75f * easeOut(part(t, 0.82f, 1f)) }
        )

        // 휴대폰 시작 화면과 같은 한 빛의 막. 처음 [HOLD_FRACTION] 동안 걷혀 장면이 드러납니다.
        val veil = 1f - part(p, 0f, HOLD_FRACTION)
        if (veil > 0f) Box(Modifier.fillMaxSize().background(startColor.copy(alpha = veil)))
    }
}

/**
 * 짙은 바탕 위라 상태 막대 글자를 밝게 둡니다.
 *
 * 앱 테마도 그릴 때마다(SideEffect) 글자색을 정하므로, 같은 SideEffect로 그 뒤에 덮어씁니다. 걷힐 때는 테마가 원하는 색
 * ([LocalDarkTheme] — 이 장면은 테마 안에 놓입니다)으로 돌려 놓습니다. 테마가 다시 그리기를 기다리면 잠깐 엇갈립니다.
 */
@Composable
private fun LightStatusIcons() {
    val view = LocalView.current
    if (view.isInEditMode) return
    val dark = LocalDarkTheme.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
    }
    DisposableEffect(view, dark) {
        onDispose {
            val window = view.context.findActivity()?.window
            if (window != null) WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
