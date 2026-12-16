package com.codex.appgoodwords.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.codex.appgoodwords.AppGoodWordsApplication
import com.codex.appgoodwords.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AiTalkWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as AppGoodWordsApplication).container
        val id = inputData.getString("id") ?: return Result.success()
        val before = c.aiTalk.state(id) ?: return Result.success()
        suspend fun publish(s: AiTalkState) {
            c.aiTalk.update(id) { old -> if (old.status in listOf(AiTalkStatus.WAITING, AiTalkStatus.RUNNING)) s else old }
            if (!AiTalkCoordinator.isVisible(id)) c.aiTalk.notifyReady(id)
        }
        if (before.status == AiTalkStatus.RUNNING) {
            publish(before.copy(status = AiTalkStatus.FAILED, error = "분석이 중단되었습니다. 다시 묻기를 눌러 주세요."))
            return Result.success()
        }
        if (before.status != AiTalkStatus.WAITING) return Result.success()
        var claimed = false
        c.aiTalk.update(id) { if (it.status == AiTalkStatus.WAITING) { claimed = true; it.copy(status = AiTalkStatus.RUNNING) } else it }
        if (!claimed) return Result.success()
        try {
            val settings = c.settingsStore.getAiFeedbackSettings()
            val model = c.aiModels.requestModel(settings)
            val answer = c.aiFeedbackClient.ask(AiTalk.systemPrompt(), AiTalk.userPrompt(before.input, LocalDate.parse(before.today)),
                model, settings, c.settingsStore.getServerSyncSettings())
            c.aiModels.recordAnswer(settings, answer)
            val parsed = AiTalk.parse(answer.text)
            val snapshot = c.syncCoordinator.currentSnapshot()
            publish(before.copy(status = parsed.status, summary = parsed.summary, raw = parsed.raw, error = parsed.error,
                actions = parsed.actions.map { AiTalk.match(it, snapshot, LocalDate.now()) }, questions = parsed.questions,
                mentorOffer = parsed.mentorOffer))
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { publish(before.copy(status = AiTalkStatus.FAILED, error = "분석이 중단되었습니다. 다시 묻기를 눌러 주세요.")) }
            throw cancelled
        } catch (failure: Exception) {
            // 연결 오류에는 서버 주소가 들어 있어 감추고, 서버·공급자가 준 사유(한도·열쇠·시간 초과)와 설정 안내는 보여 줍니다(1.29.0과 같음).
            val stated = failure.message?.trim()?.takeIf { it.isNotBlank() && !it.contains("://") && !it.contains(".ts.net") }
            val reason = when (failure) {
                is java.net.SocketTimeoutException -> "답을 기다리는 시간이 지났습니다."
                is java.io.IOException -> "인터넷이나 AI 서버에 연결하지 못했습니다."
                is IllegalArgumentException, is IllegalStateException -> stated ?: "답을 받지 못했습니다."
                else -> "답을 받지 못했습니다."
            }
            publish(before.copy(status = AiTalkStatus.FAILED, error = "$reason AI 설정·연결을 확인한 뒤 다시 묻기를 눌러 주세요."))
        }
        return Result.success()
    }
}
