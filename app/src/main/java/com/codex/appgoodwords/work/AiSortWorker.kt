package com.codex.appgoodwords.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.codex.appgoodwords.AppGoodWordsApplication
import com.codex.appgoodwords.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate

class AiSortWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as AppGoodWordsApplication).container
        val store = container.settingsStore
        val syncId = inputData.getString("syncId") ?: return Result.success()
        val requestId = inputData.getString("requestId") ?: return Result.success()
        val before = store.aiSortStatesFlow.first()[syncId] ?: return Result.success()
        if (before.requestId != requestId || before.status !in listOf(AiSortStatus.WAITING, AiSortStatus.RUNNING)) return Result.success()
        val item = container.repository.getContentBySyncId(syncId)
        if (item == null || item.type != ContentType.INBOX) {
            store.updateAiSortStates { it - syncId }
            return Result.success()
        }
        suspend fun publish(state: AiSortState) {
            if (container.repository.getContentBySyncId(syncId)?.type != ContentType.INBOX) {
                store.updateAiSortStates { states -> if (states[syncId]?.requestId == requestId) states - syncId else states }
                return
            }
            var kept = false
            store.updateAiSortStates { states ->
                if (states[syncId]?.requestId == requestId) {
                    kept = true
                    states + (syncId to state.copy(requestId = requestId, updatedAt = System.currentTimeMillis()))
                } else states
            }
            if (kept && !AiSortCoordinator.isVisible(syncId)) {
                AppNotifications.showAiSort(applicationContext, syncId, state, item.body.ifBlank { item.title },
                    store.getSettings().notificationSoundEnabled, store.appLockEnabledFlow.first())
            }
        }
        // WorkManager가 프로세스 종료 뒤 같은 일을 다시 실행해도 유료 요청을 다시 보내지 않습니다.
        if (before.status == AiSortStatus.RUNNING) {
            publish(before.copy(status = AiSortStatus.FAILED, error = "분석이 중단되었습니다. 다시 묻기를 눌러 주세요."))
            return Result.success()
        }
        var claimed = false
        store.updateAiSortStates { states ->
            if (states[syncId]?.requestId == requestId && states[syncId]?.status == AiSortStatus.WAITING) {
                claimed = true
                states + (syncId to before.copy(status = AiSortStatus.RUNNING, updatedAt = System.currentTimeMillis()))
            } else states
        }
        if (!claimed) return Result.success()
        try {
            val settings = store.getAiFeedbackSettings()
            val model = container.aiModels.requestModel(settings)
            val answer = container.aiFeedbackClient.ask(AiSort.systemPrompt(),
                AiSort.userPrompt(item.title, item.body, item.sourceUrl, LocalDate.now()),
                model, settings, store.getServerSyncSettings())
            container.aiModels.recordAnswer(settings, answer)
            val parsed = AiSort.parse(answer.text)
            val books = container.repository.observeBooks().first()
            val items = container.repository.observeAllContent().first()
            val categories = AiSort.contentCategories(items)
            val likeGroups = AiSort.likeGroups(items)
            publish(parsed.copy(proposals = parsed.proposals.map { AiSort.match(it, books, categories, likeGroups) },
                model = settings.reportModel(answer.model, model)))
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                publish(before.copy(status = AiSortStatus.FAILED, error = "분석이 중단되었습니다. 다시 묻기를 눌러 주세요."))
            }
            throw cancelled
        } catch (failure: Exception) {
            // 연결 오류(IOException)에는 서버 주소가 들어 있어(`AiFeedbackClient` — "연결하지 못했습니다(<주소>)") 그대로 내보내지
            // 않습니다. 서버·공급자가 돌려준 사유(`failureMessage` — 한도·열쇠·시간 초과)와 설정 안내(`require`)는 주소가 없고
            // 사용자가 무엇을 고칠지 알려 주므로 보여 줍니다. 주소처럼 보이는 것이 섞였으면 그것도 감춥니다.
            val stated = failure.message?.trim()?.takeIf { it.isNotBlank() && !it.contains("://") && !it.contains(".ts.net") }
            val reason = when (failure) {
                is java.net.SocketTimeoutException -> "답을 기다리는 시간이 지났습니다."
                is java.io.IOException -> "인터넷이나 AI 서버에 연결하지 못했습니다."
                is IllegalArgumentException -> stated ?: "앱의 AI 설정이나 서버 연결 설정을 확인해 주세요."
                is IllegalStateException -> stated ?: "AI가 답을 완성하지 못했습니다."
                else -> "AI가 답을 완성하지 못했습니다."
            }
            publish(before.copy(status = AiSortStatus.FAILED, error = "$reason 다시 묻기를 눌러 다시 시도할 수 있습니다."))
        }
        return Result.success()
    }
}
