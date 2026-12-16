package com.codex.appgoodwords.data

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.codex.appgoodwords.work.AiTalkMentorWorker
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
    /** 멘토에게 물을 수 있는지: 분류를 받은 뒤(실행·되돌린 뒤도)이고, 앞선 멘토 답을 기다리는 중이 아니며, 이어 묻기 횟수가 남았을 때. */
    fun canAskMentor(s: AiTalkState): Boolean = s.status in listOf(AiTalkStatus.READY, AiTalkStatus.FAILED, AiTalkStatus.APPLIED, AiTalkStatus.UNDONE) &&
        s.mentor.none { it.status == MentorStatus.WAITING || it.status == MentorStatus.RUNNING } && s.mentor.size < MentorPrompt.MAX_TURNS

    /** 보낼 글 그대로(미리 보기). 실제로 보내는 [MentorPrompt.chatPrompt]와 같은 함수입니다. */
    suspend fun mentorPreview(id: String, question: String): String {
        val s = state(id) ?: return ""
        return MentorPrompt.chatPrompt(c.growthFeedbackCoordinator.mentorContext(), s.mentor, question.ifBlank { s.input })
    }

    /** [멘토 답 받기]·[이어 묻기]. 첫 물음은 입력한 문장 그대로입니다. 누를 때만 기록이 나갑니다. */
    suspend fun askMentor(id: String, question: String): Boolean = mutex.withLock {
        val s = state(id) ?: return@withLock false
        val text = question.trim().take(6000)
        if (!canAskMentor(s) || text.isBlank()) return@withLock false
        val turn = MentorTurn(question = text)
        update(id) { it.copy(mentor = it.mentor + turn) }
        enqueueMentor(id, turn.id)
        true
    }

    /** 실패한 멘토 답을 같은 물음으로 다시 받습니다(마지막 것만). */
    suspend fun retryMentor(id: String): Boolean = mutex.withLock {
        val s = state(id) ?: return@withLock false
        val last = s.mentor.lastOrNull()?.takeIf { it.status == MentorStatus.FAILED } ?: return@withLock false
        val next = MentorTurn(question = last.question)
        update(id) { it.copy(mentor = it.mentor.dropLast(1) + next) }
        enqueueMentor(id, next.id)
        true
    }

    /** 앱이 닫혀 기다리던 멘토 작업이 사라졌을 때를 대비해 화면을 열 때 다시 겁니다(KEEP이라 겹치지 않음). */
    suspend fun resumeMentor(id: String) {
        state(id)?.mentor?.lastOrNull()?.takeIf { it.status == MentorStatus.WAITING }?.let { enqueueMentor(id, it.id) }
    }

    private fun enqueueMentor(id: String, turnId: String) {
        val builder = OneTimeWorkRequestBuilder<AiTalkMentorWorker>().setInputData(workDataOf("id" to id, "turn" to turnId))
            .setConstraints(c.reminderScheduler.connectedConstraints())
        with(c.reminderScheduler) { builder.expedited() }
        WorkManager.getInstance(c.appContext).enqueueUniqueWork("ai_mentor_$turnId", ExistingWorkPolicy.KEEP, builder.build())
    }

    suspend fun updateMentor(id: String, turnId: String, change: (MentorTurn) -> MentorTurn) =
        update(id) { s -> s.copy(mentor = s.mentor.map { if (it.id == turnId) change(it) else it }) }

    /**
     * 멘토가 권한 걸음을 할 일·루틴으로 담습니다. 사용자가 확인·고친 [proposal]만 씁니다.
     *
     * 담기는 'AI에게 말하기'의 실행 길([AiTalkExecutor])을 그대로 씁니다 — 한 묶음짜리 요청을 새로 만들어 실행하므로, 앱 아래의
     * '되돌리기' 스낵바와 묶음 되돌리기가 그대로 됩니다.
     */
    suspend fun addMentorStep(id: String, turnId: String, stepIndex: Int, proposal: AiSortProposal): Boolean {
        val stepState = mutex.withLock {
            val s = state(id) ?: return@withLock null
            val step = s.mentor.firstOrNull { it.id == turnId }?.steps?.getOrNull(stepIndex) ?: return@withLock null
            if (step.addedRequestId.isNotBlank() || proposal.title.isBlank()) return@withLock null
            check(proposal.kind == AiSortKind.TODO || proposal.kind == AiSortKind.ROUTINE)
            val created = AiTalkState(input = "멘토가 권한 걸음: ${proposal.title.take(80)}", status = AiTalkStatus.READY,
                actions = listOf(AiTalkAction(AiTalkKind.ADD, proposal = proposal)))
            store.updateAiTalkStates { old ->
                val retained = AiTalk.prune(old, System.currentTimeMillis()).take(AiTalk.MAX_STATES)
                check(retained.size < AiTalk.MAX_STATES) { "이전 요청을 검토하거나 취소해 주세요." }
                retained.map { if (it.id == id) it.copy(mentor = it.mentor.map { t -> if (t.id != turnId) t else
                    t.copy(steps = t.steps.mapIndexed { at, st -> if (at == stepIndex) st.copy(addedRequestId = created.id) else st }) }) else it } + created
            }
            created
        } ?: return false
        return try {
            apply(stepState.id, diaryUnlocked = false) > 0
        } catch (failure: Exception) {
            // 담지 못했으면 단추를 되살리고 만든 요청을 치웁니다.
            mutex.withLock {
                store.updateAiTalkStates { list -> list.filterNot { it.id == stepState.id }.map { if (it.id == id) it.copy(mentor = it.mentor.map { t ->
                    t.copy(steps = t.steps.map { st -> if (st.addedRequestId == stepState.id) st.copy(addedRequestId = "") else st }) }) else it } }
            }
            throw failure
        }
    }

    suspend fun notifyMentor(id: String) {
        if (state(id) != null) AppNotifications.showAiTalk(c.appContext, id, store.getSettings().notificationSoundEnabled)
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
