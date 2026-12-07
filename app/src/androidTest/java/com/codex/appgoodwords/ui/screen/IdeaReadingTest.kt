package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class IdeaReadingTest {
    @get:Rule val compose = createComposeRule()
    @Test fun ideaHasNoReadingControlsAndRemainsVisibleEvenIfPreviouslyRead() {
        val idea = ContentItemEntity(id = 91, type = ContentType.IDEA, title = "My idea", body = "A thought", showCount = 12)
        var opened = false
        var favorite = false
        compose.setContent { LibraryScreen(listOf(idea), emptyList(), setOf(91L),
            onToggleFavorite = { favorite = true }, onConfirmItem = { error("Ideas must not be confirmed") },
            onOpenItem = { opened = true }, onResetTodayConfirmed = { error("No reset") },
            showTypeFilter = false, readingEnabled = false) }
        compose.onNodeWithTag(libraryReadFilterTag("UNREAD")).assertDoesNotExist()
        compose.onNodeWithText("오늘 읽음 초기화").assertDoesNotExist()
        compose.onNodeWithTag(libraryListTag).performScrollToNode(hasText("My idea"))
        compose.onNodeWithText("My idea").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(opened) }
        compose.onAllNodes(hasText("읽음", substring = true)).assertCountEquals(0)
        compose.onNodeWithTag(libraryListTag).performScrollToNode(hasContentDescription("즐겨찾기"))
        compose.onNodeWithContentDescription("즐겨찾기").performClick()
        compose.runOnIdle { assertTrue(favorite) }
    }
    @Test fun ideaFiltersDoNotOfferReadingSorts() {
        compose.setContent { LibraryScreen(emptyList(), emptyList(), emptySet(), {}, {}, {}, {},
            showTypeFilter = false, readingEnabled = false) }
        compose.onNodeWithTag(libraryFilterToggleTag).performClick()
        compose.onNodeWithText("많이 읽은 순").assertDoesNotExist()
        compose.onNodeWithText("적게 읽은 순").assertDoesNotExist()
        compose.onNodeWithTag(libraryReadFilterTag("READ")).assertDoesNotExist()
    }
}
