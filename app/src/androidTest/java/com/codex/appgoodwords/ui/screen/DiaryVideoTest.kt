package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.codex.appgoodwords.data.DiaryEntity
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

/**
 * 일기에 붙인 영상을 틀기(2026-12-10, 1.37.2). 전에는 작은 칸만 있고 눌러도 아무 일이 없었습니다. 보관함 상세와 같은 영상 칸
 * ([AttachmentVideo])을 화면 가득 띄웁니다. 실제 재생은 기기·서버가 하는 일이라 여기서는 창이 열리고 닫히는 것과 알림을 봅니다.
 */
class DiaryVideoTest {
    @get:Rule val compose = createComposeRule()

    private val serverVideo = "appgoodwords://attachment/${"c".repeat(64)}.mp4"

    @Test
    fun tappingAVideoOpensTheVideoViewerNotThePhotoViewer() {
        setDiary(serverUrl = "https://127.0.0.1:1")
        compose.onNodeWithTag(diaryCardTag(1)).performClick()

        compose.onNodeWithTag(attachmentVideoThumbnailTag(serverVideo)).performClick()

        compose.onNodeWithTag(videoViewerTag).assertExists()
        compose.onNodeWithTag(detailVideoTag).assertExists()
        compose.onNodeWithTag(attachmentViewerTag).assertDoesNotExist()
    }

    @Test
    fun withoutAServerTheViewerSaysSoAndCloses() {
        setDiary(serverUrl = "")
        compose.onNodeWithTag(diaryCardTag(1)).performClick()
        compose.onNodeWithTag(attachmentVideoThumbnailTag(serverVideo)).performClick()

        compose.onNodeWithTag(detailVideoNoticeTag).assertTextContains("서버 주소가 없어", substring = true)

        compose.onNodeWithTag(videoViewerCloseTag).performClick()
        compose.onNodeWithTag(videoViewerTag).assertDoesNotExist()
    }

    @Test
    fun aLockedDiaryKeepsItsVideoClosedUntilUnlocked() {
        // 잠긴 일기는 펼쳐지지 않아 영상 칸도 나오지 않습니다. 풀어야 엽니다.
        setDiary(serverUrl = "", locked = true)
        compose.onNodeWithTag(diaryCardTag(1)).performClick()

        compose.onNodeWithTag(attachmentVideoThumbnailTag(serverVideo)).assertDoesNotExist()
        compose.onNodeWithTag(videoViewerTag).assertDoesNotExist()
    }

    private fun setDiary(serverUrl: String, locked: Boolean = false) {
        compose.setContent {
            AppGoodWordsTheme {
                DiaryScreen(
                    diaries = listOf(
                        DiaryEntity(
                            id = 1,
                            syncId = "diary-video",
                            entryDate = "2026-12-10",
                            title = "영상 일기",
                            videoUris = listOf(serverVideo)
                        )
                    ),
                    today = LocalDate.of(2026, 12, 10),
                    onSaveDiary = {},
                    onDeleteDiary = {},
                    serverUrl = serverUrl,
                    apiKey = "synthetic-review-key",
                    locked = locked
                )
            }
        }
    }
}
