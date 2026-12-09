package com.codex.appgoodwords.data

import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId

/** 한 해에 가장 많았던 것 하나 — 이름과 횟수(또는 날수). */
data class YearTop(val label: String, val count: Int)

/**
 * 한 해를 숫자로 — 올해 돌아보기(사용자가 고름, 2026-12-10 — 숫자 카드 + AI 한 해 편지는 스위치).
 *
 * 모두 기록에서 그때그때 셉니다([YearReview.of]). 저장하지 않으니 지난 기록을 고치면 숫자도 따라 바뀝니다.
 */
data class YearReviewSummary(
    val year: Int,
    /** 읽음을 누른 횟수(보관함의 *오늘 읽음*과 같은 기록 — 하루에 한 글귀는 한 번). */
    val quoteReads: Int = 0,
    /** 한 번이라도 읽은 글귀 수. */
    val quotesRead: Int = 0,
    val topQuote: YearTop? = null,
    val routineChecks: Int = 0,
    val routineDays: Int = 0,
    val topRoutine: YearTop? = null,
    /** 그해 안에서 가장 길게 이어 간 루틴과 그 날수(하는 요일만 셈 — [DayStreak.best]). */
    val longestRoutine: YearTop? = null,
    val booksFinished: List<String> = emptyList(),
    val readingDays: Int = 0,
    val totalSteps: Long = 0,
    val walkedDays: Int = 0,
    val diaries: Int = 0,
    val moodDays: Int = 0,
    val topMood: DiaryMood? = null,
    val topMoodDays: Int = 0,
    val moments: Int = 0,
    /** 행복한 순간에 가장 자주 함께한 좋아하는 것과 그런 날수(기분 지도와 같은 셈 — 이어 두었거나 순간의 글에 이름이 나온 것). */
    val topLike: YearTop? = null,
    val todosDone: Int = 0,
    /** 무엇이든 남긴 날. */
    val activeDays: Int = 0
) {
    val isEmpty: Boolean
        get() = activeDays == 0

    /** 가장 많던 기분이 기분을 남긴 날의 몇 %인지. */
    val topMoodShare: Double
        get() = if (moodDays == 0) 0.0 else topMoodDays.toDouble() / moodDays
}

/** 올해 돌아보기를 셀 기록들. 화면은 해만 바꿔 다시 셉니다. */
data class YearReviewSource(
    val items: List<ContentItemEntity> = emptyList(),
    val events: List<ExposureEventEntity> = emptyList(),
    val routines: List<RoutineEntity> = emptyList(),
    val routineChecks: List<RoutineCheckEntity> = emptyList(),
    val books: List<BookEntity> = emptyList(),
    val readingLogs: List<BookReadingLogEntity> = emptyList(),
    val walkRecords: WalkRecords = WalkRecords(),
    val diaries: List<DiaryEntity> = emptyList(),
    val moodLogs: List<MoodLogEntity> = emptyList(),
    val todos: List<TodoEntity> = emptyList(),
    /** 좋아하는 것은 기분 지도가 이미 날마다 모아 둔 것을 씁니다([MoodMapDays.likesByDay]). */
    val moodMap: MoodMapDays = MoodMapDays.EMPTY
)

object YearReview {
    /**
     * 처음 열 때의 해. **1월에는 지난해**입니다 — 막 끝난 해를 돌아보는 달이라, 1월 1일에 열었는데 올해가 비어 있으면 안 됩니다.
     */
    fun defaultYear(today: LocalDate): Int = if (today.month == Month.JANUARY) today.year - 1 else today.year

    /** 홈 돌아보기 칸 맨 위에 카드를 띄우는 때 — 12월과 1월(사용자가 고름, 2026-12-10). 다른 달에는 칸 아래 작은 문으로만. */
    fun isSeason(today: LocalDate): Boolean = today.month == Month.DECEMBER || today.month == Month.JANUARY

    /** 기록이 있는 해들, 오래된 것부터. 처음 열 해는 기록이 없어도 넣습니다. */
    fun years(source: YearReviewSource, today: LocalDate, zoneId: ZoneId = ZoneId.systemDefault()): List<Int> {
        val years = sortedSetOf(defaultYear(today))
        activeDates(source, zoneId).mapTo(years) { it.year }
        return years.filter { it <= today.year }
    }

    fun of(source: YearReviewSource, year: Int, zoneId: ZoneId = ZoneId.systemDefault()): YearReviewSummary {
        fun inYear(date: LocalDate?): Boolean = date != null && date.year == year
        fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()

        // 글귀 — 읽음(CONFIRMED)만. 지운 글귀도 읽은 횟수에는 남지만, 가장 많이 읽은 글귀는 지금 보관함에 있는 것만 이름을 붙입니다.
        val itemsBySyncId = source.items.associateBy { it.syncId }
        val itemsById = source.items.associateBy { it.id }
        val reads = source.events.filter {
            it.eventType == ExposureEventType.CONFIRMED && it.contentType.isReadingContent && inYear(dateOf(it.occurredAt))
        }
        val readsByQuote = reads.groupBy { it.contentItemSyncId.ifBlank { "id:${it.contentItemId}" } }
        val topQuote = readsByQuote
            .mapNotNull { (key, events) ->
                val item = itemsBySyncId[key] ?: itemsById[events.first().contentItemId]?.takeIf { key.startsWith("id:") }
                item?.let { Triple(quoteLabel(it), events.size, events.maxOf { e -> e.occurredAt }) }
            }
            .maxWithOrNull(compareBy<Triple<String, Int, Long>> { it.second }.thenBy { it.third })
            ?.let { YearTop(it.first, it.second) }

        // 루틴 — 이름을 바꿔도 한 줄(기분 지도와 같은 열쇠). 이름은 지금 이름.
        val routinesBySyncId = source.routines.associateBy { it.syncId }
        val checks = source.routineChecks.filter { inYear(dateOf(it.checkedAt)) }
        val checksByRoutine = checks.groupBy { it.routineSyncId.ifBlank { "title:${it.routineTitle}" } }
        fun routineLabel(key: String, sample: RoutineCheckEntity): String =
            routinesBySyncId[key]?.title ?: sample.routineTitle
        val topRoutine = checksByRoutine
            .map { (key, list) -> Triple(routineLabel(key, list.first()), list.size, list.maxOf { it.checkedAt }) }
            .maxWithOrNull(compareBy<Triple<String, Int, Long>> { it.second }.thenBy { it.third })
            ?.let { YearTop(it.first, it.second) }
        val longestRoutine = checksByRoutine
            .map { (key, list) ->
                val routine = routinesBySyncId[key]
                val days = list.mapTo(mutableSetOf()) { dateOf(it.checkedAt) }
                val best = if (routine != null) DayStreak.best(days) { RoutineSchedule.isOn(routine, it) } else DayStreak.best(days)
                Triple(routineLabel(key, list.first()), best, list.maxOf { it.checkedAt })
            }
            .filter { it.second >= 2 }
            .maxWithOrNull(compareBy<Triple<String, Int, Long>> { it.second }.thenBy { it.third })
            ?.let { YearTop(it.first, it.second) }

        // 책 — 다 읽은 때가 그해인 것, 읽은 날(진도·다 읽음을 남긴 날).
        val booksFinished = source.books
            .filter { book -> book.finishedAt?.let { inYear(dateOf(it)) } == true }
            .sortedBy { it.finishedAt }
            .map { it.title }
        val readingDays = source.readingLogs.mapNotNullTo(mutableSetOf()) { parse(it.readDate)?.takeIf(::inYear) }

        // 걸음 — 하루치 걸음의 합과, 홈과 같은 기준으로 걸은 날.
        val stepsByDate = Walking.stepsByDate(source.walkRecords).filterKeys(::inYear)
        val walked = Walking.walkedDays(source.walkRecords, zoneId).filter(::inYear)

        // 기분 — 그날의 기분([DayMood.byDate])으로 날을 셉니다. 가장 많던 기분이 같으면 좋은 쪽(위)을 먼저.
        val moodByDate = DayMood.byDate(source.moodLogs, source.diaries).filterKeys(::inYear)
        val topMoodEntry = moodByDate.values.groupingBy { it }.eachCount()
            .maxWithOrNull(compareBy<Map.Entry<DiaryMood, Int>> { it.value }.thenByDescending { it.key.rank })
        val diaryDates = source.diaries.mapNotNull { parse(it.entryDate)?.takeIf(::inYear) }

        // 행복한 순간과, 그 순간들에 가장 자주 함께한 좋아하는 것(날수).
        val momentItems = source.items.filter { it.type == ContentType.HAPPY_MOMENT && inYear(dateOf(it.createdAt)) }
        val topLike = source.moodMap.likesByDay
            .filterKeys(::inYear)
            .values.flatten()
            .groupingBy { it }.eachCount()
            .maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { source.moodMap.likeNames[it.key].orEmpty() })
            ?.let { (syncId, days) -> source.moodMap.likeNames[syncId]?.let { YearTop(it, days) } }

        val todosDone = source.todos.mapNotNull { todo -> todo.doneAt?.let(::dateOf)?.takeIf(::inYear) }

        val active = mutableSetOf<LocalDate>()
        reads.mapTo(active) { dateOf(it.occurredAt) }
        checks.mapTo(active) { dateOf(it.checkedAt) }
        active += readingDays
        active += walked
        active += moodByDate.keys
        active += diaryDates
        momentItems.mapTo(active) { dateOf(it.createdAt) }
        active += todosDone

        return YearReviewSummary(
            year = year,
            quoteReads = reads.size,
            quotesRead = readsByQuote.size,
            topQuote = topQuote,
            routineChecks = checks.size,
            routineDays = checks.mapTo(mutableSetOf()) { dateOf(it.checkedAt) }.size,
            topRoutine = topRoutine,
            longestRoutine = longestRoutine,
            booksFinished = booksFinished,
            readingDays = readingDays.size,
            totalSteps = stepsByDate.values.sumOf { it.toLong() },
            walkedDays = walked.size,
            diaries = diaryDates.size,
            moodDays = moodByDate.size,
            topMood = topMoodEntry?.key,
            topMoodDays = topMoodEntry?.value ?: 0,
            moments = momentItems.size,
            topLike = topLike,
            todosDone = todosDone.size,
            activeDays = active.size
        )
    }

    /** 무엇이든 남긴 날 — 해 목록을 만들 때만 씁니다. */
    private fun activeDates(source: YearReviewSource, zoneId: ZoneId): Set<LocalDate> {
        fun dateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
        val dates = mutableSetOf<LocalDate>()
        source.events.filter { it.eventType == ExposureEventType.CONFIRMED }.mapTo(dates) { dateOf(it.occurredAt) }
        source.routineChecks.mapTo(dates) { dateOf(it.checkedAt) }
        source.diaries.mapNotNullTo(dates) { parse(it.entryDate) }
        source.moodLogs.mapNotNullTo(dates) { parse(it.entryDate) }
        source.readingLogs.mapNotNullTo(dates) { parse(it.readDate) }
        return dates
    }

    /** 글귀의 이름 — 제목이 있으면 제목, 없으면 글의 앞부분. */
    fun quoteLabel(item: ContentItemEntity): String =
        item.title.ifBlank { item.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty() }
            .trim().let { if (it.length > QUOTE_LABEL_LENGTH) it.take(QUOTE_LABEL_LENGTH).trimEnd() + "…" else it }

    private fun parse(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()

    private const val QUOTE_LABEL_LENGTH = 40
}
