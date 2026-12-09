package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.codex.appgoodwords.data.DiaryMood
import com.codex.appgoodwords.data.MoodLogEntity
import com.codex.appgoodwords.data.RoutineCheckEntity
import com.codex.appgoodwords.data.RoutineEntity
import com.codex.appgoodwords.data.YearReviewSource
import com.codex.appgoodwords.data.YearReviewSummary
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** 올해 돌아보기(2026-12-10) — 숫자가 있는 갈래만 카드, ‹ ›로 기록이 있는 해, 스위치를 켰을 때만 한 해 편지. */
class YearReviewScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.parse("2026-12-10")
    private val source = YearReviewSource(
        routines = listOf(RoutineEntity(id = 1, syncId = "walk", title = "아침 산책")),
        routineChecks = listOf("2026-05-01", "2026-05-02", "2026-05-03", "2025-05-01").map { check(it) },
        moodLogs = listOf(log("2026-07-02", DiaryMood.GOOD), log("2026-07-03", DiaryMood.GOOD), log("2026-07-04", DiaryMood.SAD))
    )

    @Test
    fun showsOnlyKindsWithNumbersAndMovesBetweenYears() {
        compose.setContent {
            AppGoodWordsTheme { YearReviewScreen(source = source, aiEnabled = false, onAsk = { Result.success("") }, today = today) }
        }

        compose.onNodeWithTag(yearReviewYearTag).assertTextEquals("2026년 돌아보기")
        compose.onNodeWithTag(yearReviewNextTag).assertIsNotEnabled()
        compose.onNodeWithText("무엇이든 남긴 날 6일").assertIsDisplayed()
        compose.onNodeWithText("실천 3번 · 실천한 날 3일").assertIsDisplayed()
        compose.onNodeWithText("가장 길게 이어 간 루틴 '아침 산책' 3일 연속").assertIsDisplayed()
        list().performScrollToNode(hasTestTag(yearReviewSectionTag("mood")))
        compose.onNodeWithText("가장 많던 기분 🙂 좋음 2일(67%)").assertIsDisplayed()
        // 쓰지 않은 갈래는 카드가 없습니다.
        compose.onNodeWithTag(yearReviewSectionTag("quotes")).assertDoesNotExist()
        compose.onNodeWithTag(yearReviewSectionTag("books")).assertDoesNotExist()
        list().performScrollToNode(hasTestTag(yearReviewAiOffTag))

        list().performScrollToNode(hasTestTag(yearReviewPrevTag))
        compose.onNodeWithTag(yearReviewPrevTag).performClick()
        compose.onNodeWithTag(yearReviewYearTag).assertTextEquals("2025년 돌아보기")
        compose.onNodeWithTag(yearReviewPrevTag).assertIsNotEnabled()
        compose.onNodeWithTag(yearReviewNextTag).assertIsEnabled()
        compose.onNodeWithText("실천 1번 · 실천한 날 1일").assertIsDisplayed()
    }

    @Test
    fun aYearWithoutRecordsSaysSo() {
        compose.setContent {
            AppGoodWordsTheme {
                YearReviewScreen(source = YearReviewSource(), aiEnabled = true, onAsk = { Result.success("") }, today = today)
            }
        }

        compose.onNodeWithTag(yearReviewEmptyTag).assertIsDisplayed()
        compose.onNodeWithTag(yearReviewAskTag).assertDoesNotExist()
    }

    @Test
    fun theLetterIsAskedWithTheShownNumbers() {
        var asked: YearReviewSummary? = null
        compose.setContent {
            AppGoodWordsTheme {
                YearReviewScreen(
                    source = source,
                    aiEnabled = true,
                    onAsk = { summary -> asked = summary; Result.success("한 해 동안 아침 산책을 이어 오셨네요.") },
                    today = today
                )
            }
        }

        list().performScrollToNode(hasTestTag(yearReviewAskTag))
        compose.onNodeWithTag(yearReviewAskTag).performClick()
        compose.waitUntil(5_000) { asked != null }
        list().performScrollToNode(hasTestTag(yearReviewAnswerTag))
        compose.onNodeWithText("한 해 동안 아침 산책을 이어 오셨네요.").assertIsDisplayed()
        assertEquals(2026, asked?.year)
        assertEquals(3, asked?.routineChecks)
    }

    private fun list() = compose.onNodeWithTag(yearReviewListTag)

    private fun check(date: String) = RoutineCheckEntity(
        syncId = "check-$date",
        routineId = 1,
        routineSyncId = "walk",
        routineTitle = "아침 산책",
        checkedAt = millis(date) + 9 * 3_600_000L
    )

    private fun log(date: String, mood: DiaryMood) = MoodLogEntity(
        syncId = "mood-$date",
        updatedAt = millis(date),
        entryDate = date,
        mood = mood.name,
        createdAt = millis(date)
    )

    private fun millis(date: String): Long = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
}
