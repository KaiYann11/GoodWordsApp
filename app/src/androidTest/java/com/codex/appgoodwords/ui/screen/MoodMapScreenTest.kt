package com.codex.appgoodwords.ui.screen

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.codex.appgoodwords.data.DiaryMood
import com.codex.appgoodwords.data.MoodLogEntity
import com.codex.appgoodwords.data.MoodMap
import com.codex.appgoodwords.data.MoodMapPick
import com.codex.appgoodwords.data.MoodMapReport
import com.codex.appgoodwords.data.RoutineCheckEntity
import com.codex.appgoodwords.data.WalkRecords
import com.codex.appgoodwords.ui.theme.AppGoodWordsTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 기분 지도(기록 연결 3단계, 사용자가 고름, 2026-12-09) — 칩으로 기분을 고르면 그런 날 평소보다 자주/덜 한 것, 그 날들,
 * 그리고 스위치를 켰을 때만 AI에게 물어보기.
 */
class MoodMapScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.parse("2026-12-07")
    private val sad = listOf("2026-12-01", "2026-12-02", "2026-12-03")
    private val good = listOf("2026-12-04", "2026-12-05", "2026-12-06")

    private val days = MoodMap.days(
        moodLogs = sad.map { log(it, DiaryMood.SAD) } + good.map { log(it, DiaryMood.GOOD) },
        diaries = emptyList(),
        items = emptyList(),
        links = emptyList(),
        routines = emptyList(),
        routineChecks = sad.map { check("phone", "늦게까지 폰 정리", it) } + good.map { check("walk", "아침 산책", it) },
        todos = emptyList(),
        readingLogs = emptyList(),
        walkRecords = WalkRecords(),
        zoneId = zone
    )

    @Test
    fun pickingAMoodShowsWhatWasDoneMoreAndLessOften() {
        var openedDay: LocalDate? = null
        compose.setContent {
            AppGoodWordsTheme {
                MoodMapScreen(days = days, aiEnabled = false, onAsk = { Result.success("") }, onOpenDay = { openedDay = it }, today = today)
            }
        }

        // 처음에는 행복한 순간이 골라져 있고, 칩마다 그런 날 수가 붙습니다.
        // 달력이 맨 위라 칩까지 내립니다.
        list().performScrollToNode(hasTestTag(moodMapChipTag(DiaryMood.SAD.name)))
        compose.onNodeWithTag(moodMapChipTag(MoodMapPick.Moment.key)).assertIsSelected()
        compose.onNodeWithText("😢 슬픔 3").assertIsDisplayed()
        compose.onNodeWithTag(moodMapChipTag(DiaryMood.SAD.name)).performClick()

        list().performScrollToNode(hasTestTag(moodMapSummaryTag))
        compose.onNodeWithText("😢 슬픔이 있었던 날 · 3일").assertIsDisplayed()
        list().performScrollToNode(hasTestTag(moodMapMoreTag("routine:phone")))
        compose.onNodeWithText("3일 100% / 50% ↑").assertIsDisplayed()
        list().performScrollToNode(hasTestTag(moodMapLessTag("routine:walk")))
        compose.onNodeWithText("0일 0% / 50% ↓").assertIsDisplayed()
        // 스위치를 끈 동안은 묻는 단추 대신 켜는 곳을 알려 줍니다.
        list().performScrollToNode(hasTestTag(moodMapAiOffTag))

        list().performScrollToNode(hasTestTag(moodMapDaysToggleTag))
        compose.onNodeWithTag(moodMapDaysToggleTag).performClick()
        list().performScrollToNode(hasTestTag(moodMapDayTag(LocalDate.parse("2026-12-03"))))
        compose.onNodeWithTag(moodMapDayTag(LocalDate.parse("2026-12-03"))).performClick()
        assertEquals(LocalDate.parse("2026-12-03"), openedDay)
    }

    @Test
    fun tooFewDaysSaysSoInsteadOfComparing() {
        compose.setContent {
            AppGoodWordsTheme {
                MoodMapScreen(days = days, aiEnabled = true, onAsk = { Result.success("") }, onOpenDay = {}, today = today)
            }
        }

        // 화남은 하루도 없습니다.
        list().performScrollToNode(hasTestTag(moodMapChipTag(DiaryMood.ANGRY.name)))
        compose.onNodeWithTag(moodMapChipTag(DiaryMood.ANGRY.name)).performClick()
        list().performScrollToNode(hasTestTag(moodMapFewDaysTag))
        compose.onNodeWithTag(moodMapFewDaysTag).assertIsDisplayed()
        compose.onNodeWithTag(moodMapAskTag).assertDoesNotExist()
    }

    @Test
    fun askingTheAiSendsTheShownReportAndShowsTheAnswer() {
        var asked: MoodMapReport? = null
        compose.setContent {
            AppGoodWordsTheme {
                MoodMapScreen(
                    days = days,
                    aiEnabled = true,
                    onAsk = { report -> asked = report; Result.success("슬픈 날엔 폰 정리를 오래 했네요.") },
                    onOpenDay = {},
                    today = today
                )
            }
        }

        list().performScrollToNode(hasTestTag(moodMapChipTag(DiaryMood.SAD.name)))
        compose.onNodeWithTag(moodMapChipTag(DiaryMood.SAD.name)).performClick()
        list().performScrollToNode(hasTestTag(moodMapAskTag))
        compose.onNodeWithTag(moodMapAskTag).performClick()
        compose.waitUntil(5_000) { asked != null }
        list().performScrollToNode(hasTestTag(moodMapAnswerTag))
        compose.onNodeWithText("슬픈 날엔 폰 정리를 오래 했네요.").assertIsDisplayed()
        assertEquals(MoodMapPick.Mood(DiaryMood.SAD), asked?.pick)
        assertEquals(3, asked?.dates?.size)
    }

    /** 기분 달력(2026-12-10) — 칸마다 그날 가장 많이 찍은 기분, 고른 칩의 날은 테두리, 누르면 그날, 앞날로는 넘기지 않음. */
    @Test
    fun theCalendarPaintsDaysAndOutlinesThePickedOnes() {
        var openedDay: LocalDate? = null
        compose.setContent {
            AppGoodWordsTheme {
                MoodMapScreen(days = days, aiEnabled = false, onAsk = { Result.success("") }, onOpenDay = { openedDay = it }, today = today)
            }
        }

        compose.onNodeWithTag(moodCalendarMonthTag).assertTextEquals("2026년 12월")
        compose.onNodeWithTag(moodCalendarNextTag).assertIsNotEnabled()
        compose.onNodeWithTag(moodCalendarDayTag(LocalDate.parse("2026-12-01"))).assertContentDescriptionEquals("1일 슬픔")
        compose.onNodeWithTag(moodCalendarDayTag(LocalDate.parse("2026-12-04"))).assertContentDescriptionEquals("4일 좋음")

        list().performScrollToNode(hasTestTag(moodMapChipTag(DiaryMood.SAD.name)))
        compose.onNodeWithTag(moodMapChipTag(DiaryMood.SAD.name)).performClick()
        list().performScrollToNode(hasTestTag(moodCalendarTag))
        compose.onNodeWithTag(moodCalendarDayTag(LocalDate.parse("2026-12-01"))).assertContentDescriptionEquals("1일 슬픔, 고른 날")
        compose.onNodeWithTag(moodCalendarDayTag(LocalDate.parse("2026-12-04"))).assertContentDescriptionEquals("4일 좋음")

        compose.onNodeWithTag(moodCalendarDayTag(LocalDate.parse("2026-12-02"))).performClick()
        assertEquals(LocalDate.parse("2026-12-02"), openedDay)

        compose.onNodeWithTag(moodCalendarPrevTag).performClick()
        compose.onNodeWithTag(moodCalendarMonthTag).assertTextEquals("2026년 11월")
        compose.onNodeWithTag(moodCalendarNextTag).assertIsEnabled()
    }

    private fun list() = compose.onNodeWithTag(moodMapListTag)

    private fun log(date: String, mood: DiaryMood) = MoodLogEntity(
        syncId = "mood-$date",
        updatedAt = millis(date),
        entryDate = date,
        mood = mood.name,
        createdAt = millis(date)
    )

    private fun check(routineSyncId: String, title: String, date: String) = RoutineCheckEntity(
        syncId = "check-$routineSyncId-$date",
        routineId = 1,
        routineSyncId = routineSyncId,
        routineTitle = title,
        checkedAt = millis(date) + 9 * 3_600_000L
    )

    private fun millis(date: String): Long = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
}
