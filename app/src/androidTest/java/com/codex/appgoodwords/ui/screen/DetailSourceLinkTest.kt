package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import org.junit.Rule
import org.junit.Test

/**
 * 원문 링크는 http·https만 엽니다(보안 점검, 2026-12-16, 사용자가 정함). 다른 꼴의 주소는 단추 없이 글자로만 보입니다.
 * 한글이 든 https 주소는 지금까지처럼 열립니다.
 */
class DetailSourceLinkTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun httpsLinkWithKoreanKeepsItsOpenButton() {
        setDetail("https://ko.wikipedia.org/wiki/글귀 모음")
        compose.onNodeWithTag(detailListTag).performScrollToNode(hasText("원본 링크 열기"))
        compose.onNodeWithText("원본 링크 열기").assertExists()
        compose.onNodeWithText("원본 주소:", substring = true).assertDoesNotExist()
    }

    @Test
    fun marketAddressShowsAsTextWithoutAButton() = assertTextOnly("market://details?id=com.example")

    @Test
    fun javascriptAddressShowsAsTextWithoutAButton() = assertTextOnly("javascript:alert(1)")

    private fun assertTextOnly(url: String) {
        setDetail(url)
        compose.onNodeWithTag(detailListTag).performScrollToNode(hasText("원본 주소:", substring = true))
        compose.onNodeWithText("원본 주소: $url").assertExists()
        compose.onNodeWithText("원본 링크 열기").assertDoesNotExist()
    }

    private fun setDetail(url: String) {
        compose.setContent {
            AppGoodWordsTheme {
                DetailScreen(
                    item = ContentItemEntity(id = 5, type = ContentType.LINK, title = "링크 기록", body = "본문", sourceUrl = url),
                    confirmedToday = false,
                    onEdit = {},
                    onDelete = {},
                    onConfirm = {},
                    onToggleFavorite = {},
                    serverUrl = "",
                    apiKey = ""
                )
            }
        }
    }
}
