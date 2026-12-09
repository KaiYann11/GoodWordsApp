package com.codex.appgoodwords.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 기분 지도(사용자가 고름, 2026-12-09) — 고른 기분이나 행복한 순간이 있었던 날에 평소보다 자주/덜 한 것.
 * 한 것만 세고, 날이 적으면 견주지 않고, 일기 글은 훑지 않습니다.
 */
class MoodMapTest {
    private val zone = ZoneId.of("Asia/Seoul")

    @Test
    fun aDayCountsForEveryMoodFeltThatDay() {
        // 낮에 슬펐다가 저녁에 좋아진 날도 슬픔이 있었던 날입니다(그날의 기분은 마지막 것 하나지만).
        val felt = DayMood.feltByDate(
            logs = listOf(log("2026-12-01", DiaryMood.SAD, 1), log("2026-12-01", DiaryMood.GOOD, 2)),
            diaries = listOf(diary("2026-12-01", DiaryMood.TIRED))
        )

        assertEquals(setOf(DiaryMood.SAD, DiaryMood.GOOD, DiaryMood.TIRED), felt[LocalDate.parse("2026-12-01")])
    }

    @Test
    fun whatWasDoneMoreOftenOnPickedDaysComesFirst() {
        // 슬픈 날 사흘 가운데 사흘 다 늦게까지 폰 정리, 다른 날 사흘은 하루도 없음.
        val sad = listOf("2026-12-01", "2026-12-02", "2026-12-03")
        val good = listOf("2026-12-04", "2026-12-05", "2026-12-06")
        val days = days(
            logs = sad.map { log(it, DiaryMood.SAD) } + good.map { log(it, DiaryMood.GOOD) },
            checks = sad.map { check("phone", "늦게까지 폰 정리", it) } + good.map { check("walk", "아침 산책", it) }
        )

        val report = MoodMap.report(days, MoodMapPick.Mood(DiaryMood.SAD))

        assertTrue(report.enoughDays)
        assertEquals(3, report.dates.size)
        assertEquals(6, report.baseDayCount)
        assertEquals(listOf("늦게까지 폰 정리"), report.more.map { it.label })
        assertEquals(1.0, report.more.single().rate, 0.0001)
        assertEquals(0.5, report.more.single().baseRate, 0.0001)
        assertEquals(listOf("아침 산책"), report.less.map { it.label })
        assertEquals(0, report.less.single().days)
        // 최근 날부터.
        assertEquals(LocalDate.parse("2026-12-03"), report.dates.first())
    }

    @Test
    fun tooFewDaysListsTheDaysWithoutComparing() {
        val days = days(
            logs = listOf(log("2026-12-01", DiaryMood.ANGRY), log("2026-12-02", DiaryMood.ANGRY)) +
                (3..9).map { log("2026-12-0$it", DiaryMood.GOOD) },
            checks = listOf(check("a", "명상", "2026-12-01"), check("a", "명상", "2026-12-02"))
        )

        val report = MoodMap.report(days, MoodMapPick.Mood(DiaryMood.ANGRY))

        assertFalse(report.enoughDays)
        assertEquals(2, report.dates.size)
        assertTrue(report.more.isEmpty() && report.less.isEmpty())
    }

    @Test
    fun notEnoughOtherDaysAlsoSkipsTheComparison() {
        // 모든 날이 같은 기분이면 평소가 곧 그 날들이라 견줄 것이 없습니다.
        val all = (1..5).map { "2026-12-0$it" }
        val days = days(logs = all.map { log(it, DiaryMood.GOOD) })

        assertFalse(MoodMap.report(days, MoodMapPick.Mood(DiaryMood.GOOD)).enoughDays)
    }

    @Test
    fun momentDaysAreTheirOwnPickAndCountLikesInThoseMoments() {
        val coffee = like("coffee", "커피")
        val walkLike = like("sea", "바다")
        val moments = listOf(
            moment("m1", "2026-12-01", "카페에서 커피 한 잔"),
            moment("m2", "2026-12-02", "커피 마시며 책"),
            moment("m3", "2026-12-03", "그냥 좋았다")
        )
        val days = days(
            logs = (4..9).map { log("2026-12-0$it", DiaryMood.NEUTRAL) },
            items = moments + coffee + walkLike,
            // 직접 이은 것도 셉니다.
            links = listOf(link("l1", "m3", "sea"))
        )

        val report = MoodMap.report(days, MoodMapPick.Moment)

        assertEquals(3, report.dates.size)
        assertEquals(9, report.baseDayCount)
        assertEquals(listOf("커피" to 2, "바다" to 1), report.likes.map { it.name to it.days })
        // 순간을 고르면 "행복한 순간 남김"은 늘 100%라 견주지 않습니다.
        assertFalse((report.more + report.less).any { it.key == MoodMap.MOMENT })
    }

    @Test
    fun countsPerChipFollowTheChipOrder() {
        val days = days(logs = listOf(log("2026-12-01", DiaryMood.SAD), log("2026-12-02", DiaryMood.SAD)))

        val counts = MoodMap.counts(days)

        assertEquals(MoodMapPick.all, counts.keys.toList())
        assertEquals(2, counts[MoodMapPick.Mood(DiaryMood.SAD)])
        assertEquals(0, counts[MoodMapPick.Moment])
    }

    @Test
    fun aRoutineIsOneLineEvenAfterRenamingIt() {
        val sad = listOf("2026-12-01", "2026-12-02", "2026-12-03")
        val days = days(
            logs = sad.map { log(it, DiaryMood.SAD) } + (4..6).map { log("2026-12-0$it", DiaryMood.GOOD) },
            checks = listOf(check("r", "옛 이름", sad[0]), check("r", "옛 이름", sad[1]), check("r", "새 이름", sad[2])),
            routines = listOf(RoutineEntity(id = 1, syncId = "r", title = "새 이름"))
        )

        val more = MoodMap.report(days, MoodMapPick.Mood(DiaryMood.SAD)).more

        assertEquals(listOf("새 이름"), more.map { it.label })
        assertEquals(3, more.single().days)
    }

    @Test
    fun diaryTextIsNotSearchedForLikes() {
        // 잠근 일기의 글이 좋아하는 것 이름으로 새어 나오면 안 됩니다.
        val days = days(
            logs = (1..6).map { log("2026-12-0$it", DiaryMood.SAD) },
            items = listOf(like("coffee", "커피")),
            diaries = listOf(DiaryEntity(syncId = "d", entryDate = "2026-12-01", body = "커피를 마셨다", mood = "SAD"))
        )

        assertTrue(MoodMap.report(days, MoodMapPick.Mood(DiaryMood.SAD)).likes.isEmpty())
    }

    @Test
    fun pickKeysRoundTripAndUnknownFallsBackToMoments() {
        MoodMapPick.all.forEach { assertEquals(it, MoodMapPick.of(it.key)) }
        assertEquals(MoodMapPick.Moment, MoodMapPick.of("모름"))
        assertEquals("78%", MoodMap.percent(0.778))
    }

    private fun days(
        logs: List<MoodLogEntity> = emptyList(),
        diaries: List<DiaryEntity> = emptyList(),
        items: List<ContentItemEntity> = emptyList(),
        links: List<RecordLinkEntity> = emptyList(),
        routines: List<RoutineEntity> = emptyList(),
        checks: List<RoutineCheckEntity> = emptyList()
    ) = MoodMap.days(
        moodLogs = logs,
        diaries = diaries,
        items = items,
        links = links,
        routines = routines,
        routineChecks = checks,
        todos = emptyList(),
        readingLogs = emptyList(),
        walkRecords = WalkRecords(),
        zoneId = zone
    )

    private fun log(date: String, mood: DiaryMood, minute: Int = 0) = MoodLogEntity(
        syncId = "mood-$date-$mood-$minute",
        updatedAt = millis(date) + minute * 60_000L,
        entryDate = date,
        mood = mood.name,
        createdAt = millis(date) + minute * 60_000L
    )

    private fun diary(date: String, mood: DiaryMood) = DiaryEntity(syncId = "diary-$date", entryDate = date, mood = mood.name)

    private fun check(routineSyncId: String, title: String, date: String) = RoutineCheckEntity(
        syncId = "check-$routineSyncId-$date",
        routineId = 1,
        routineSyncId = routineSyncId,
        routineTitle = title,
        checkedAt = millis(date) + 9 * 3_600_000L
    )

    private fun moment(syncId: String, date: String, text: String) = ContentItemEntity(
        syncId = syncId,
        type = ContentType.HAPPY_MOMENT,
        title = Happy.titleOf(text),
        body = text,
        createdAt = millis(date) + 12 * 3_600_000L
    )

    private fun like(syncId: String, name: String) = ContentItemEntity(
        syncId = syncId,
        type = ContentType.LIKE,
        title = name,
        body = ""
    )

    private fun link(syncId: String, from: String, to: String) = RecordLinkEntity(
        syncId = syncId,
        fromKind = RecordKind.CONTENT_ITEM.name,
        fromSyncId = from,
        toKind = RecordKind.CONTENT_ITEM.name,
        toSyncId = to
    )

    private fun millis(date: String): Long = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
}
