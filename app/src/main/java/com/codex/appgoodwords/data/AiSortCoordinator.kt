package com.codex.appgoodwords.data

import androidx.lifecycle.Observer
import androidx.work.Operation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.codex.appgoodwords.work.AiSortWorker
import com.codex.appgoodwords.work.AppNotifications
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 호출·수정·승인을 직렬화하고, 검토 상태를 DataStore 한 번의 edit로 바꿉니다. */
class AiSortCoordinator(private val container: AppContainer) {
    private val mutex = Mutex()
    private val store get() = container.settingsStore
    private val context get() = container.appContext
    private val manager get() = WorkManager.getInstance(context)

    suspend fun start(syncId: String, retry: Boolean = false) = mutex.withLock {
        val item = container.repository.getContentBySyncId(syncId) ?: error("원문을 찾을 수 없습니다.")
        check(item.type == ContentType.INBOX) { "이미 정리한 글입니다." }
        val before = store.aiSortStatesFlow.first()[syncId]
        if (before != null && !(retry && before.status == AiSortStatus.FAILED)) {
            // enqueue 직전에 앱이 꺼진 경우도, 다시 열 때만 기다리던 요청을 복구합니다.
            if (before.status == AiSortStatus.WAITING) enqueue(syncId, before)
            return@withLock
        }
        if (retry) awaitOperation(manager.cancelUniqueWork(workName(syncId)))
        val state = AiSortState()
        store.updateAiSortStates { it + (syncId to state) }
        enqueue(syncId, state)
    }

    private suspend fun enqueue(syncId: String, state: AiSortState) {
        val request = OneTimeWorkRequestBuilder<AiSortWorker>()
            .setInputData(workDataOf("syncId" to syncId, "requestId" to state.requestId))
            .setConstraints(container.reminderScheduler.connectedConstraints())
        with(container.reminderScheduler) { request.expedited() }
        awaitOperation(manager.enqueueUniqueWork(workName(syncId), ExistingWorkPolicy.KEEP, request.build()))
    }

    // Operation의 LiveData를 기다립니다. 앱의 컴파일 클래스패스에는 Guava Future가 없습니다.
    private suspend fun awaitOperation(operation: Operation) = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val observer = object : Observer<Operation.State> {
                override fun onChanged(value: Operation.State) {
                    when (value) {
                        is Operation.State.SUCCESS -> {
                            operation.state.removeObserver(this)
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                        is Operation.State.FAILURE -> {
                            operation.state.removeObserver(this)
                            if (continuation.isActive) continuation.resumeWithException(IllegalStateException("분석을 예약하지 못했습니다."))
                        }
                    }
                }
            }
            operation.state.observeForever(observer)
            continuation.invokeOnCancellation {
                android.os.Handler(android.os.Looper.getMainLooper()).post { operation.state.removeObserver(observer) }
            }
        }
    }

    suspend fun edit(syncId: String, requestId: String, change: (AiSortState) -> AiSortState) = mutex.withLock {
        store.updateAiSortStates { states ->
            val state = states[syncId]
            if (state?.requestId == requestId && state.status in listOf(AiSortStatus.READY, AiSortStatus.FAILED))
                states + (syncId to change(state).copy(updatedAt = System.currentTimeMillis())) else states
        }
    }

    suspend fun discard(syncId: String) = mutex.withLock {
        store.updateAiSortStates { it - syncId }
        manager.cancelUniqueWork(workName(syncId))
        AppNotifications.cancelAiSort(context, syncId)
    }

    suspend fun apply(syncId: String, requestId: String): Int = mutex.withLock {
        val state = store.aiSortStatesFlow.first()[syncId] ?: return@withLock 0
        if (state.requestId != requestId || state.status !in listOf(AiSortStatus.READY, AiSortStatus.APPLYING)) return@withLock 0
        val plan = AiSort.plan(state.proposals, state.keepOriginal)
        check(plan.proposals.isNotEmpty()) { "담을 제안을 골라 주세요." }
        store.updateAiSortStates { it + (syncId to state.copy(status = AiSortStatus.APPLYING)) }
        val count = try {
            container.repository.applyAiSort(syncId, requestId, plan)
        } catch (failure: Exception) {
            store.updateAiSortStates { it + (syncId to state.copy(status = AiSortStatus.READY)) }
            throw failure
        }
        // DB가 이미 커밋된 뒤라 알람 예약 실패로 다시 담기를 유도하지 않습니다.
        store.updateAiSortStates { it - syncId }
        AppNotifications.cancelAiSort(context, syncId)
        runCatching { TodoAlarmScheduler(context).syncAll(container.repository.getPendingTodoReminders()) }
        count
    }

    suspend fun prune() = mutex.withLock {
        val ids = container.repository.observeAllContent().first().filter { it.type == ContentType.INBOX }.map { it.syncId }.toSet()
        store.updateAiSortStates { AiSort.prune(it, ids) }
    }

    companion object {
        fun workName(syncId: String) = "ai_sort_$syncId"
        // 여러 공유 창 중 이 원문의 창이 실제 앞에 있을 때만 알림을 생략합니다.
        private val visible = mutableMapOf<String, String>()
        @Synchronized fun visible(token: String, syncId: String?) {
            if (syncId == null) visible.remove(token) else visible[token] = syncId
        }
        @Synchronized fun isVisible(syncId: String): Boolean = syncId in visible.values
    }
}
