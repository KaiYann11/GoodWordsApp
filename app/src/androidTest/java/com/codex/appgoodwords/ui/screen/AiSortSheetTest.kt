package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** 담기·나중에·원문만 두기는 굴리는 칸 밖(늘 보이는 아래)에 있어 performScrollTo 없이 누릅니다(굴리는 부모가 없으면 실패). */
class AiSortSheetTest {
    @get:Rule val compose = createComposeRule()
    private val state = mutableStateOf(AiSortState(status = AiSortStatus.READY, proposals = listOf(
        AiSortProposal(AiSortKind.QUOTE, body = "작은 습관"), AiSortProposal(AiSortKind.TODO, title = "책 반납"))))
    private var applied: AiSortPlan? = null
    private var later = false
    private var discarded = false
    private var retried = false
    private var classified: ContentType? = null

    private fun show() {
        compose.setContent { AppGoodWordsTheme {
            AiSortReview(state.value, "공유된 원문", onChange = { index, proposal ->
                state.value = state.value.copy(proposals = state.value.proposals.mapIndexed { at, old -> if (at == index) proposal else old })
            }, onKeepOriginal = { state.value = state.value.copy(keepOriginal = it) },
                onApply = { applied = it }, onLater = { later = true }, onDiscard = { discarded = true },
                onRetry = { retried = true }, onClassify = { classified = it })
        } }
    }

    @Test fun waitingShowsProgressAndLaterWithoutCallingAiAgain() {
        state.value = AiSortState(status = AiSortStatus.WAITING)
        show()
        compose.onNodeWithText("몇 초에서 몇십 초 걸릴 수 있습니다").assertIsDisplayed()
        compose.onNodeWithText("인터넷 연결과 분석 시작을 기다리고 있습니다.").assertIsDisplayed()
        compose.onNodeWithTag(aiSortLaterTag).performClick()
        assertTrue(later)
        assertFalse(retried)
        compose.onNodeWithTag(aiSortApplyTag).assertDoesNotExist()
    }

    @Test fun runningShowsProgressAndCanBeLeft() {
        state.value = AiSortState(status = AiSortStatus.RUNNING)
        show()
        compose.onNodeWithText("AI로 정리 · 분석 중").assertIsDisplayed()
        compose.onNodeWithTag(aiSortLaterTag).performClick()
        assertTrue(later)
    }

    @Test fun selectionControlsCountAndDeletionPlan() {
        show()
        compose.onNodeWithTag(aiSortSelectedTag(0)).performClick()
        compose.onNodeWithText("1개 담기").assertIsDisplayed()
        // 원문이 지워진다는 말은 굴리지 않아도 담기 단추 위에 보여야 합니다.
        compose.onNodeWithText("담으면 원문은 임시저장소에서 지워집니다", substring = true).assertIsDisplayed()
        compose.onNodeWithText("원문도 임시저장소에 남기기").assertIsDisplayed()
        compose.onNodeWithTag(aiSortApplyTag).performClick()
        assertEquals(1, applied!!.proposals.size)
        assertEquals(AiSortKind.TODO, applied!!.proposals.single().kind)
        assertTrue(applied!!.deleteOriginal)
        assertNull(applied!!.inheritIndex)
    }

    @Test fun kindCanBeEditedAndAppliedPlanUsesEditedKind() {
        show()
        compose.onNodeWithTag(aiSortEditTag(0)).performClick()
        compose.onNodeWithTag(aiSortKindTag).performClick()
        compose.onNodeWithText("메모", useUnmergedTree = true).performClick()
        compose.onNodeWithText("고치기", useUnmergedTree = true).performClick()
        compose.onNodeWithTag(aiSortApplyTag).performClick()
        assertEquals(AiSortKind.MEMO, applied!!.proposals.first().kind)
        assertEquals(0, applied!!.inheritIndex)
        assertFalse(applied!!.deleteOriginal)
    }

    @Test fun deselectingEverythingDisablesApplyAndOriginalOnlyDoesNotApply() {
        show()
        compose.onNodeWithTag(aiSortSelectedTag(0)).performClick()
        compose.onNodeWithTag(aiSortSelectedTag(1)).performScrollTo().performClick()
        compose.onNodeWithTag(aiSortApplyTag).assertIsNotEnabled()
        compose.onNodeWithText("0개 담기").assertExists()
        compose.onNodeWithTag(aiSortDiscardTag).performClick()
        assertTrue(discarded)
        assertNull(applied)
    }

    @Test fun failureKeepsAnswerAndExposesOnlyExplicitRetryAndManualClassification() {
        state.value = AiSortState(status = AiSortStatus.FAILED, error = "읽지 못했습니다", rawAnswer = "받은 답은 남습니다")
        show()
        compose.onNodeWithText("받은 답은 남습니다").assertIsDisplayed()
        compose.onNodeWithTag(aiSortRetryTag).performScrollTo().performClick()
        assertTrue(retried)
        compose.onNodeWithText("직접 분류").performClick()
        compose.onNodeWithText("메모").performClick()
        assertEquals(ContentType.MEMO, classified)
        compose.onNodeWithTag(aiSortDiscardTag).performClick()
        assertTrue(discarded)
    }

    @Test fun bookQuoteShowsProgressAndReviewLinksThatCanBeTurnedOff() {
        val book = BookEntity(syncId = "book", title = "아주 작은 습관의 힘", currentPage = 40, totalPages = 300)
        state.value = AiSortState(status = AiSortStatus.READY, proposals = listOf(
            AiSortProposal(AiSortKind.BOOK_QUOTE, body = "습관은 복리다", bookSyncId = "book", bookTitle = book.title, page = 57)))
        compose.setContent { AppGoodWordsTheme {
            AiSortReview(state.value, "공유된 원문", books = listOf(book), onChange = { index, proposal ->
                state.value = state.value.copy(proposals = state.value.proposals.mapIndexed { at, old -> if (at == index) proposal else old })
            }, onKeepOriginal = {}, onApply = { applied = it }, onLater = {}, onDiscard = {}, onRetry = {}, onClassify = {})
        } }
        compose.onNodeWithText("진도도 57쪽으로 (지금 40쪽)").assertIsDisplayed()
        compose.onNodeWithText("독후감에도 붙이기").assertIsDisplayed()
        compose.onNodeWithTag(aiSortReviewTag(0)).performClick()
        compose.onNodeWithTag(aiSortApplyTag).performClick()
        val p = applied!!.proposals.single()
        assertTrue(p.linkProgress)
        assertFalse(p.addToReview)
    }

    @Test fun anEarlierPageSaysProgressStays() {
        val book = BookEntity(syncId = "book", title = "책", currentPage = 80)
        state.value = AiSortState(status = AiSortStatus.READY, proposals = listOf(
            AiSortProposal(AiSortKind.BOOK_QUOTE, body = "앞 문장", bookSyncId = "book", bookTitle = "책", page = 12)))
        compose.setContent { AppGoodWordsTheme {
            AiSortReview(state.value, "원문", books = listOf(book), onChange = { _, _ -> }, onKeepOriginal = {},
                onApply = {}, onLater = {}, onDiscard = {}, onRetry = {}, onClassify = {})
        } }
        compose.onNodeWithText("진도는 그대로 (지금 80쪽)").assertIsDisplayed()
        compose.onNodeWithTag(aiSortProgressTag(0)).assertDoesNotExist()
    }
}
