package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.codex.appgoodwords.data.Connections
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.LinkedRecord
import com.codex.appgoodwords.data.RecordKind
import com.codex.appgoodwords.data.RecordRef
import com.codex.appgoodwords.data.TodoEntity
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 기록 연결 2단계 — 모든 기록의 이어진 기록. 상세 화면은 칸을 바로 두고, 상세가 없는 목록 카드(일기·할 일·책)는 단추로 창을 엽니다.
 * 창에서 다른 기록을 열면 창부터 닫습니다.
 */
class RecordConnectionsPanelTest {
    @get:Rule
    val compose = createComposeRule()

    private val self = RecordRef(RecordKind.TODO.name, "todo-1")
    private val linkedDiary = LinkedRecord(RecordRef(RecordKind.DIARY.name, "diary-1"), "일기", "바다 다녀온 날", 7)
    private val namedLike = LinkedRecord(
        RecordRef(RecordKind.CONTENT_ITEM.name, "like-1"), "좋아하는 것", "바다", 8, contentType = ContentType.LIKE, snippet = "바다 보러"
    )

    private val opened = mutableListOf<String>()
    private val events = mutableListOf<String>()

    private fun host() = RecordConnectionsHost(
        connectionsOf = { ref -> if (ref == self) Connections(direct = listOf(linkedDiary), mentions = listOf(namedLike)) else Connections(emptyList(), emptyList()) },
        searchRecords = { emptyList() },
        link = { a, b -> events += "link ${a.syncId}-${b.syncId}"; Result.success(true) },
        unlink = { a, b -> events += "unlink ${a.syncId}-${b.syncId}"; Result.success(1) },
        open = { record -> opened += record.ref.syncId },
        openGraph = { ref -> events += "graph ${ref.syncId}" },
        showConnections = { ref -> events += "show ${ref.syncId}" },
        message = { events += "message $it" }
    )

    @Test
    fun thePanelShowsDirectAndNamedRecordsAndPromotesANamedOne() {
        compose.setContent { AppGoodWordsTheme { RecordConnectionsPanel(ref = self, host = host()) } }

        compose.onNodeWithTag(happyLinkedRowTag("diary-1")).assertIsDisplayed()
        compose.onNodeWithTag(happyMentionRowTag("like-1")).assertIsDisplayed()
        compose.onNodeWithTag(happyPromoteTag("like-1")).performClick()
        compose.onNodeWithTag(recordConnectionsGraphTag).performClick()
        compose.onNodeWithTag(happyLinkedRowTag("diary-1")).performClick()

        compose.waitUntil(5_000) { events.any { it.startsWith("message") } }
        assertTrue(events.contains("link todo-1-like-1"))
        assertTrue(events.contains("graph todo-1"))
        assertEquals(listOf("diary-1"), opened)
    }

    @Test
    fun theDialogClosesBeforeOpeningAnotherRecord() {
        var dismissed = 0
        compose.setContent {
            AppGoodWordsTheme {
                RecordConnectionsDialog(ref = self, title = "할 일 · 수영 등록", host = host(), onDismiss = { dismissed += 1 })
            }
        }

        compose.onNodeWithText("할 일 · 수영 등록").assertIsDisplayed()
        compose.onNodeWithTag(happyMentionRowTag("like-1")).performClick()

        assertEquals(1, dismissed)
        assertEquals(listOf("like-1"), opened)
    }

    @Test
    fun aTodoRowCarriesALinkButtonWithTheCount() {
        val todo = TodoEntity(id = 1, syncId = "todo-1", title = "수영 등록", dueDate = LocalDate.now().toString())
        compose.setContent {
            AppGoodWordsTheme {
                TodoScreen(
                    todos = listOf(todo),
                    today = LocalDate.now(),
                    canScheduleExactAlarms = true,
                    onSaveTodo = {},
                    onToggleDone = {},
                    onDeleteTodo = {},
                    onOpenExactAlarmSettings = {},
                    connectionsHost = host()
                )
            }
        }

        compose.onNodeWithContentDescription("이어진 기록 2개").performClick()
        assertEquals(listOf("show todo-1"), events)
    }

    @Test
    fun aRecordWithoutConnectionsOffersToLink() {
        val other = RecordRef(RecordKind.BOOK.name, "book-1")
        compose.setContent { AppGoodWordsTheme { ConnectionsTextButton(ref = other, host = host()) } }

        compose.onNodeWithText("기록 잇기").performClick()
        assertEquals(listOf("show book-1"), events)
    }
}
