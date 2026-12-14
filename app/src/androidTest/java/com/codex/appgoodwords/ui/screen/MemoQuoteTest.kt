package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 노트 상세의 "글귀로"(사용자가 정함, 2026-12-14 — 문장 골라 새 글귀로, 지은이 비움; 메모로 시작해 아이디어·공부 노트로 넓힘).
 */
class MemoQuoteTest {
    @get:Rule
    val compose = createComposeRule()

    private val body = "오늘 회의가 길었다. 작은 일부터 끝내면 큰 일도 끝난다. 내일은 일찍 자자."

    @Test
    fun pickedSentencesBecomeTheQuote() {
        val saved = mutableListOf<String>()
        compose.setContent { detailScreen(onMakeQuote = { saved += it }) }

        scrollTo(hasTestTag(detailMakeQuoteTag))
        compose.onNodeWithText("루틴이나 할 일로 만들거나, 마음에 남은 문장을 골라 글귀로 담습니다.").assertIsDisplayed()
        compose.onNodeWithTag(detailMakeQuoteTag).performClick()
        // 고르기 전에는 담을 것이 없습니다.
        compose.onNodeWithTag(memoQuoteSaveTag).assertIsNotEnabled()
        compose.onNodeWithTag(memoQuoteSentenceTag(1)).performClick()
        compose.onNodeWithTag(memoQuotePreviewTag).assertTextContains("작은 일부터 끝내면 큰 일도 끝난다.", substring = true)
        compose.onNodeWithTag(memoQuoteSentenceTag(2)).performClick()
        compose.onNodeWithTag(memoQuoteSaveTag).performClick()

        // 이어진 두 문장은 쓴 그대로 한 칸 띄어 잇습니다.
        assertEquals(listOf("작은 일부터 끝내면 큰 일도 끝난다. 내일은 일찍 자자."), saved)
        compose.onNodeWithTag(memoQuoteSaveTag).assertDoesNotExist()
    }

    @Test
    fun tappingASentenceAgainLetsItGo() {
        val saved = mutableListOf<String>()
        compose.setContent { detailScreen(onMakeQuote = { saved += it }) }

        scrollTo(hasTestTag(detailMakeQuoteTag))
        compose.onNodeWithTag(detailMakeQuoteTag).performClick()
        compose.onNodeWithTag(memoQuoteSentenceTag(0)).performClick()
        compose.onNodeWithTag(memoQuoteSentenceTag(0)).performClick()
        compose.onNodeWithTag(memoQuoteSaveTag).assertIsNotEnabled()
        compose.onNodeWithText("취소").performClick()

        compose.onNodeWithTag(memoQuoteSaveTag).assertDoesNotExist()
        assertEquals(emptyList<String>(), saved)
    }

    @Test
    fun withoutTheCallbackOrWithoutABodyThereIsNoButton() {
        compose.setContent { detailScreen(onMakeQuote = null) }
        scrollTo(hasTestTag(detailMakeTodoTag))
        compose.onNodeWithTag(detailMakeQuoteTag).assertDoesNotExist()
        compose.onNodeWithText("마음에 남은 글귀를 루틴이나 할 일로 만들어 둡니다.").assertIsDisplayed()
    }

    @Test
    fun aPhotoOnlyMemoHasNothingToPick() {
        compose.setContent { detailScreen(onMakeQuote = {}, memoBody = "") }
        scrollTo(hasTestTag(detailMakeTodoTag))
        compose.onNodeWithTag(detailMakeQuoteTag).assertDoesNotExist()
    }

    @Test
    fun anIdeaAndAStudyNoteNameThemselvesInTheDialog() {
        var type by mutableStateOf(ContentType.IDEA)
        compose.setContent { detailScreen(onMakeQuote = {}, type = type) }

        scrollTo(hasTestTag(detailMakeQuoteTag))
        compose.onNodeWithTag(detailMakeQuoteTag).performClick()
        compose.onNodeWithText("문장을 눌러 고르세요. 아이디어는 그대로 두고, 고른 문장이 새 글귀로 담깁니다.").assertIsDisplayed()
        compose.onNodeWithText("취소").performClick()

        type = ContentType.CONCEPT
        compose.waitForIdle()
        scrollTo(hasTestTag(detailMakeQuoteTag))
        compose.onNodeWithTag(detailMakeQuoteTag).performClick()
        compose.onNodeWithText("문장을 눌러 고르세요. 공부 노트는 그대로 두고, 고른 문장이 새 글귀로 담깁니다.").assertIsDisplayed()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNodeWithTag(detailListTag).performScrollToNode(matcher)
    }

    @Composable
    private fun detailScreen(onMakeQuote: ((String) -> Unit)?, memoBody: String = body, type: ContentType = ContentType.MEMO) {
        DetailScreen(
            item = ContentItemEntity(id = 41, syncId = "memo-1", type = type, title = "회의 메모", body = memoBody),
            confirmedToday = false,
            onEdit = {},
            onDelete = {},
            onConfirm = {},
            onToggleFavorite = {},
            onMakeQuote = onMakeQuote
        )
    }
}
