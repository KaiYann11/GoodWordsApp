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
import androidx.core.view.WindowCompat
import com.codex.appgoodwords.R
import kotlinx.coroutines.delay
import com.codex.appgoodwords.ui.theme.LocalDarkTheme

internal const val appSplashTag = "app_splash"

private val SplashTeal = Color(0xFF123F46)
private val SplashGlow = Color(0xFF2A6A70)
private val SplashCream = Color(0xFFFFF6E4)
private val SplashCoral = Color(0xFFFF9E7A)

/** 시작 장면의 길이. 읽기가 이보다 빨리 끝나도 장면은 끝까지 보여 줍니다(잘리면 번쩍이는 것으로 보입니다). */
private const val INTRO_MS = 1000

/** 움직이기 전에 멈춰 있는 시간. 휴대폰의 시작 화면이 걷히는 동안 같은 그림이 겹치게 합니다. */
private const val HOLD_MS = 200L

/**
 * 앱을 처음 열 때 보이는 장면(사용자가 정함, 2026-12-16 — 청록 바탕 + 떠오르는 따옴표).
 *
 * 휴대폰이 먼저 띄우는 시작 화면(`Theme.AppGoodWords.Starting` — 같은 청록 바탕에 같은 따옴표)을 그대로 이어받아,
 * 잠깐 멈춰 있다가([HOLD_MS] — 휴대폰 시작 화면이 같은 그림 위로 걷히게) 따옴표가 작아지며 위로 떠오르고, 이름이 한 글자씩
 * 나타나고, 밑줄에 빛이 한 번 지나갑니다.
 *
 * **장면이 도는 동안에는 앱 화면을 만들지 않습니다**([introDone]이 true가 된 뒤 부르는 쪽이 만듦). 홈은 처음 만들 때 한 프레임이
 * 길어, 밑에서 함께 만들면 따옴표가 멈췄다 끝으로 튀었습니다(1.42.0 에뮬레이터 녹화). 장면이 끝나 멈춘 그림 위에서 홈을 만들고,
 * 그 프레임이 지나간 뒤에야 걷습니다(걷히는 0.35초도 끊기지 않게). 잠금 여부를 읽는 중([ready] false)이면 끝난 그림으로 기다립니다.
 *
 * **기록 내용은 하나도 보이지 않습니다.** 잠금을 켠 사람도 이 장면을 봅니다.
 * 덮는 동안 누름은 이 장면이 받습니다. 보이지 않는 홈을 잘못 누르지 않게 합니다.
 * 화면을 돌리면 다시 틀지 않습니다(부르는 쪽의 [introDone]과 여기의 `settled`를 rememberSaveable로).
 */
@Composable
fun AppSplash(ready: Boolean, introDone: Boolean, onIntroDone: () -> Unit, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(if (introDone) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!introDone) {
            delay(HOLD_MS)
            progress.animateTo(1f, tween(INTRO_MS, easing = LinearEasing))
            onIntroDone()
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
        SplashScene(progress.value, modifier)
    }
}

private fun part(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

private fun easeOut(x: Float): Float = FastOutSlowInEasing.transform(x)

@Composable
private fun SplashScene(t: Float, modifier: Modifier = Modifier) {
    LightStatusIcons()
    val density = LocalDensity.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SplashTeal)
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }
            // 글자 하나하나를 접근성 나무에서 빼고 한 줄로 알립니다. 시험 표식도 이 안에 둡니다(뒤에 붙이면 함께 지워짐).
            .clearAndSetSemantics {
                contentDescription = "오늘의 글귀를 여는 중"
                testTag = appSplashTag
            }
    ) {
        // 가운데서 은은하게 번지는 빛. 평평한 바탕에 깊이를 줍니다.
        val glow = 0.35f + 0.25f * easeOut(part(t, 0f, 0.6f))
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(SplashGlow.copy(alpha = glow), Color.Transparent),
                    center = Offset(size.width / 2f, size.height / 2f - with(density) { 40.dp.toPx() }),
                    radius = size.minDimension * 0.75f
                )
            )
        }

        // 따옴표. 휴대폰의 시작 화면과 같은 크기·자리에서 시작해 작아지며 떠오릅니다.
        val rise = easeOut(part(t, 0f, 0.45f))
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.Center)
                .size(288.dp)
                .graphicsLayer {
                    val scale = 1f - 0.42f * rise
                    scaleX = scale
                    scaleY = scale
                    translationY = -with(density) { 64.dp.toPx() } * rise
                }
        )

        // 이름이 한 글자씩 아래에서 올라오며 나타납니다.
        val title = "오늘의 글귀"
        Row(Modifier.align(Alignment.Center).offset(y = 40.dp)) {
            title.forEachIndexed { index, ch ->
                // 0.3에서 0.8 사이에 첫 글자부터 차례로.
                val a = ((t - 0.3f) / 0.5f * title.length - index).coerceIn(0f, 1f)
                Text(
                    text = ch.toString(),
                    style = TextStyle(color = SplashCream, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
                    modifier = Modifier.graphicsLayer {
                        alpha = a
                        translationY = with(density) { 10.dp.toPx() } * (1f - easeOut(a))
                    }
                )
            }
        }

        // 밑줄에 빛이 왼쪽에서 오른쪽으로 한 번 지나갑니다.
        val lineIn = part(t, 0.45f, 0.6f)
        val sweep = easeOut(part(t, 0.55f, 1f))
        Canvas(
            Modifier
                .align(Alignment.Center)
                .offset(y = 84.dp)
                .size(width = 150.dp, height = 6.dp)
        ) {
            val y = size.height / 2f
            drawLine(SplashCream.copy(alpha = 0.22f * lineIn), Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            if (sweep > 0f && sweep < 1f) {
                val x = size.width * sweep
                val half = size.width * 0.28f
                drawLine(
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, SplashCoral, SplashCream, Color.Transparent),
                        startX = x - half,
                        endX = x + half
                    ),
                    Offset((x - half).coerceAtLeast(0f), y),
                    Offset((x + half).coerceAtMost(size.width), y),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        Text(
            text = "좋은 말을 곁에 두는 하루",
            style = TextStyle(color = SplashCream, fontSize = 14.sp, letterSpacing = 1.sp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 56.dp)
                .graphicsLayer { alpha = 0.7f * easeOut(part(t, 0.65f, 1f)) }
        )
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
