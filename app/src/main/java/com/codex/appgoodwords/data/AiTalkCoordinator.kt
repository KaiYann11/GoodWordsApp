package com.codex.appgoodwords.data

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.codex.appgoodwords.work.AiTalkWorker
import com.codex.appgoodwords.work.AppNotifications
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AiTalkCoordinator(private val c: AppContainer) {
    private val mutex = Mutex()
    private val store get() = c.settingsStore
    private val executor get() = AiTalkExecutor(c.database, c.repository) { c.syncCoordinator.currentSnapshot() }
    suspend fun state(id: String) = store.aiTalkStatesFlow.first().firstOrNull { it.id == id }
    suspend fun update(id: String, change: (AiTalkState) -> AiTalkState) {
        store.updateAiTalkStates { list -> list.map { if (it.id == id) change(it).copy(updatedAt = System.currentTimeMillis()) else it } }
    }
    suspend fun start(input: String): String = mutex.withLock {
        require(input.isNotBlank())
        val state = AiTalkState(input = input.trim().take(6000))
        store.updateAiTalkStates { old ->
            val retained = AiTalk.prune(old, System.currentTimeMillis()).take(AiTalk.MAX_STATES)
            check(retained.size < AiTalk.MAX_STATES) { "이전 요청을 검토하거나 취소해 주세요." }
            listOf(state) + retained
        }
        enqueue(state)
        state.id
    }
    suspend fun prune() = mutex.withLock { store.updateAiTalkStates { AiTalk.prune(it, System.currentTimeMillis()) } }
    private fun enqueue(s: AiTalkState) {
        val builder = OneTimeWorkRequestBuilder<AiTalkWorker>().setInputData(workDataOf("id" to s.id))
            .setConstraints(c.reminderScheduler.connectedConstraints())
        with(c.reminderScheduler) { builder.expedited() }
        WorkManager.getInstance(c.appContext).enqueueUniqueWork("ai_talk_${s.id}", ExistingWorkPolicy.KEEP, builder.build())
    }
    suspend fun retry(id: String): String? = mutex.withLock {
        val s = state(id) ?: return@withLock null
        check(s.status == AiTalkStatus.FAILED && s.undoAfter.isBlank())
        // 새 작업 이름을 쓰므로 아직 종료 중인 이전 Worker와 KEEP가 부딪히지 않습니다.
        val next = s.copy(id = java.util.UUID.randomUUID().toString(), status = AiTalkStatus.WAITING, error = "")
        store.updateAiTalkStates { it.map { old -> if (old.id == id) next else old } }
        enqueue(next)
        next.id
    }
    suspend fun resume(id: String) = mutex.withLock {
        val s = state(id) ?: return@withLock
        if (s.status == AiTalkStatus.WAITING) enqueue(s)
        if (s.status == AiTalkStatus.APPLYING) {
            if (s.undoAfter.isBlank()) update(id) { it.copy(status = AiTalkStatus.READY) }
            else if (executor.committed(s)) {
                afterChange()
                update(id) { it.copy(status = AiTalkStatus.APPLIED) }
            } else update(id) { it.copy(status = AiTalkStatus.FAILED,
                error = "실행 도중 앱이 닫혔고 기록이 달라졌습니다. 중복 실행을 막았습니다. 기록을 확인해 주세요.") }
        }
    }
    suspend fun edit(id: String, actions: List<AiTalkAction>) = mutex.withLock {
        update(id) { if (it.status == AiTalkStatus.READY) it.copy(actions = actions.take(AiTalk.MAX_ACTIONS)) else it }
    }
    suspend fun memo(id: String) = mutex.withLock {
        update(id) { s -> if (s.status == AiTalkStatus.FAILED && s.undoAfter.isBlank()) s.copy(status = AiTalkStatus.READY,
            error = "", actions = listOf(AiTalkAction(AiTalkKind.ADD, proposal = AiSortProposal(kind = AiSortKind.MEMO, body = s.input)))) else s }
    }
    suspend fun discard(id: String) = mutex.withLock {
        check(state(id)?.status != AiTalkStatus.APPLYING)
        store.updateAiTalkStates { it.filterNot { s -> s.id == id } }
        WorkManager.getInstance(c.appContext).cancelUniqueWork("ai_talk_$id")
        AppNotifications.cancelAiTalk(c.appContext, id)
    }
    suspend fun apply(id: String, diaryUnlocked: Boolean): Int = mutex.withLock {
        val s = state(id) ?: return@withLock 0
        if (s.status != AiTalkStatus.READY || s.undoAfter.isNotBlank()) return@withLock 0
        if (s.actions.any { it.selected && it.kind == AiTalkKind.DIARY_APPEND } && store.diaryLockEnabledFlow.first())
            check(diaryUnlocked) { "일기 잠금을 먼저 확인해 주세요." }
        withContext(NonCancellable) {
            update(id) { it.copy(status = AiTalkStatus.APPLYING) }
            val count = try {
                executor.apply(s) { before, after -> update(id) { it.copy(undoBefore = before, undoAfter = after) } }
            } catch (failure: Exception) {
                update(id) { it.copy(status = AiTalkStatus.READY, undoBefore = "", undoAfter = "") }
                throw failure
            }
            // 커밋 뒤에는 예약 오류가 재실행으로 이어지지 않습니다.
            afterChange()
            update(id) { it.copy(status = AiTalkStatus.APPLIED) }
            AppNotifications.cancelAiTalk(c.appContext, id)
            count
        }
    }
    suspend fun undo(id: String) = mutex.withLock {
        val s = state(id) ?: return@withLock
        if (s.status != AiTalkStatus.APPLIED) return@withLock
        withContext(NonCancellable) {
            executor.undo(s)
            update(id) { it.copy(status = AiTalkStatus.UNDONE, undoBefore = "", undoAfter = "") }
            afterChange()
        }
    }
    private suspend fun afterChange() {
        // 체크의 checkedAt·시간 기록의 loggedAt 등 지난 시각으로 새로 쓴 모든 종류를 포함합니다.
        store.requestFullPush()
        runCatching { TodoAlarmScheduler(c.appContext).syncAll(c.repository.getPendingTodoReminders()) }
    }
    suspend fun notifyReady(id: String) {
        val s = state(id) ?: return
        if (s.status in listOf(AiTalkStatus.READY, AiTalkStatus.FAILED))
            AppNotifications.showAiTalk(c.appContext, id, store.getSettings().notificationSoundEnabled)
    }
    companion object {
        private val visible = mutableSetOf<String>()
        @Synchronized fun visible(id: String, value: Boolean) { if (value) visible.add(id) else visible.remove(id) }
        @Synchronized fun isVisible(id: String) = id in visible
    }
}
