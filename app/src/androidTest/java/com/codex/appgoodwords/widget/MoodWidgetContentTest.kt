package com.codex.appgoodwords.widget

import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import com.codex.appgoodwords.data.DiaryMood
import org.junit.Test

/** 기분 위젯(2026-12-10) — 일곱 기분 단추와, 오늘 마지막으로 찍은 기분 한 줄. */
class MoodWidgetContentTest {
    @Test
    fun showsTodaysLastMood() = runGlanceAppWidgetUnitTest {
        provideComposable { MoodWidgetContent(MoodWidgetState(lastMood = DiaryMood.GOOD, lastTime = "14:20")) }

        onNode(hasText("지금 기분")).assertExists()
        onNode(hasText("오늘 🙂 좋음 · 14:20")).assertExists()
    }

    @Test
    fun showsSevenMoodsAndSaysWhenNothingWasLoggedToday() = runGlanceAppWidgetUnitTest {
        provideComposable { MoodWidgetContent(MoodWidgetState()) }

        onNode(hasText("오늘은 아직 없음")).assertExists()
        // 머리 줄에 이모지가 없을 때 일곱 단추를 셉니다(hasText는 글의 일부도 맞춥니다).
        DiaryMood.entries.forEach { onNode(hasText(it.emoji)).assertExists() }
    }
}
