package com.codex.appgoodwords.ui.screen

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * 한 번 받은 기기 인증을 얼마 동안 믿는지(사용자가 정함, 2026-12-16).
 *
 * 마지막으로 화면을 누른 때부터 [limitMs]가 지나면 다시 묻습니다. 앱을 나가 있던 시간도 "누르지 않은 시간"으로 셉니다.
 * 누름은 아직 믿는 동안에만 시간을 늘립니다. 이미 끝났으면 누른다고 되살아나지 않습니다(그때는 다시 물어야 함).
 *
 * 시계는 밖에서 받습니다. 그래야 기기 없이 시험할 수 있습니다.
 */
class AuthWindow(val limitMs: Long) {
    /** 마지막으로 인증했거나 누른 때. 0이면 아직 한 번도 인증하지 않았습니다. */
    private var lastActiveAt = 0L

    fun authenticated(now: Long) {
        lastActiveAt = now.coerceAtLeast(1L)
    }

    fun touch(now: Long) {
        if (isValid(now)) lastActiveAt = now.coerceAtLeast(1L)
    }

    fun isValid(now: Long): Boolean = lastActiveAt != 0L && now >= lastActiveAt && now - lastActiveAt < limitMs

    fun clear() {
        lastActiveAt = 0L
    }
}

/**
 * 앱 하나가 함께 쓰는 인증(사용자가 정함, 2026-12-16 — 앱·일기·AI 창 모두).
 *
 * 앱 잠금이든 일기 열기든 AI 창이든 한 곳에서 인증하면, 3분 동안 아무것도 누르지 않기 전까지는 다른 곳도 다시 묻지 않습니다.
 * **기억은 프로세스 안에만 둡니다.** 앱을 완전히 닫았다 열면 시간과 상관없이 다시 묻습니다. 디스크에 남기면 "언제 인증했는지"를
 * 고쳐 쓰는 것만으로 잠금을 건너뛸 수 있게 됩니다.
 */
object AuthSession {
    const val IDLE_LIMIT_MS = 3 * 60 * 1000L

    private val window = AuthWindow(IDLE_LIMIT_MS)

    /** 시험이 시간을 앞당길 수 있게 열어 둡니다. 기기 부팅 뒤 흐른 시간(잠든 시간 포함)이라 시계를 바꿔도 속지 않습니다. */
    @Volatile
    internal var clock: () -> Long = { SystemClock.elapsedRealtime() }

    @Synchronized fun authenticated() = window.authenticated(clock())
    @Synchronized fun touch() = window.touch(clock())
    @Synchronized fun isValid(): Boolean = window.isValid(clock())
    @Synchronized fun clear() = window.clear()
}

/**
 * 이 안을 누르면 "아직 쓰고 있음"으로 셉니다. 누름을 가로채지는 않습니다(먼저 지켜보기만 함).
 *
 * 액티비티의 dispatchTouchEvent가 못 보는 곳(아래에서 올라오는 시트는 따로 창에 그려짐)에 붙입니다.
 */
fun Modifier.countsAsActivity(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            AuthSession.touch()
        }
    }
}
