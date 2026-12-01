package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class AiTalkSheetTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf(AiTalkState(input = "오늘 도서관에서 읽은 긴 문장을 메모로 담고 저녁에 느낀 기분도 남기고 싶어요.",
        status = AiTalkStatus.READY, actions = listOf(AiTalkAction(AiTalkKind.ADD, proposal = AiSortProposal(AiSortKind.MEMO, body = "도서관에서 생각한 내용")))))
    private var applied = false
    private var later = false
    private var retry = false
    private fun show(snapshot: AppDataSnapshot? = null, apply: () -> Unit = { applied = true }) {
        compose.setContent { AppGoodWordsTheme {
            AiTalkReview(state.value, snapshot, listOf("이번 주에 3번 기록했어요."), false,
                onChange = { state.value = state.value.copy(actions = it) }, onApply = apply,
                onLater = { later = true }, onCancel = {}, onRetry = { retry = true }, onMemo = {}, onUndo = {})
        } }
    }
    @Test fun selectionControlsExecutionCountAndQuestionIsVisible() {
        show()
        compose.onNodeWithText("이번 주에 3번 기록했어요.").assertExists()
        compose.onNodeWithTag("ai_talk_selected_0").performScrollTo().performClick()
        compose.onNodeWithText("0개 실행").assertExists()
        compose.onNodeWithTag("ai_talk_apply").assertIsNotEnabled()
        assertFalse(applied)
    }
    @Test fun runningCanBeLeftWithoutRetry() {
        state.value = state.value.copy(status = AiTalkStatus.RUNNING)
        show()
        compose.onNodeWithText("나중에").performClick()
        assertTrue(later); assertFalse(retry); assertFalse(applied)
    }
    @Test fun failedKeepsInputAndRawAnswer() {
        state.value = state.value.copy(status = AiTalkStatus.FAILED, raw = "형식 밖에 있는 긴 답도 남깁니다.", error = "읽지 못했습니다")
        show()
        compose.onNodeWithText(state.value.input).assertExists()
        compose.onNodeWithText(state.value.raw).assertExists()
        compose.onNodeWithText("다시 묻기").performScrollTo().performClick()
        assertTrue(retry); assertFalse(applied)
    }
    @Test fun ambiguousTargetRequiresExplicitSelection() {
        state.value = state.value.copy(actions = listOf(AiTalkAction(AiTalkKind.ROUTINE_CHECK, name = "운동",
            date = LocalDate.now().toString(), selected = false)))
        val snapshot = AppDataSnapshot(emptyList(), emptyList(), listOf(RoutineEntity(syncId = "a", title = "아침 운동"),
            RoutineEntity(syncId = "b", title = "저녁 운동")), emptyList(), emptyList(), ReminderSettings())
        show(snapshot)
        compose.onNodeWithTag("ai_talk_apply").assertIsNotEnabled()
        compose.onNodeWithTag("ai_talk_edit_0").performScrollTo().performClick()
        compose.onNodeWithText("저녁 운동").performScrollTo().performClick()
        compose.onNodeWithText("확인").performClick()
        assertEquals("b", state.value.actions.single().target)
        compose.onNodeWithText("1개 실행").assertExists()
    }
    @Test fun diaryLockIsRequestedBeforeExecutionAndFailureOffersExclusion() {
        var success: (() -> Unit)? = null
        var failure: (() -> Unit)? = null
        var offered = false
        show(apply = {
            AiTalkApproval.request(true, { ok, no -> success = ok; failure = no }, { applied = it }, { offered = true })
        })
        compose.onNodeWithTag("ai_talk_apply").performClick()
        assertNotNull(success); assertFalse(applied)
        compose.runOnIdle { failure!!() }
        assertTrue(offered); assertFalse(applied)
        compose.runOnIdle { success!!() }
        assertTrue(applied)
    }
}
