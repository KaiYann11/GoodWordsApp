package com.codex.appgoodwords.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * 체크 저장과 되돌리기는 취소하지 않고, 표시 중이거나 기다리는 알림만 바꿉니다.
 * 번호는 저장이 끝난 때가 아니라 누른 때에 받습니다. 늦게 끝난 옛 체크가 새 알림을 덮지 않게 합니다.
 * UI 스레드에서 사용합니다.
 */
internal class LatestCheckSnackbar(private val host: SnackbarHostState) {
    private var generation = 0L
    private var pending: Deferred<SnackbarResult>? = null

    fun begin(): Long {
        generation += 1
        pending?.cancel()
        pending = null
        host.currentSnackbarData?.dismiss()
        return generation
    }

    suspend fun show(token: Long, display: suspend () -> SnackbarResult): SnackbarResult = coroutineScope {
        if (token != generation) return@coroutineScope SnackbarResult.Dismissed
        val task = async(start = CoroutineStart.UNDISPATCHED) { display() }
        pending = task
        try {
            task.await()
        } catch (cancelled: CancellationException) {
            // 새 체크가 알림만 취소했으면 저장 쪽 호출자는 정상적으로 끝납니다.
            // 화면 자체가 사라져 부모가 취소된 경우에는 취소를 그대로 전달합니다.
            currentCoroutineContext().ensureActive()
            SnackbarResult.Dismissed
        } finally {
            if (pending === task) pending = null
        }
    }
}
