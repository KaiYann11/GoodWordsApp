package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import com.codex.appgoodwords.data.AppUpdateState
import org.junit.Rule
import org.junit.Test

class UpdateHistoryTest {
    @get:Rule val compose = createComposeRule()
    @Test fun historyOpensWithoutServerScrollsAndCloses() {
        compose.setContent { Box(Modifier.fillMaxSize()) { AppUpdateCard(AppUpdateState.Idle, "1.33.5", 52, false, {}, {}, {}, {}) } }
        compose.onNodeWithTag("update_history_open").performClick()
        // 새 판이 위에 쌓이면 설치한 판의 카드는 아래로 밀립니다(1.34.0에서 한 장 더). 굴려서 찾습니다.
        compose.onNodeWithTag("update_history_list").performScrollToNode(hasTestTag("release_52"))
        compose.onNodeWithTag("release_52").assertIsDisplayed()
        compose.onNodeWithText("현재 설치됨").assertIsDisplayed()
        compose.onNodeWithTag("update_history_list").performScrollToNode(hasText("책에 연결된 글귀 목록을 보고 각 글귀를 열어 수정할 수 있습니다.", substring = true))
        compose.waitForIdle()
        compose.onNodeWithText("책에 연결된 글귀 목록을 보고 각 글귀를 열어 수정할 수 있습니다.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("닫기").performClick()
        compose.onNodeWithTag("update_history_list").assertDoesNotExist()
        compose.onNodeWithTag("update_history_open").assertIsDisplayed()
    }
    @Test fun unknownInstalledVersionDoesNotMarkAnotherRelease() {
        // 목록에 없는 판 번호여야 합니다(53은 1.33.6으로 목록에 있습니다).
        compose.setContent { UpdateHistoryDialog("9.9.9", 999, {}) }
        compose.onNodeWithText("현재 설치 버전 9.9.9 (999)").assertIsDisplayed()
        compose.onNodeWithText("현재 설치됨").assertDoesNotExist()
    }
}
