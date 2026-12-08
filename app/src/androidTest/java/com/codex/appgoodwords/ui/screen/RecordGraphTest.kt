package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RecordGraphTest {
    @get:Rule val compose=createComposeRule()
    private val source=ContentItemEntity(id=1,syncId="source",type=ContentType.MEMO,title="Source",body="BookName")
    private val book=BookEntity(id=2,syncId="book",title="BookName")
    private fun ready() { compose.waitUntil(10_000) { compose.onAllNodesWithTag("graph_counts").fetchSemanticsNodes().isNotEmpty() } }
    @Test fun opensGlobalGraphAndGroupedListShowsConnections() {
        var opened:LinkedRecord?=null
        compose.setContent { RecordGraphDialog(RecordIndex(items=listOf(source),books=listOf(book)),emptyList(),onOpen={opened=it},onDismiss={}) }
        ready()
        compose.onNodeWithTag("graph_canvas").assertIsDisplayed()
        compose.onNodeWithText("기록 2개 · 연결 1개").assertExists()
        compose.onNodeWithTag("graph_zoom_in").performClick()
        compose.onNodeWithTag("graph_fit").performClick()
        compose.onNodeWithTag("graph_list_mode").performClick()
        compose.onNodeWithTag("graph_pick_source").performClick()
        compose.onNodeWithText("직접 연결 0개 · 이름 언급 1개").assertExists()
        compose.onNodeWithTag(graphNodeTag(RecordRef.of(book))).performClick()
        compose.onNodeWithTag("graph_open").performClick()
        compose.runOnIdle { assertEquals("book",opened?.ref?.syncId) }
    }
    @Test fun canvasTapSelectsNodeAndIsolatedToggleWorks() {
        compose.setContent { RecordGraphDialog(RecordIndex(items=listOf(source.copy(body=""))),emptyList(),onOpen={},onDismiss={}) }
        ready(); compose.onNodeWithText("기록 0개 · 연결 0개").assertExists()
        compose.onNodeWithTag("graph_isolated").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("graph_canvas").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("graph_canvas").performTouchInput { click(center) }
        compose.onNodeWithTag("graph_open").assertIsDisplayed()
        compose.onNodeWithText("직접 연결 0개 · 이름 언급 0개").assertExists()
    }
    @Test fun filtersAndSearchKeepLockedDiaryPrivate() {
        val diary=DiaryEntity(id=3,syncId="diary",entryDate="2026-12-08",title="SECRET",body="BookName")
        compose.setContent { RecordGraphDialog(RecordIndex(books=listOf(book),diaries=listOf(diary),diaryLocked=true),emptyList(),onOpen={},onDismiss={}) }
        ready(); compose.onNodeWithTag("graph_list_mode").performClick()
        compose.onAllNodes(hasText("SECRET",substring=true)).assertCountEquals(0)
        compose.onNodeWithTag("graph_filter_책").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("기록 1개 · 연결 0개").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("graph_pick_book").assertExists()
        compose.onNodeWithTag("graph_pick_diary").assertDoesNotExist()
        compose.onNodeWithTag("graph_search").performTextInput("SECRET")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("기록 0개 · 연결 0개").fetchSemanticsNodes().isNotEmpty() }
    }
    @Test fun deletedSelectedRecordCannotOpen() {
        val index=mutableStateOf(RecordIndex(items=listOf(source)))
        compose.setContent { RecordGraphDialog(index.value,emptyList(),RecordRef.of(source),{error("deleted")},{}) }
        ready(); compose.runOnIdle { index.value=RecordIndex() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("기록이 삭제되었거나 아직 동기화되지 않았습니다.").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("graph_open").assertDoesNotExist()
    }
}
