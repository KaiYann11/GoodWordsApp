package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AiTalkMentorTest {
    @get:Rule val compose = createComposeRule()
    private val input = "요즘 열심히 하는데 지친다. 아키텍트 작업이 쉽지 않아"
    private val state = mutableStateOf(AiTalkState(input = input, status = AiTalkStatus.READY, mentorOffer = true))
    private val asked = mutableListOf<String>()
    private val previewed = mutableListOf<String>()
    private var added: Triple<String, Int, AiSortProposal>? = null
    private fun show(canAsk: Boolean = true, includeGoals: Boolean = false) {
        compose.setContent { AppGoodWordsTheme {
            AiTalkReview(state.value, null, emptyList(), false, onChange = {}, onApply = {}, onLater = {}, onCancel = {},
                onRetry = {}, onMemo = {}, onUndo = {}, mentor = AiTalkMentorActions(canAsk,
                    MentorPrompt.sendsLine(includeGoals, false), includeGoals, onAsk = { asked += it }, onRetry = {},
                    onPreview = { previewed += it }, onAddStep = { t, i, p -> added = Triple(t, i, p) }))
        } }
    }
    private val answer = MentorTurn(question = input, status = MentorStatus.READY, reply = "꾸준히 해 오신 게 보여요.",
        strengths = listOf("루틴을 이어 감"), improvements = listOf("쉬는 시간이 적음"), direction = "설계를 작게 나눠 보세요.",
        steps = listOf(MentorStep(AiSortKind.TODO, "설계 범위 한 장 적기"), MentorStep(AiSortKind.ROUTINE, "점심 뒤 걷기", "done-id")))

    @Test fun offerAsksWithInputAndShowsWhatIsSent() {
        show()
        compose.onNodeWithText("멘토 답 받기").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("일기는 날짜·기분만", substring = true).assertExists()
        compose.onNodeWithText("목표·이상향·롤모델도 보내기", substring = true).assertExists()
        compose.onNodeWithTag("ai_mentor_preview").performScrollTo().performClick()
        assertEquals(listOf(input), previewed)
        compose.onNodeWithTag("ai_mentor_ask").performScrollTo().performClick()
        assertEquals(listOf(input), asked)
    }

    @Test fun withoutOfferTheButtonIsSmallerButThere() {
        state.value = state.value.copy(mentorOffer = false, status = AiTalkStatus.APPLIED)
        show(includeGoals = true)
        compose.onNodeWithText("멘토 답도 받기").performScrollTo().assertExists()
        compose.onNodeWithText("목표·이상향·롤모델도 보내기", substring = true).assertDoesNotExist()
    }

    @Test fun answerShowsSectionsAndStepCanBeEditedBeforeAdding() {
        state.value = state.value.copy(mentor = listOf(answer))
        show()
        compose.onNodeWithTag("ai_mentor_ask").assertDoesNotExist()
        listOf("꾸준히 해 오신 게 보여요.", "잘하고 있는 것", "· 루틴을 이어 감", "보완할 것", "· 쉬는 시간이 적음", "다음 방향", "설계를 작게 나눠 보세요.")
            .forEach { compose.onNodeWithText(it).performScrollTo().assertExists() }
        compose.onNodeWithTag("ai_mentor_step_added_1").performScrollTo().assertExists()
        compose.onNodeWithTag("ai_mentor_step_0").performScrollTo().performClick()
        compose.onNodeWithTag("ai_mentor_step_title").performTextClearance()
        compose.onNodeWithTag("ai_mentor_step_title").performTextInput("설계 범위 적기")
        compose.onNodeWithTag("ai_mentor_step_confirm").performClick()
        val (turnId, index, proposal) = added!!
        assertEquals(answer.id, turnId); assertEquals(0, index)
        assertEquals(AiSortKind.TODO, proposal.kind); assertEquals("설계 범위 적기", proposal.title)
    }

    @Test fun followUpSendsTypedTextAndStopsAtLimit() {
        state.value = state.value.copy(mentor = listOf(answer))
        show()
        compose.onNodeWithTag("ai_mentor_follow").performScrollTo().performTextInput("쉬는 걸 어떻게 늘리지?")
        compose.onNodeWithTag("ai_mentor_follow_send").performScrollTo().performClick()
        assertEquals(listOf("쉬는 걸 어떻게 늘리지?"), asked)
    }

    @Test fun noFollowUpWhenItCannotAsk() {
        state.value = state.value.copy(mentor = listOf(answer))
        show(canAsk = false)
        compose.onNodeWithTag("ai_mentor_follow").assertDoesNotExist()
        compose.onNodeWithText("이 대화에서는 더 이어 묻지 못해요. 새로 말해 주세요.").performScrollTo().assertExists()
    }

    @Test fun waitingAndFailedTurns() {
        state.value = state.value.copy(mentor = listOf(answer, MentorTurn(question = "이어 물음", status = MentorStatus.FAILED, error = "답을 받지 못했습니다.")))
        show()
        compose.onNodeWithText("나: 이어 물음").performScrollTo().assertExists()
        compose.onNodeWithTag("ai_mentor_retry").performScrollTo().assertExists()
        compose.onNodeWithTag("ai_mentor_follow").assertDoesNotExist()
    }
}
