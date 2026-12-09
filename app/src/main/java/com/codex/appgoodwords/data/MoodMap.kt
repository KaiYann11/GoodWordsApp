package com.codex.appgoodwords.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 기분 지도에서 고르는 것 — 행복한 순간을 남긴 날, 또는 한 기분이 있었던 날. */
sealed interface MoodMapPick {
    /** 저장·길에 쓰는 이름. 행복한 순간은 `MOMENT`, 기분은 [DiaryMood]의 이름입니다. */
    val key: String
    val label: String

    data object Moment : MoodMapPick {
        override val key: String = "MOMENT"
        override val label: String = "행복한 순간"
    }

    data class Mood(val mood: DiaryMood) : MoodMapPick {
        override val key: String = mood.name
        override val label: String = "${mood.emoji} ${mood.label}"
    }

    companion object {
        /** 칩의 차례 — 행복한 순간이 맨 앞, 그 뒤로 기분 고르기와 같은 차례입니다. */
        val all: List<MoodMapPick> = listOf(Moment) + DiaryMood.entries.map(::Mood)

        fun of(key: String?): MoodMapPick = all.firstOrNull { it.key == key?.trim() } ?: Moment
    }
}

/** 고른 날과 평소에 무엇을 했는지 견준 한 줄. 비율은 0~1입니다. */
data class MoodMapFactor(
    val key: String,
    val label: String,
    /** 고른 날 가운데 이것을 한 날 수. */
    val days: Int,
    val rate: Double,
    /** 평소(기분이나 행복한 순간을 남긴 모든 날) 가운데 이것을 한 날 수. */
    val baseDays: Int,
    val baseRate: Double
) {
    val gap: Double
        get() = rate - baseRate
}

/** 그날 행복한 순간에 함께 있었던 좋아하는 것과 그런 날 수. */
data class MoodMapLike(val syncId: String, val name: String, val days: Int)

/** 하나를 골랐을 때 보여 줄 것. */
data class MoodMapReport(
    val pick: MoodMapPick,
    /** 고른 날. 최근 날부터. */
    val dates: List<LocalDate>,
    /** 평소로 삼는 날 수(기분이나 행복한 순간을 남긴 모든 날). */
    val baseDayCount: Int,
    /** 그런 날 평소보다 자주 한 것. 차이가 큰 것부터. */
    val more: List<MoodMapFactor>,
    /** 그런 날 평소보다 덜 한 것. 차이가 큰 것부터. */
    val less: List<MoodMapFactor>,
    /** 그런 날 행복한 순간에 있었던 좋아하는 것. 날이 많은 것부터. */
    val likes: List<MoodMapLike>
) {
    /** 고른 날이 적거나 견줄 다른 날이 적으면 견주지 않고 날만 늘어놓습니다. */
    val enoughDays: Boolean
        get() = dates.size >= MoodMap.MIN_DAYS && baseDayCount - dates.size >= MoodMap.MIN_DAYS
}

/** 날마다 한 것을 미리 묶어 둔 것. 칩을 바꿀 때마다 기록 전체를 다시 훑지 않습니다. */
class MoodMapDays internal constructor(
    /** 날마다 한 것의 열쇠. */
    internal val facts: Map<LocalDate, Set<String>>,
    /** 그날 있었던 기분들. */
    internal val moods: Map<LocalDate, Set<DiaryMood>>,
    /** 행복한 순간을 남긴 날. */
    internal val momentDays: Set<LocalDate>,
    /** 날마다 행복한 순간에 있었던 좋아하는 것(syncId). */
    internal val likesByDay: Map<LocalDate, Set<String>>,
    internal val labels: Map<String, String>,
    internal val likeNames: Map<String, String>,
    /** 달력 칸의 기분 — 그날 가장 많이 찍은 기분([DayMood.mostFeltByDate]). */
    val calendar: Map<LocalDate, DiaryMood> = emptyMap()
) {
    /** 평소 — 기분이나 행복한 순간을 남긴 날. */
    val baseDays: Set<LocalDate> = moods.keys + momentDays

    fun daysOf(pick: MoodMapPick): Set<LocalDate> = when (pick) {
        MoodMapPick.Moment -> momentDays
        is MoodMapPick.Mood -> moods.filterValues { pick.mood in it }.keys
    }

    val isEmpty: Boolean
        get() = baseDays.isEmpty()

    companion object {
        val EMPTY = MoodMapDays(emptyMap(), emptyMap(), emptySet(), emptyMap(), emptyMap(), emptyMap())
    }
}

/**
 * 기분 지도 — 어떤 기분(또는 행복한 순간)이 있었던 날에 **평소보다 무엇을 자주 했는지**(사용자가 고름, 2026-12-09).
 * 처음 설계의 "행복 지도"를 기분마다 고를 수 있게 넓힌 것입니다.
 *
 * - **한 것만 셉니다.** 그날 밟은 루틴, 걸은 날([Walking.walkedDays]), 책을 읽은 날, 할 일을 끝낸 날, 일기를 쓴 날, 행복한
 *   순간을 남긴 날입니다. "안 한 것" 목록은 만들지 않습니다 — 덜 한 것([MoodMapReport.less])도 *한 날의 비율*이 평소보다 낮은 것입니다.
 * - **인과로 말하지 않습니다**([MoodPractice]와 같은 까닭). 화면도 "그런 날 이것을 자주 했습니다"까지만 말합니다.
 * - 평소는 기분이나 행복한 순간을 남긴 모든 날입니다. 아무것도 남기지 않은 날은 무슨 기분이었는지 모르니 넣지 않습니다.
 * - 좋아하는 것은 그날 **행복한 순간**에 직접 이었거나 순간의 글에 이름이 나온 것만 봅니다. 일기 글은 훑지 않습니다 —
 *   잠근 일기의 내용이 이름으로 새어 나오지 않게 합니다.
 * - 저장하지 않습니다. 기록이 바뀌면 다시 셉니다.
 */
object MoodMap {
    /** 고른 날이 이보다 적으면 견주지 않습니다. 이틀로 "그런 날엔"이라 할 수 없습니다. */
    const val MIN_DAYS = 3

    /** 평소와 이만큼(비율) 넘게 차이 나야 보여 줍니다. */
    const val MIN_GAP = 0.10

    /** 한 것이 이틀보다 적으면(고른 날과 평소 모두) 우연으로 보고 뺍니다. */
    const val MIN_FACT_DAYS = 2

    const val MORE_SHOWN = 6
    const val LESS_SHOWN = 4
    const val LIKES_SHOWN = 6

    const val WALK = "walk"
    const val READING = "reading"
    const val TODO = "todo"
    const val DIARY = "diary"
    const val MOMENT = "moment"
    private const val ROUTINE_PREFIX = "routine:"

    fun days(
        moodLogs: List<MoodLogEntity>,
        diaries: List<DiaryEntity>,
        items: List<ContentItemEntity>,
        links: List<RecordLinkEntity>,
        routines: List<RoutineEntity>,
        routineChecks: List<RoutineCheckEntity>,
        todos: List<TodoEntity>,
        readingLogs: List<BookReadingLogEntity>,
        walkRecords: WalkRecords,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MoodMapDays {
        val moods = DayMood.feltByDate(moodLogs, diaries)
        val facts = mutableMapOf<LocalDate, MutableSet<String>>()
        val labels = linkedMapOf(
            WALK to "걷기",
            READING to "책 읽기",
            TODO to "할 일 끝냄",
            DIARY to "일기 씀",
            MOMENT to "행복한 순간 남김"
        )
        fun add(date: LocalDate, key: String) {
            facts.getOrPut(date) { mutableSetOf() }.add(key)
        }

        // 루틴은 syncId로 묶어 이름을 바꿔도 한 줄입니다. 이름은 지금 루틴의 것, 지운 루틴이면 체크에 남은 이름입니다.
        val routineTitles = routines.associate { it.syncId to it.title }
        routineChecks.forEach { check ->
            val id = check.routineSyncId.ifBlank { check.routineTitle.trim() }
            if (id.isBlank()) return@forEach
            val key = ROUTINE_PREFIX + id
            labels.getOrPut(key) { routineTitles[check.routineSyncId]?.takeIf { it.isNotBlank() } ?: check.routineTitle }
            add(toDate(check.checkedAt, zoneId), key)
        }
        Walking.walkedDays(walkRecords, zoneId).forEach { add(it, WALK) }
        readingLogs.forEach { log -> parseDate(log.readDate)?.let { add(it, READING) } }
        todos.forEach { todo -> todo.doneAt?.takeIf { it > 0L }?.let { add(toDate(it, zoneId), TODO) } }
        diaries.forEach { diary -> parseDate(diary.entryDate)?.let { add(it, DIARY) } }

        val likes = items.filter { it.type == ContentType.LIKE }
        val linkedLikes = Happy.likesByMoment(items, links)
        val momentDays = mutableSetOf<LocalDate>()
        val likesByDay = mutableMapOf<LocalDate, MutableSet<String>>()
        items.filter { it.type == ContentType.HAPPY_MOMENT }.forEach { moment ->
            val date = Happy.dateOf(moment.createdAt, zoneId)
            momentDays += date
            add(date, MOMENT)
            val present = linkedLikes[moment.syncId].orEmpty() + Happy.likesNamedIn(moment.body, likes)
            if (present.isNotEmpty()) likesByDay.getOrPut(date) { mutableSetOf() }.addAll(present.map { it.syncId })
        }

        return MoodMapDays(
            facts = facts,
            moods = moods,
            momentDays = momentDays,
            likesByDay = likesByDay,
            labels = labels,
            likeNames = likes.associate { it.syncId to it.title },
            calendar = DayMood.mostFeltByDate(moodLogs, diaries)
        )
    }

    /** 칩마다 그런 날 수. */
    fun counts(days: MoodMapDays): Map<MoodMapPick, Int> =
        MoodMapPick.all.associateWith { days.daysOf(it).size }

    fun report(days: MoodMapDays, pick: MoodMapPick): MoodMapReport {
        val picked = days.daysOf(pick)
        val base = days.baseDays
        val dates = picked.sortedDescending()
        val likes = picked.flatMap { days.likesByDay[it].orEmpty() }
            .groupingBy { it }.eachCount()
            .mapNotNull { (syncId, count) -> days.likeNames[syncId]?.let { MoodMapLike(syncId, it, count) } }
            .sortedWith(compareByDescending<MoodMapLike> { it.days }.thenBy { it.name })
            .take(LIKES_SHOWN)
        val empty = MoodMapReport(pick, dates, base.size, emptyList(), emptyList(), likes)
        if (!empty.enoughDays) return empty

        val factors = days.labels.mapNotNull { (key, label) ->
            // 행복한 순간을 고르면 순간을 남긴 날은 언제나 다 차서 견줄 것이 못 됩니다.
            if (pick == MoodMapPick.Moment && key == MOMENT) return@mapNotNull null
            val inPicked = picked.count { key in days.facts[it].orEmpty() }
            val inBase = base.count { key in days.facts[it].orEmpty() }
            if (inPicked < MIN_FACT_DAYS && inBase < MIN_FACT_DAYS) return@mapNotNull null
            MoodMapFactor(
                key = key,
                label = label,
                days = inPicked,
                rate = inPicked.toDouble() / picked.size,
                baseDays = inBase,
                baseRate = inBase.toDouble() / base.size
            )
        }
        val order = compareByDescending<MoodMapFactor> { kotlin.math.abs(it.gap) }.thenBy { it.label }
        return empty.copy(
            more = factors.filter { it.gap >= MIN_GAP && it.days >= MIN_FACT_DAYS }.sortedWith(order).take(MORE_SHOWN),
            less = factors.filter { it.gap <= -MIN_GAP }.sortedWith(order).take(LESS_SHOWN)
        )
    }

    /** "78%" — 반올림한 백분율. */
    fun percent(rate: Double): String = "${(rate * 100).let { kotlin.math.round(it).toInt() }}%"

    private fun parseDate(value: String): LocalDate? =
        value.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun toDate(millis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
}
