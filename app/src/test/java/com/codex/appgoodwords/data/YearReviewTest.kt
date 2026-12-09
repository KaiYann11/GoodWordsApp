package com.codex.appgoodwords.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 올해 돌아보기(2026-12-10) — 한 해를 갈래마다 숫자로. 그해 것만 세고, 이름은 지금 이름, 1월에는 지난해부터.
 * 기분 달력의 칸 색(그날 가장 많이 찍은 기분)도 여기서 봅니다.
 */
class YearReviewTest {
    private val zone = ZoneId.of("Asia/Seoul")

    @Test
    fun countsOnlyThatYearAcrossEveryKind() {
        val quoteA = quote(1, "a", "꾸준함은 재능을 이긴다")
        val quoteB = quote(2, "b", "")
        val walkRoutine = RoutineEntity(id = 1, syncId = "walk", title = "아침 산책(새 이름)")
        val source = YearReviewSource(
            items = listOf(quoteA, quoteB.copy(body = "첫 줄\n둘째 줄"), moment("m1", "2026-03-01"), moment("m0", "2025-12-31")),
            events = listOf(
                read(quoteA, "2026-01-02"), read(quoteA, "2026-01-03"), read(quoteB, "2026-02-01"),
                read(quoteA, "2025-12-30"), // 지난해
                ExposureEventEntity(
                    contentItemId = 1, contentItemSyncId = "a", contentTitle = "a", contentType = ContentType.QUOTE,
                    eventType = ExposureEventType.SURFACED, trigger = ExposureTrigger.WIDGET_REFRESH, occurredAt = millis("2026-01-04")
                )
            ),
            routines = listOf(walkRoutine),
            routineChecks = listOf("2026-05-01", "2026-05-02", "2026-05-03", "2026-05-05").map { check("walk", "아침 산책", it) } +
                check("read", "독서", "2026-05-01") + check("walk", "아침 산책", "2025-05-01"),
            books = listOf(
                BookEntity(title = "아주 작은 습관", status = BookStatus.FINISHED.name, finishedAt = millis("2026-04-10")),
                BookEntity(title = "지난해 책", status = BookStatus.FINISHED.name, finishedAt = millis("2025-04-10")),
                BookEntity(title = "읽는 중")
            ),
            readingLogs = listOf(BookReadingLogEntity(readDate = "2026-04-01"), BookReadingLogEntity(readDate = "2026-04-02")),
            walkRecords = WalkRecords(
                stepCounts = listOf(StepCountEntity(date = "2026-06-01", steps = 6_000), StepCountEntity(date = "2026-06-02", steps = 1_000)),
                goalSteps = 5_000
            ),
            diaries = listOf(DiaryEntity(syncId = "d1", entryDate = "2026-07-01", mood = DiaryMood.GOOD.name)),
            moodLogs = listOf(log("2026-07-02", DiaryMood.GOOD), log("2026-07-03", DiaryMood.SAD)),
            todos = listOf(
                TodoEntity(title = "끝냄", dueDate = "2026-08-01", doneAt = millis("2026-08-01")),
                TodoEntity(title = "아직", dueDate = "2026-08-02")
            )
        )

        val summary = YearReview.of(source, 2026, zone)

        assertEquals(3, summary.quoteReads)
        assertEquals(2, summary.quotesRead)
        assertEquals(YearTop("꾸준함은 재능을 이긴다", 2), summary.topQuote)
        assertEquals(5, summary.routineChecks)
        assertEquals(4, summary.routineDays)
        // 이름을 바꿔도 한 줄이고, 이름은 지금 이름입니다.
        assertEquals(YearTop("아침 산책(새 이름)", 4), summary.topRoutine)
        assertEquals(YearTop("아침 산책(새 이름)", 3), summary.longestRoutine)
        assertEquals(listOf("아주 작은 습관"), summary.booksFinished)
        assertEquals(2, summary.readingDays)
        assertEquals(7_000L, summary.totalSteps)
        assertEquals(1, summary.walkedDays)
        assertEquals(1, summary.diaries)
        assertEquals(3, summary.moodDays)
        assertEquals(DiaryMood.GOOD, summary.topMood)
        assertEquals(2, summary.topMoodDays)
        assertEquals(1, summary.moments)
        assertEquals(1, summary.todosDone)
        assertFalse(summary.isEmpty)
    }

    @Test
    fun aQuoteWithoutTitleIsNamedByItsFirstLine() {
        val untitled = quote(2, "b", "").copy(body = "\n첫 줄입니다\n둘째 줄")
        val summary = YearReview.of(YearReviewSource(items = listOf(untitled), events = listOf(read(untitled, "2026-02-01"))), 2026, zone)

        assertEquals("첫 줄입니다", summary.topQuote?.label)
    }

    @Test
    fun aYearWithNothingIsEmpty() {
        val summary = YearReview.of(YearReviewSource(moodLogs = listOf(log("2025-03-01", DiaryMood.GOOD))), 2026, zone)

        assertTrue(summary.isEmpty)
        assertNull(summary.topMood)
    }

    @Test
    fun januaryOpensLastYearAndTheSeasonIsDecemberAndJanuary() {
        assertEquals(2026, YearReview.defaultYear(LocalDate.parse("2027-01-05")))
        assertEquals(2026, YearReview.defaultYear(LocalDate.parse("2026-12-10")))
        assertEquals(2026, YearReview.defaultYear(LocalDate.parse("2026-06-10")))
        assertTrue(YearReview.isSeason(LocalDate.parse("2026-12-01")))
        assertTrue(YearReview.isSeason(LocalDate.parse("2027-01-31")))
        assertFalse(YearReview.isSeason(LocalDate.parse("2027-02-01")))
    }

    @Test
    fun yearsWithRecordsAreListedOldestFirstAndNeverInTheFuture() {
        val source = YearReviewSource(moodLogs = listOf(log("2024-03-01", DiaryMood.GOOD), log("2026-03-01", DiaryMood.GOOD)))

        assertEquals(listOf(2024, 2026), YearReview.years(source, LocalDate.parse("2026-12-10"), zone))
    }

    @Test
    fun theCalendarPaintsTheMostLoggedMoodAndTiesGoToTheLaterOne() {
        val moods = DayMood.mostFeltByDate(
            logs = listOf(
                log("2026-12-01", DiaryMood.GOOD, 1), log("2026-12-01", DiaryMood.GOOD, 2), log("2026-12-01", DiaryMood.TIRED, 3),
                log("2026-12-02", DiaryMood.SAD, 1), log("2026-12-02", DiaryMood.GOOD, 2)
            ),
            diaries = listOf(
                DiaryEntity(syncId = "d1", entryDate = "2026-12-01", mood = DiaryMood.ANGRY.name),
                DiaryEntity(syncId = "d3", entryDate = "2026-12-03", mood = DiaryMood.NEUTRAL.name)
            )
        )

        // 아침 내내 좋았고 밤에 한 번 지쳤으면 좋음 — 찍은 기분이 있는 날은 일기 기분을 보지 않습니다.
        assertEquals(DiaryMood.GOOD, moods[LocalDate.parse("2026-12-01")])
        // 한 번씩이면 늦게 찍은 것.
        assertEquals(DiaryMood.GOOD, moods[LocalDate.parse("2026-12-02")])
        // 찍은 것이 없는 날은 일기의 기분.
        assertEquals(DiaryMood.NEUTRAL, moods[LocalDate.parse("2026-12-03")])
    }

    private fun quote(id: Long, syncId: String, title: String) =
        ContentItemEntity(id = id, syncId = syncId, type = ContentType.QUOTE, title = title, body = "본문 $syncId")

    private fun moment(syncId: String, date: String) = ContentItemEntity(
        syncId = syncId, type = ContentType.HAPPY_MOMENT, title = "순간", body = "순간", createdAt = millis(date) + 12 * 3_600_000L
    )

    private fun read(item: ContentItemEntity, date: String) = ExposureEventEntity(
        contentItemId = item.id,
        contentItemSyncId = item.syncId,
        contentTitle = item.title,
        contentType = item.type,
        eventType = ExposureEventType.CONFIRMED,
        trigger = ExposureTrigger.MANUAL_REFRESH,
        occurredAt = millis(date) + 8 * 3_600_000L
    )

    private fun check(routineSyncId: String, title: String, date: String) = RoutineCheckEntity(
        syncId = "check-$routineSyncId-$date",
        routineId = 1,
        routineSyncId = routineSyncId,
        routineTitle = title,
        checkedAt = millis(date) + 9 * 3_600_000L
    )

    private fun log(date: String, mood: DiaryMood, minute: Int = 0) = MoodLogEntity(
        syncId = "mood-$date-$mood-$minute",
        updatedAt = millis(date) + minute * 60_000L,
        entryDate = date,
        mood = mood.name,
        createdAt = millis(date) + minute * 60_000L
    )

    private fun millis(date: String): Long = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
}
