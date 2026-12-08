package com.codex.appgoodwords.data

import com.codex.appgoodwords.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** 글귀 빈도와 화면 밝기의 이름 읽기(사용자가 정함, 2026-12-09). 모르는 값은 늘 기본으로 — 던지면 목록 전체를 못 읽습니다. */
class QuoteRotationTest {
    @Test
    fun unknownOrBlankRotationIsNormal() {
        assertEquals(QuoteRotation.NORMAL, QuoteRotation.fromCode(null))
        assertEquals(QuoteRotation.NORMAL, QuoteRotation.fromCode(""))
        assertEquals(QuoteRotation.NORMAL, QuoteRotation.fromCode("SOMETIMES"))
        assertEquals(QuoteRotation.OFF, QuoteRotation.fromCode("OFF"))
        assertEquals(QuoteRotation.NORMAL, Converters().toQuoteRotation("??"))
    }

    @Test
    fun theWeightsAreTheOnesTheQueryMultiplies() {
        // ContentItemDao.pickLeastRecentlySurfaced의 CASE와 같아야 합니다(MORE 4, LESS 1, 나머지 2, OFF는 후보에서 뺌).
        assertEquals(listOf(2, 4, 1, 0), QuoteRotation.entries.map { it.weight })
        assertEquals(listOf("보통", "더 자주", "덜 자주", "그만 보기"), QuoteRotation.entries.map { it.label })
    }

    @Test
    fun unknownThemeModeFollowsThePhone() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromCode(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromCode("SEPIA"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromCode("DARK"))
        assertEquals(listOf("시스템 따라가기", "밝게", "어둡게"), ThemeMode.entries.map { it.label })
    }
}
