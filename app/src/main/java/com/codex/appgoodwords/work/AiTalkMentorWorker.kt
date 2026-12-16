package com.codex.appgoodwords.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.codex.appgoodwords.AppGoodWordsApplication
import com.codex.appgoodwords.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** 멘토 답 하나를 받습니다([MentorPrompt]). 분류([AiTalkWorker])와 같은 공급자·모델·실패 문구를 씁니다. */
class AiTalkMentorWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as AppGoodWordsApplication).container
        val id = inputData.getString("id") ?: return Result.success()
        val turnId = inputData.getString("turn") ?: return Result.success()
        val before = c.aiTalk.state(id) ?: return Result.success()
        val turn = before.mentor.firstOrNull { it.id == turnId } ?: return Result.success()
        suspend fun publish(change: (MentorTurn) -> MentorTurn) {
            c.aiTalk.updateMentor(id, turnId) { old -> if (old.status in listOf(MentorStatus.WAITING, MentorStatus.RUNNING)) change(old) else old }
            if (!AiTalkCoordinator.isVisible(id)) c.aiTalk.notifyMentor(id)
        }
        if (turn.status == MentorStatus.RUNNING) {
            publish { it.copy(status = MentorStatus.FAILED, error = "답을 받다가 멈췄습니다. 다시 받기를 눌러 주세요.") }
            return Result.success()
        }
        if (turn.status != MentorStatus.WAITING) return Result.success()
        var claimed = false
        c.aiTalk.updateMentor(id, turnId) { if (it.status == MentorStatus.WAITING) { claimed = true; it.copy(status = MentorStatus.RUNNING) } else it }
        if (!claimed) return Result.success()
        try {
            val settings = c.settingsStore.getAiFeedbackSettings()
            val model = c.aiModels.requestModel(settings)
            val context = c.growthFeedbackCoordinator.mentorContext()
            val history = before.mentor.takeWhile { it.id != turnId }
            val answer = c.aiFeedbackClient.ask(MentorPrompt.systemPrompt(), MentorPrompt.userPrompt(context, history, turn.question),
                model, settings, c.settingsStore.getServerSyncSettings())
            c.aiModels.recordAnswer(settings, answer)
            val parsed = MentorPrompt.parse(answer.text)
            publish { old ->
                parsed?.copy(id = old.id, question = old.question)
                    ?: old.copy(status = MentorStatus.FAILED, raw = answer.text.take(6000), error = "멘토 답을 읽지 못했습니다. 받은 답을 확인하거나 다시 받아 주세요.")
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { publish { it.copy(status = MentorStatus.FAILED, error = "답을 받다가 멈췄습니다. 다시 받기를 눌러 주세요.") } }
            throw cancelled
        } catch (failure: Exception) {
            // 연결 오류의 주소는 감추고 서버·공급자가 준 사유만 보여 줍니다(분류와 같음).
            val stated = failure.message?.trim()?.takeIf { it.isNotBlank() && !it.contains("://") && !it.contains(".ts.net") }
            val reason = when (failure) {
                is java.net.SocketTimeoutException -> "답을 기다리는 시간이 지났습니다."
                is java.io.IOException -> "인터넷이나 AI 서버에 연결하지 못했습니다."
                is IllegalArgumentException, is IllegalStateException -> stated ?: "답을 받지 못했습니다."
                else -> "답을 받지 못했습니다."
            }
            publish { it.copy(status = MentorStatus.FAILED, error = "$reason AI 설정·연결을 확인한 뒤 다시 받기를 눌러 주세요.") }
        }
        return Result.success()
    }
}
