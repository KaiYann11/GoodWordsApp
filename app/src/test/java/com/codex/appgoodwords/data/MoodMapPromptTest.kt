package com.codex.appgoodwords.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 기분 지도를 AI에게 물을 때 나가는 것 — 지도에 보이는 이름과 숫자뿐, 날짜는 안 나갑니다. */
class MoodMapPromptTest {
    private val report = MoodMapReport(
        pick = MoodMapPick.Mood(DiaryMood.SAD),
        dates = listOf(LocalDate.parse("2026-12-03"), LocalDate.parse("2026-12-01"), LocalDate.parse("2026-11-20")),
        baseDayCount = 40,
        more = listOf(MoodMapFactor("routine:p", "늦게까지 폰 정리", 3, 1.0, 12, 0.3)),
        less = listOf(MoodMapFactor(MoodMap.WALK, "걷기", 0, 0.0, 22, 0.55)),
        likes = listOf(MoodMapLike("c", "커피", 1))
    )

    @Test
    fun onlyNamesAndNumbersOnTheMapAreSent() {
        val prompt = MoodMapPrompt.userPrompt(report)

        assertTrue(prompt.contains("😢 슬픔이 있었던 날"))
        assertTrue(prompt.contains("그런 날: 3일 / 평소(기분이나 행복한 순간을 남긴 날): 40일"))
        assertTrue(prompt.contains("- 늦게까지 폰 정리: 100% / 30%"))
        assertTrue(prompt.contains("- 걷기: 0% / 55%"))
        assertTrue(prompt.contains("커피 1일"))
        // 날짜는 보내지 않습니다.
        assertFalse(prompt.contains("2026"))
        assertFalse(prompt.contains("12-03"))
    }

    @Test
    fun momentPickReadsAsDaysWithAMoment() {
        val prompt = MoodMapPrompt.userPrompt(report.copy(pick = MoodMapPick.Moment, more = emptyList(), less = emptyList()))

        assertTrue(prompt.contains("고른 것: 행복한 순간을 남긴 날"))
        assertTrue(prompt.contains("평소와 크게 다른 것은 없었습니다."))
    }

    @Test
    fun answersAreTrimmedAndCut() {
        assertEquals("좋아요", MoodMapPrompt.parse("  \"좋아요\"  "))
        val long = "가".repeat(MoodMapPrompt.MAX_ANSWER_LENGTH + 50)
        assertEquals(MoodMapPrompt.MAX_ANSWER_LENGTH + 1, MoodMapPrompt.parse(long).length)
        assertTrue(runCatching { MoodMapPrompt.parse("   ") }.isFailure)
    }

    @Test
    fun theSwitchIsOffByDefault() {
        assertFalse(AiFeedbackSettings().moodMapAi)
    }
}
