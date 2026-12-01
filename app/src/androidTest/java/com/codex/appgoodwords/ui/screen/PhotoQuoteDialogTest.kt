package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.codex.appgoodwords.data.PhotoQuotes
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class PhotoQuoteDialogTest {
    @get:Rule val compose = createComposeRule()
    private var approved: PhotoQuoteApproval? = null

    private fun w(text: String, hl: Boolean = false) = PhotoQuotes.Word(text, hl)
    private val marked = listOf(w("평범한"), w("문장입니다."), w("형광펜", true), w("친", true), w("문장.", true), w("끝"), w("문장입니다."))
    private val plain = listOf(w("첫째"), w("문장입니다."), w("둘째"), w("문장입니다."))

    private fun show(state: PhotoReadState, page: Int = 120) {
        compose.setContent { AppGoodWordsTheme { PhotoQuoteDialog(state, page, onDismiss = {}, onApprove = { approved = it }) } }
    }

    @Test fun highlightsArePickedFirstAndApprovedAsQuotes() {
        show(PhotoReadState.Done(marked))
        compose.onNodeWithTag(photoQuoteHighlightTag).assertIsOn()
        compose.onNodeWithText("1개 넣기").performClick()
        assertEquals(PhotoQuoteApproval(listOf("형광펜 친 문장."), 120, PhotoQuoteTarget.QUOTE), approved)
    }

    @Test fun turningHighlightsOffShowsEverySentenceUnpicked() {
        show(PhotoReadState.Done(marked))
        compose.onNodeWithTag(photoQuoteHighlightTag).performClick()
        compose.onNodeWithTag(photoQuoteHighlightTag).assertIsOff()
        compose.onNodeWithText("평범한 문장입니다.").assertIsDisplayed()
        compose.onNodeWithTag(photoQuoteApproveTag).assertIsNotEnabled()
    }

    @Test fun noHighlightsMeansNoSwitchAndPickingEditsAndTarget() {
        show(PhotoReadState.Done(plain))
        compose.onNodeWithTag(photoQuoteHighlightTag).assertDoesNotExist()
        compose.onNodeWithText("둘째 문장입니다.").performClick()
        compose.onNodeWithTag(photoQuoteRowTag(1)).performScrollTo()
        // 고른 문장은 고칠 수 있는 칸이 됩니다. 쪽도 바꿉니다.
        compose.onNodeWithText("둘째 문장입니다.").performTextReplacement("둘째 문장입니다!")
        compose.onNodeWithTag(photoQuotePageTag).performScrollTo().performTextReplacement("131")
        compose.onNodeWithTag(photoQuoteTargetTag(PhotoQuoteTarget.BOTH)).performScrollTo().performClick()
        compose.onNodeWithTag(photoQuoteApproveTag).performClick()
        assertEquals(PhotoQuoteApproval(listOf("둘째 문장입니다!"), 131, PhotoQuoteTarget.BOTH), approved)
    }

    @Test fun nothingReadSaysSoAndCannotApprove() {
        show(PhotoReadState.Done(emptyList()))
        compose.onNodeWithText("글자를 찾지 못했습니다", substring = true).assertIsDisplayed()
        compose.onNodeWithTag(photoQuoteApproveTag).assertIsNotEnabled()
        assertNull(approved)
    }

    @Test fun readingShowsProgress() {
        show(PhotoReadState.Reading)
        compose.onNodeWithText("글자를 읽는 중…").assertIsDisplayed()
    }
}
