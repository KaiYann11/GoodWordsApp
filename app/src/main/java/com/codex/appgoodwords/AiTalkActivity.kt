package com.codex.appgoodwords

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.codex.appgoodwords.data.*
import com.codex.appgoodwords.ui.screen.*
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import com.codex.appgoodwords.work.AppNotifications
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

class AiTalkActivity : FragmentActivity() {
    private val container get() = (application as AppGoodWordsApplication).container
    private var requestId by mutableStateOf("")
    private var resumed = false
    private var busy by mutableStateOf(false)
    private var error by mutableStateOf("")
    private fun select(id: String) {
        AiTalkCoordinator.visible(requestId, false)
        requestId = id
        if (resumed) AiTalkCoordinator.visible(id, true)
        AppNotifications.cancelAiTalk(this, id)
    }
    private fun runTask(task: suspend () -> Unit) {
        if (busy) return
        lifecycleScope.launch {
            busy = true; error = ""
            try { task() } catch (_: Exception) { error = "처리하지 못했습니다. 기록이나 선택한 내용을 확인해 주세요." }
            finally { busy = false }
        }
    }
    private fun later() {
        if (busy) return
        val id = requestId
        AiTalkCoordinator.visible(id, false)
        lifecycleScope.launch { container.aiTalk.notifyReady(id); finish() }
    }
    override fun onResume() { super.onResume(); resumed = true; AiTalkCoordinator.visible(requestId, true) }
    override fun onPause() { resumed = false; AiTalkCoordinator.visible(requestId, false); super.onPause() }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("requestId", requestId); super.onSaveInstanceState(outState) }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        select(savedInstanceState?.getString("requestId") ?: intent.getStringExtra("requestId").orEmpty())
        // 열 때마다 되돌릴 시간이 지난 실행을 치웁니다(되돌리기 기록에 기록의 사본이 있음).
        lifecycleScope.launch { runCatching { container.aiTalk.prune() } }
        setContent {
            AppGoodWordsTheme {
                val states by container.settingsStore.aiTalkStatesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
                val lock by container.settingsStore.appLockEnabledFlow.collectAsStateWithLifecycle(initialValue = null)
                // 조금 전 앱이나 다른 창에서 인증했으면(3분 안) 다시 묻지 않습니다(2026-12-16). 저장해 두지 않습니다(rememberSaveable 아님):
                // 앱이 거둬졌다 되살아날 때 "풀림"이 따라오면 잠금을 건너뜁니다. 화면을 돌릴 때는 방금 인증한 것이 살아 있어 묻지 않습니다.
                var unlocked by remember { mutableStateOf(AuthSession.isValid()) }
                var input by rememberSaveable { mutableStateOf("") }
                var snapshot by remember { mutableStateOf<AppDataSnapshot?>(null) }
                var answers by remember { mutableStateOf(emptyList<String>()) }
                var skipDiary by remember { mutableStateOf(false) }
                var mentorPreview by remember { mutableStateOf<String?>(null) }
                val aiSettings by container.settingsStore.aiFeedbackSettingsFlow.collectAsStateWithLifecycle(initialValue = null)
                val state = states.firstOrNull { it.id == requestId }
                val allowed = lock == false || (lock == true && unlocked)
                // 앱 잠금을 켰을 때만 화면 캡처를 막습니다(1.29.0 'AI로 정리'와 같음).
                LaunchedEffect(lock) {
                    if (lock == true) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                LaunchedEffect(requestId, allowed) {
                    if (allowed && requestId.isNotBlank()) {
                        container.aiTalk.resume(requestId)
                        container.aiTalk.resumeMentor(requestId)
                    }
                }
                LaunchedEffect(state, allowed) {
                    if (allowed && state?.status == AiTalkStatus.READY) {
                        val data = container.syncCoordinator.currentSnapshot()
                        snapshot = data
                        val walking = WalkRecords(data.stepCounts, data.walks, container.settingsStore.walkGoalStepsFlow.first())
                        val confirmed = container.repository.getTodayConfirmedIds()
                        answers = state.questions.map { q ->
                            AiTalkQuestions.title(q) + "\n" + AiTalkQuestions.answer(q, data, LocalDate.now(), confirmed, walking)
                        }
                    }
                }
                fun apply(diaryUnlocked: Boolean) = runTask {
                    container.aiTalk.apply(requestId, diaryUnlocked)
                    finish()
                }
                ModalBottomSheet(onDismissRequest = ::later, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                    Column(Modifier.countsAsActivity().navigationBarsPadding().consumeWindowInsets(WindowInsets.navigationBars).imePadding()) {
                        if (!allowed) {
                            if (lock == true) CompositionLocalProvider(LocalContext provides this@AiTalkActivity) {
                                AppLockScreen(onUnlocked = { unlocked = true })
                            }
                        } else {
                            if (error.isNotBlank()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                            if (state == null) {
                                Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("AI에게 말하기", style = MaterialTheme.typography.titleLarge)
                                    Text("입력한 문장과 날짜만 AI에 보냅니다. 실행 전에는 꼭 확인합니다. 고민을 적으면 멘토 답도 받을 수 있어요(누를 때만 기록을 보냅니다).")
                                    OutlinedTextField(input, { input = it.take(6000) }, minLines = 3, label = { Text("무엇을 담거나 알고 싶나요?") },
                                        placeholder = { Text("물 2L 했어, 트렌드코리아 180쪽까지 읽음, 이번 주 운동 몇 번?, 요즘 열심히 하는데 지친다") })
                                    Button(onClick = { runTask { select(container.aiTalk.start(input)) } }, enabled = input.isNotBlank() && !busy) { Text("물어보기") }
                                    states.forEach { old ->
                                        TextButton(onClick = { select(old.id) }, enabled = !busy) { Text("${old.input.take(60)} · ${when (old.status) {
                                            AiTalkStatus.APPLIED -> "실행함"; AiTalkStatus.UNDONE -> "되돌림"
                                            AiTalkStatus.READY -> "답 기다림"; AiTalkStatus.FAILED -> "확인 필요"; else -> "처리 중"
                                        }}") }
                                    }
                                }
                            } else AiTalkReview(state, snapshot, answers, busy,
                                onChange = { actions -> runTask { container.aiTalk.edit(state.id, actions) } },
                                onApply = {
                                    // 잠금 확인 콜백 안에서 실행(runTask)이 busy를 잡도록, 여기서는 busy를 잡지 않습니다.
                                    lifecycleScope.launch {
                                        val needsLock = state.actions.any { it.selected && it.kind == AiTalkKind.DIARY_APPEND } &&
                                            container.settingsStore.diaryLockEnabledFlow.first()
                                        AiTalkApproval.request(needsLock,
                                            authenticate = { success, failure -> if (AuthSession.isValid()) success() else AppLock.authenticate(this@AiTalkActivity,
                                                onUnlocked = success, onFailed = { failure() }, title = "일기 잠금 확인") },
                                            execute = { granted -> apply(granted) }, offerWithoutDiary = { skipDiary = true })
                                    }
                                }, onLater = ::later,
                                onCancel = { runTask { container.aiTalk.discard(state.id); select("") } },
                                onRetry = { runTask { container.aiTalk.retry(state.id)?.let(::select) } },
                                onMemo = { runTask { container.aiTalk.memo(state.id) } },
                                onUndo = { runTask { container.aiTalk.undo(state.id) } },
                                mentor = aiSettings?.let { ai -> AiTalkMentorActions(
                                    canAsk = container.aiTalk.canAskMentor(state),
                                    sendsLine = MentorPrompt.sendsLine(ai.includeGoals, ai.includeDiaryBody),
                                    includeGoals = ai.includeGoals,
                                    onAsk = { question -> runTask { container.aiTalk.askMentor(state.id, question) } },
                                    onRetry = { runTask { container.aiTalk.retryMentor(state.id) } },
                                    onPreview = { question -> lifecycleScope.launch {
                                        mentorPreview = runCatching { container.aiTalk.mentorPreview(state.id, question) }.getOrNull()
                                    } },
                                    onAddStep = { turnId, index, proposal -> runTask { container.aiTalk.addMentorStep(state.id, turnId, index, proposal) } }
                                ) })
                        }
                    }
                }
                mentorPreview?.let { text -> MentorPreviewDialog(text, onDismiss = { mentorPreview = null }) }
                if (skipDiary && state != null) AlertDialog(onDismissRequest = { skipDiary = false },
                    title = { Text("일기를 빼고 실행할까요?") }, text = { Text("잠금을 확인하지 못했습니다. 일기는 저장하지 않습니다.") },
                    confirmButton = { TextButton(onClick = {
                        skipDiary = false
                        runTask {
                            val actions = state.actions.map { if (it.kind == AiTalkKind.DIARY_APPEND) it.copy(selected = false) else it }
                            container.aiTalk.edit(state.id, actions)
                            if (actions.any { it.selected }) { container.aiTalk.apply(state.id, false); finish() }
                        }
                    }) { Text("일기 빼고 실행") } }, dismissButton = { TextButton(onClick = { skipDiary = false }) { Text("돌아가기") } })
            }
        }
    }
    companion object {
        fun openIntent(context: Context, id: String = "") = Intent(context, AiTalkActivity::class.java)
            .setData(Uri.parse("appgoodwords://ai-talk/$id")).putExtra("requestId", id)
    }
}
