package com.codex.appgoodwords

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codex.appgoodwords.data.*
import com.codex.appgoodwords.ui.screen.AiSortReview
import com.codex.appgoodwords.ui.screen.AppLockScreen
import com.codex.appgoodwords.ui.screen.AuthSession
import com.codex.appgoodwords.ui.screen.countsAsActivity
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import com.codex.appgoodwords.work.AppNotifications
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 외부에는 공유 글만 받습니다. 내 기록의 식별자로 여는 길은 비공개 ReviewActivity입니다. */
open class AiSortActivity : FragmentActivity() {
    private val model: AiSortViewModel by viewModels()
    private val token = UUID.randomUUID().toString()
    private var resumed = false
    private var unlocked by mutableStateOf(false)
    private val container get() = (application as AppGoodWordsApplication).container

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model.receive(intent, savedInstanceState?.getString("syncId"), this is AiSortReviewActivity)
        lifecycleScope.launch { model.syncId.collect { id ->
            if (resumed) AiSortCoordinator.visible(token, id.takeIf { it.isNotBlank() })
            if (id.isNotBlank()) AppNotifications.cancelAiSort(this@AiSortActivity, id)
        } }
        lifecycleScope.launch { model.empty.collect { if (it) closeWith("담을 것이 없습니다.") } }
        setContent {
            AppGoodWordsTheme {
                val lock by container.settingsStore.appLockEnabledFlow.collectAsStateWithLifecycle(initialValue = null)
                val id by model.syncId.collectAsStateWithLifecycle()
                val states by container.settingsStore.aiSortStatesFlow.collectAsStateWithLifecycle(initialValue = emptyMap())
                val items by container.repository.observeAllContent().collectAsStateWithLifecycle(initialValue = emptyList())
                val books by container.repository.observeBooks().collectAsStateWithLifecycle(initialValue = emptyList())
                val busy by model.busy.collectAsStateWithLifecycle()
                val error by model.error.collectAsStateWithLifecycle()
                val item = items.firstOrNull { it.syncId == id }
                val state = states[id]
                val allowed = lock == false || (lock == true && unlocked)
                LaunchedEffect(lock) {
                    if (lock == true) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                LaunchedEffect(allowed, id, state?.status) {
                    // 승인은 이미 받았고 DB 커밋 전후에 화면이 다시 만들어진 경우만 이어 마칩니다.
                    if (allowed && state?.status == AiSortStatus.APPLYING && !busy) apply(id, state.requestId)
                }
                // 시트에 높이(fillMaxHeight)를 주지 않습니다. 주면 시트가 제 높이를 화면 높이로 알고 위에 붙어(아래가 비어
                // 보던 앱이 밑으로 비침) 담기 단추가 잘렸습니다(1.29.0 눌러 보기). 내용만큼 아래에서 올라오고, 길면 위까지 큽니다.
                ModalBottomSheet(
                    onDismissRequest = { if (!busy) later(id, state, item?.let { it.body.ifBlank { it.title } }.orEmpty()) },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    if (!allowed) {
                        // 시트는 따로 창(대화상자)에 그려져 그 안의 LocalContext가 이 액티비티가 아닙니다. 잠금 확인
                        // (BiometricPrompt)은 FragmentActivity가 있어야 뜨므로(`AppLockScreen`) 이 액티비티를 넘겨 줍니다.
                        if (lock == true) CompositionLocalProvider(LocalContext provides this@AiSortActivity) {
                            AppLockScreen(onUnlocked = { unlocked = true })
                        }
                    } else if (state != null && item != null) {
                        Column(Modifier.countsAsActivity().navigationBarsPadding().imePadding()) {
                            if (error.isNotBlank()) Text(error, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                            if (!AppNotifications.hasNotificationPermission(this@AiSortActivity)) {
                                Text("알림이 꺼져 있습니다. 나중에 임시저장소의 ‘AI로 정리’에서 이어 볼 수 있습니다.",
                                    Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall)
                            }
                            val contentCategories = AiSort.contentCategories(items)
                            val likeGroups = AiSort.likeGroups(items)
                            AiSortReview(state, item.body.ifBlank { item.title }, books,
                                { kind -> AiSort.categoryChoices(kind, contentCategories, likeGroups) }, busy,
                                onChange = { index, proposal -> model.run {
                                    container.aiSort.edit(id, state.requestId) { current -> current.copy(
                                        proposals = current.proposals.mapIndexed { at, old -> if (at == index) proposal else old }) }
                                } },
                                onKeepOriginal = { keep -> model.run {
                                    container.aiSort.edit(id, state.requestId) { it.copy(keepOriginal = keep) }
                                } },
                                onApply = { apply(id, state.requestId) },
                                onLater = { later(id, state, item.body.ifBlank { item.title }) },
                                onDiscard = { model.run { container.aiSort.discard(id); closeWith("원문을 임시저장소에 그대로 두었습니다") } },
                                onRetry = { model.run { container.aiSort.start(id, retry = true) } },
                                onBookReview = { bookSyncId -> model.run {
                                    container.repository.classifyInboxAsBookReview(item.id, bookSyncId)
                                    container.aiSort.discard(id)
                                    closeWith("독후감에 추가했습니다. 원문은 메모에 보관했습니다.")
                                } },
                                onClassify = { kind -> model.run {
                                    container.repository.classifyInboxItem(item.id, kind)
                                    container.aiSort.discard(id)
                                    closeWith("${kind.label}에 담았습니다")
                                } }
                            )
                        }
                    } else {
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(if (busy) "원문을 임시저장소에 담고 있습니다…" else error.ifBlank { "남아 있는 제안이 없습니다. 원문은 보관함에서 확인해 주세요." })
                            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            TextButton({ finish() }, enabled = !busy) { Text("닫기") }
                        }
                    }
                }
            }
        }
    }

    /**
     * [나중에]·바깥 누르기·뒤로 가기로 창을 닫습니다. 답을 이미 받은 채로 닫으면(제안이 기다리거나 실패) 알림을 남깁니다 — 답이
     * 왔을 때 창이 앞에 있어 일꾼은 알리지 않았으므로, 여기서 남기지 않으면 미뤄 둔 제안을 알려 줄 것이 임시저장소의 작은 표시뿐입니다
     * (1.29.0 눌러 보기 — 답이 오는 순간 [나중에]를 누르면 알림이 없었음). 아직 묻는 중이면 끝날 때 일꾼이 알립니다.
     * 창이 닫힌 뒤에도 끝나도록 앱 범위에서 겁니다.
     */
    private fun later(id: String, state: AiSortState?, preview: String) {
        if (id.isNotBlank() && state != null && (state.status == AiSortStatus.READY || state.status == AiSortStatus.FAILED)) {
            val app = application as AppGoodWordsApplication
            app.applicationScope.launch {
                val store = app.container.settingsStore
                AppNotifications.showAiSort(app, id, state, preview, store.getSettings().notificationSoundEnabled, store.appLockEnabledFlow.first())
            }
        }
        finish()
    }

    private fun apply(id: String, requestId: String) {
        model.run {
            val count = container.aiSort.apply(id, requestId)
            closeWith(if (count > 0) "${count}개 담았습니다" else "이미 담은 글입니다")
        }
    }

    private fun closeWith(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        model.receive(intent, null, this is AiSortReviewActivity, force = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        model.syncId.value.takeIf { it.isNotBlank() }?.let { outState.putString("syncId", it) }
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        AiSortCoordinator.visible(token, model.syncId.value.takeIf { it.isNotBlank() })
    }

    /**
     * 앞에 없다고 알리는 것은 onPause에서 합니다. 닫은(finish) 반투명 창의 onStop은 뒤 화면이 한가해질 때까지 10초쯤 늦게
     * 오기도 해서, 그 사이에 분석이 끝나면 일꾼이 창이 아직 앞에 있다고 보고 알림을 건너뛰었습니다(1.29.0 눌러 보기 —
     * [나중에] 뒤에 알림이 오지 않음). 잠금을 푼 것은 잠금 확인 창이 이 창을 잠시 가리는 것(onPause)으로 잃지 않게 onStop에서만 거둡니다.
     */
    override fun onPause() {
        resumed = false
        AiSortCoordinator.visible(token, null)
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        // 조금 전 앱이나 다른 창에서 인증했으면(3분 안) 다시 묻지 않습니다(2026-12-16).
        if (AuthSession.isValid()) unlocked = true
    }

    override fun onStop() {
        unlocked = false
        super.onStop()
    }

    companion object {
        fun openIntent(context: Context, syncId: String, startIfMissing: Boolean = false): Intent =
            Intent(context, AiSortReviewActivity::class.java).apply {
                data = Uri.parse("appgoodwords://ai-sort/$syncId")
                putExtra("syncId", syncId)
                putExtra("startIfMissing", startIfMissing)
                addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            }
    }
}

class AiSortReviewActivity : AiSortActivity()

/** 화면 회전 중에도 원문 저장·한 번의 담기를 이어 갑니다. 인증 성공 상태는 여기에 보관하지 않습니다. */
class AiSortViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as AppGoodWordsApplication).container
    val syncId = MutableStateFlow("")
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow("")
    val empty = MutableStateFlow(false)
    private var received = false

    fun receive(intent: Intent?, restoredId: String?, internal: Boolean, force: Boolean = false) {
        if (received && !force) return
        if (busy.value) {
            viewModelScope.launch { busy.first { !it }; receive(intent, restoredId, internal, force) }
            return
        }
        received = true
        run {
            val existingId = restoredId ?: if (internal) intent?.getStringExtra("syncId") else null
            if (!existingId.isNullOrBlank()) {
                syncId.value = existingId
                if (restoredId == null && internal && intent?.getBooleanExtra("startIfMissing", false) == true) container.aiSort.start(existingId)
                return@run
            }
            val draft = when (intent?.action) {
                Intent.ACTION_SEND -> SharedText.toDraft(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(), intent.getStringExtra(Intent.EXTRA_SUBJECT))
                Intent.ACTION_PROCESS_TEXT -> SharedText.toDraft(intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString())
                else -> null
            }
            if (draft == null) {
                empty.value = true
                return@run
            }
            // PROCESS_TEXT 결과는 돌려주지 않습니다. 상대 앱의 선택한 글이 바뀌면 안 됩니다.
            val saved = container.repository.saveSharedContent(draft)
            syncId.value = saved.syncId
            container.aiSort.start(saved.syncId)
        }
    }

    fun run(action: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        error.value = ""
        viewModelScope.launch {
            try {
                // 원문/승인을 저장하는 도중 화면이 닫혀도 완료합니다. AI 호출은 여기서 하지 않습니다.
                withContext(NonCancellable) { action() }
            } catch (failure: Exception) {
                error.value = "처리하지 못했습니다. 원문과 제안을 확인한 뒤 다시 시도해 주세요."
            } finally {
                busy.value = false
            }
        }
    }
}
