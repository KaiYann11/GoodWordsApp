package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class InboxBookReviewDialogTest {
    @get:Rule val compose = createComposeRule()
    private val item = ContentItemEntity(type = ContentType.INBOX, title = "draft", body = "my reading notes")
    @Test fun classifySelectBookAndConfirmWithoutCallingOtherDestinations() {
        var chosen: String? = null
        compose.setContent { ClassifyInboxDialog(item, false, { error("wrong destination") }, {},
            books = listOf(BookEntity(syncId = "a", title = "Same", author = "Author A"),
                BookEntity(syncId = "b", title = "Same", author = "Author B")), onBookReview = { chosen = it }) }
        compose.onNodeWithTag("inbox_to_review").performClick()
        compose.onNodeWithTag("inbox_review_save").assertIsNotEnabled()
        compose.onNodeWithTag("inbox_review_book_b").performClick()
        compose.runOnIdle { assertNull(chosen) }
        compose.onNodeWithTag("inbox_review_save").performClick()
        compose.runOnIdle { assertEquals("b", chosen) }
    }
    @Test fun noBooksExplainsAndCannotSave() {
        compose.setContent { InboxBookReviewDialog(emptyList(), false, { error("must not save") }, {}) }
        compose.onNodeWithText("먼저 독서에서 책을 추가해 주세요.").assertIsDisplayed()
        compose.onNodeWithTag("inbox_review_save").assertIsNotEnabled()
    }
    @Test fun removedSelectedBookDisablesSave() {
        val books = mutableStateOf(listOf(BookEntity(syncId = "a", title = "Book")))
        compose.setContent { InboxBookReviewDialog(books.value, false, { error("must not save") }, {}) }
        compose.onNodeWithTag("inbox_review_book_a").performClick()
        compose.onNodeWithTag("inbox_review_save").assertIsEnabled()
        compose.runOnIdle { books.value = emptyList() }
        compose.onNodeWithTag("inbox_review_save").assertIsNotEnabled()
    }
    @Test fun cancelReturnsToClassificationWithoutSaving() {
        compose.setContent { ClassifyInboxDialog(item, false, {}, {},
            books = listOf(BookEntity(syncId = "a", title = "Book")), onBookReview = { error("must not save") }) }
        compose.onNodeWithTag("inbox_to_review").performClick()
        compose.onNodeWithTag("inbox_review_book_a").performClick()
        compose.onNodeWithText("취소").performClick()
        compose.onNodeWithText("어디로 옮길까요?").assertIsDisplayed()
    }
}
