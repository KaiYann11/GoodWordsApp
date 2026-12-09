package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 올해 돌아보기의 한 해 편지 — 화면의 숫자와 이름만 나가고, 스위치는 처음에 꺼져 있습니다. */
class YearReviewPromptTest {
    private val summary = YearReviewSummary(
        year = 2026,
        quoteReads = 312,
        quotesRead = 40,
        topQuote = YearTop("꾸준함은 재능을 이긴다", 12),
        routineChecks = 2196,
        routineDays = 300,
        topRoutine = YearTop("아침 산책", 280),
        longestRoutine = YearTop("아침 산책", 41),
        booksFinished = listOf("아주 작은 습관"),
        readingDays = 90,
        totalSteps = 1_203_400,
        walkedDays = 150,
        diaries = 26,
        moodDays = 102,
        topMood = DiaryMood.GOOD,
        topMoodDays = 39,
        moments = 27,
        topLike = YearTop("바다", 5),
        todosDone = 41,
        activeDays = 320
    )

    @Test
    fun onlyNumbersAndNamesGoOut() {
        val prompt = YearReviewPrompt.userPrompt(summary)

        assertTrue(prompt.contains("2026년"))
        assertTrue(prompt.contains("읽음 312번"))
        assertTrue(prompt.contains("'아침 산책' 41일"))
        assertTrue(prompt.contains("아주 작은 습관"))
        assertTrue(prompt.contains("1,203,400"))
        assertTrue(prompt.contains("좋음 39일"))
        assertTrue(prompt.contains("'바다' 5일"))
        // 날짜는 없습니다.
        assertFalse(Regex("""\d{4}-\d{2}-\d{2}""").containsMatchIn(prompt))
    }

    @Test
    fun emptyKindsAreLeftOut() {
        val prompt = YearReviewPrompt.userPrompt(YearReviewSummary(year = 2026, routineChecks = 3, routineDays = 3, activeDays = 3))

        assertTrue(prompt.contains("루틴: 실천 3번"))
        assertFalse(prompt.contains("글귀"))
        assertFalse(prompt.contains("걷기"))
        assertFalse(prompt.contains("행복한 순간"))
    }

    @Test
    fun answersAreTrimmedAndCut() {
        assertEquals("고마워요", YearReviewPrompt.parse("  \"고마워요\"  "))
        val long = YearReviewPrompt.parse("가".repeat(YearReviewPrompt.MAX_ANSWER_LENGTH + 50))
        assertEquals(YearReviewPrompt.MAX_ANSWER_LENGTH + 1, long.length)
        assertTrue(long.endsWith("…"))
    }

    @Test
    fun theSwitchStartsOff() {
        assertFalse(AiFeedbackSettings().yearReviewAi)
    }
}
