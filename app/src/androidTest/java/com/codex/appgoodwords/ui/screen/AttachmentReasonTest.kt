package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.codex.appgoodwords.data.AttachmentCheckResult
import com.codex.appgoodwords.data.AttachmentKind
import com.codex.appgoodwords.data.AttachmentProblem
import com.codex.appgoodwords.data.AttachmentShot
import com.codex.appgoodwords.data.SearchKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 열리지 않는 사진 칸의 까닭과 설정 → 사진 점검(사용자가 정함, 2026-12-14).
 *
 * 까닭 표식은 눌러지는 칸(크게 보기·다시 고르기) 안에 있어 합친 나무에서는 가려집니다 — 펼친 나무에서 찾습니다.
 */
class AttachmentReasonTest {
    @get:Rule
    val compose = createComposeRule()

    /** 없는 제공자라 열면 FileNotFoundException입니다 — 원본을 지운 사진과 같습니다. */
    private val gone = "content://com.codex.appgoodwords.missing/photo/1"
    private val serverPhoto = "appgoodwords://attachment/" + "a".repeat(64) + ".jpg"

    @Test
    fun aMissingOriginalSaysSoAndCanBeSwapped() {
        compose.setContent {
            PickedPhotos(images = listOf(gone), onChange = {}, enabled = true, serverUrl = "", apiKey = "")
        }

        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag(attachmentProblemTag(gone), useUnmergedTree = true).assertExists() }.isSuccess }
        compose.onNodeWithText("원본 없음").assertIsDisplayed()
        compose.onNodeWithTag(photoBrokenHintTag).assertIsDisplayed()
        compose.onNodeWithTag(photoReplaceTag(gone)).assertExists()
    }

    @Test
    fun aServerPhotoOutOfReachSaysSo() {
        // 닫힌 자리라 바로 연결을 거절합니다 — Tailscale이 꺼진 휴대폰과 같습니다.
        compose.setContent {
            AttachmentThumbnails(imageUris = listOf(serverPhoto), videoUris = emptyList(), serverUrl = "https://127.0.0.1:9", apiKey = "k")
        }

        compose.waitUntil(15_000) { runCatching { compose.onNodeWithTag(attachmentProblemTag(serverPhoto), useUnmergedTree = true).assertExists() }.isSuccess }
        compose.onNodeWithText("서버 닿지 않음").assertIsDisplayed()
    }

    @Test
    fun theViewerSaysWhatToDo() {
        compose.setContent {
            AttachmentViewerDialog(uris = listOf(gone), startIndex = 0, onDismiss = {})
        }

        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag(attachmentProblemTag(gone), useUnmergedTree = true).assertExists() }.isSuccess }
        compose.onNodeWithTag(attachmentProblemTag(gone), useUnmergedTree = true).assertTextContains("다시 붙여 주세요", substring = true)
    }

    @Test
    fun theCheckListsBrokenOnesByReasonAndOpensTheirRecord() {
        val shot = AttachmentShot(gone, AttachmentKind.IMAGE, SearchKind.DIARY, 7, LocalDate.of(2026, 11, 2), "산책한 날")
        val opened = mutableListOf<AttachmentShot>()
        compose.setContent {
            AttachmentCheckCard(
                onCheck = { Result.success(AttachmentCheckResult(total = 48, problems = listOf(shot to AttachmentProblem.ORIGINAL_GONE))) },
                onOpenSource = { opened += it },
                diaryLocked = false
            )
        }

        compose.onNodeWithTag(attachmentCheckButtonTag).performClick()
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag(attachmentCheckSummaryTag).assertExists() }.isSuccess }
        compose.onNodeWithTag(attachmentCheckSummaryTag).assertTextContains("첨부 48개 중 1개가 열리지 않습니다.")
        compose.onNodeWithText("원본 없음 · 1개").assertIsDisplayed()
        compose.onNodeWithTag(attachmentCheckRowTag(gone)).assertTextContains("11월 2일 일기 · 산책한 날 (사진)", substring = true)
        compose.onNodeWithTag(attachmentCheckRowTag(gone)).performClick()
        assertEquals(listOf(shot), opened)
    }

    @Test
    fun aLockedDiaryKeepsItsTitleHidden() {
        val shot = AttachmentShot(gone, AttachmentKind.IMAGE, SearchKind.DIARY, 7, LocalDate.of(2025, 11, 2), "비밀")
        assertEquals("2025년 11월 2일 일기 · 잠긴 일기 (사진)", attachmentCheckRowText(shot, diaryLocked = true, thisYear = 2026))
    }
}
