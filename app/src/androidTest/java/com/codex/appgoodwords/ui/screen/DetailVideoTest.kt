package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Rule
import org.junit.Test

/**
 * 보관함 상세의 영상(2026-12-10). 서버에 올라간 영상은 서버 주소와 접속 키로 엽니다([attachmentVideoSource] — 주소·머리는
 * 단위 시험이 봅니다). 여기서는 화면이 어떻게 말하는지를 봅니다: 서버가 없으면 한 줄로 알리고, 열지 못하면 시스템의
 * "재생할 수 없음" 창 대신 칸 안에 알립니다.
 */
class DetailVideoTest {
    @get:Rule val compose = createComposeRule()
    private val video = "appgoodwords://attachment/${"b".repeat(64)}.mp4"

    @Test
    fun withoutAServerASyncedVideoSaysItNeedsOne() {
        setDetail(serverUrl = "")
        compose.onNodeWithTag(detailListTag).performScrollToNode(hasTestTag(detailVideoNoticeTag))

        compose.onNodeWithTag(detailVideoNoticeTag).assertTextContains("서버 주소가 없어", substring = true)
        compose.onNodeWithTag(detailVideoTag).assertDoesNotExist()
    }

    @Test
    fun aVideoThatCannotBeReachedSaysSoInsteadOfASystemDialog() {
        // 아무것도 듣지 않는 자리라 곧바로 실패합니다. 시험이 바깥으로 요청을 내보내지 않습니다.
        setDetail(serverUrl = "https://127.0.0.1:1")
        compose.onNodeWithTag(detailListTag).performScrollToNode(hasTestTag(detailVideoTag))
        compose.onNodeWithTag(detailVideoTag).assertExists()

        compose.waitUntil(60_000) {
            compose.onAllNodesWithText("영상을 열지 못했습니다", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag(detailVideoTag).assertDoesNotExist()
    }

    private fun setDetail(serverUrl: String) {
        compose.setContent {
            AppGoodWordsTheme {
                DetailScreen(
                    item = ContentItemEntity(id = 4, type = ContentType.MEMO, title = "영상 메모", body = "", videoUris = listOf(video)),
                    confirmedToday = false,
                    onEdit = {},
                    onDelete = {},
                    onConfirm = {},
                    onToggleFavorite = {},
                    serverUrl = serverUrl,
                    apiKey = "synthetic-review-key"
                )
            }
        }
    }
}
