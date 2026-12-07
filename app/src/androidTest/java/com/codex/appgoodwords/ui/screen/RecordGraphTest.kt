package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RecordGraphTest {
    @get:Rule val compose = createComposeRule()
    private val source = ContentItemEntity(id = 1, syncId = "source", type = ContentType.MEMO, title = "Source", body = "Reading BookName")
    private val neighbor = ContentItemEntity(id = 2, syncId = "neighbor", type = ContentType.IDEA, title = "Neighbor", body = "")
    private val book = BookEntity(id = 3, syncId = "book", title = "BookName")
    private fun link(item: ContentItemEntity) = RecordLinkEntity(fromKind = RecordKind.CONTENT_ITEM.name,
        fromSyncId = source.syncId, toKind = RecordKind.CONTENT_ITEM.name, toSyncId = item.syncId)
    @Test fun followsConnectionsBackAndOpensOriginal() {
        var opened: LinkedRecord? = null
        compose.setContent { RecordGraphDialog(RecordIndex(items = listOf(source, neighbor), books = listOf(book)),
            listOf(link(neighbor)), RecordRef.of(source), { opened = it }, {}) }
        compose.onNodeWithTag(graphNodeTag(RecordRef.of(neighbor))).assertIsDisplayed()
        compose.onNodeWithTag(graphNodeTag(RecordRef.of(book))).assertIsDisplayed()
        compose.onNodeWithText("직접 연결 1개 · 이름 언급 1개").assertExists()
        compose.onNodeWithTag(graphNodeTag(RecordRef.of(neighbor))).performClick()
        compose.onNodeWithText("Neighbor").assertIsDisplayed()
        compose.onNodeWithTag("graph_back").performClick()
        compose.onNodeWithText("Source").assertIsDisplayed()
        compose.onNodeWithTag("graph_content").performScrollToNode(hasTestTag("graph_open"))
        compose.onNodeWithTag("graph_open").performClick()
        compose.runOnIdle { assertEquals(source.syncId, opened?.ref?.syncId) }
    }
    @Test fun allNeighborsCanBePagedWithoutLosingConnections() {
        val others = (1..5).map { neighbor.copy(id = it + 10L, syncId = "n$it", title = "Neighbor $it") }
        val index = RecordIndex(items = listOf(source) + others)
        val links = others.map(::link)
        val last = index.connectionsOf(RecordRef.of(source), links).direct.last()
        compose.setContent { RecordGraphDialog(index, links, RecordRef.of(source), {}, {}) }
        compose.onNodeWithTag("graph_content").performScrollToNode(hasTestTag("graph_next"))
        compose.onNodeWithTag("graph_next").performClick()
        compose.onNodeWithTag("graph_content").performScrollToNode(hasTestTag("graph_canvas"))
        compose.onNodeWithTag(graphNodeTag(last.ref)).assertIsDisplayed()
        compose.onNodeWithText("직접 연결 5개 · 이름 언급 0개").assertExists()
    }
    @Test fun pickerHidesLockedDiaryTitleAndSearchesVisibleRecords() {
        val diary = DiaryEntity(id = 9, syncId = "diary", entryDate = "2026-12-07", title = "SECRET_TITLE", body = "SECRET_BODY")
        compose.setContent { RecordGraphDialog(RecordIndex(items = listOf(source), diaries = listOf(diary), diaryLocked = true), emptyList(), onOpen = {}, onDismiss = {}) }
        compose.onAllNodes(hasText("SECRET", substring = true)).assertCountEquals(0)
        compose.onNodeWithTag("graph_search").performTextInput("SECRET_TITLE")
        compose.onNodeWithText("표시할 기록이 없습니다.").assertIsDisplayed()
        compose.onNodeWithTag("graph_search").performTextClearance()
        compose.onNodeWithTag("graph_search").performTextInput("Source")
        compose.onNodeWithTag("graph_pick_source").performClick()
        compose.onNodeWithText("아직 연결된 기록이 없습니다.").assertExists()
    }
    @Test fun removedCenterCannotBeOpened() {
        val index = mutableStateOf(RecordIndex(items = listOf(source)))
        compose.setContent { RecordGraphDialog(index.value, emptyList(), RecordRef.of(source), { error("deleted record") }, {}) }
        compose.runOnIdle { index.value = RecordIndex() }
        compose.onNodeWithTag("graph_open").assertDoesNotExist()
        compose.onNodeWithText("기록이 삭제되었거나 아직 동기화되지 않았습니다. 다른 기록을 선택해 주세요.").assertIsDisplayed()
        compose.onNodeWithTag("graph_choose").performClick()
        compose.onNodeWithText("표시할 기록이 없습니다.").assertIsDisplayed()
    }
}
