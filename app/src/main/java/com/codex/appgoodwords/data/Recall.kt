package com.codex.appgoodwords.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

/**
 * 되새김 알림에 넣을 수 있는 갈래(사용자가 정함, 2026-12-17 — 원칙·금지·행복한 순간·목표 넷 다).
 *
 * 글귀 알림과 따로 둡니다. "내가 적은 것은 글귀 알림·위젯에 오지 않는다"는 규칙([ContentType.isPersonalRecord])은
 * 그대로이고, 이 알림은 **내 원칙·내 금지처럼 내 것임을 밝히고** 따로 켠 사람에게만 옵니다.
 */
enum class RecallKind(val label: String, val types: List<ContentType>) {
    PRINCIPLE("원칙", listOf(ContentType.PRINCIPLE)),
    NOT_TO_DO("금지", listOf(ContentType.NOT_TO_DO)),
    HAPPY("행복한 순간", listOf(ContentType.HAPPY_MOMENT)),
    GOAL("목표·이상향·롤모델", ContentType.goalTypes);

    companion object {
        fun of(type: ContentType): RecallKind? = entries.firstOrNull { type in it.types }

        /** 저장한 이름에서 읽습니다. 모르는 이름은 버립니다 — 갈래를 빼는 판이 와도 앱이 죽지 않게. */
        fun parse(names: String): Set<RecallKind> =
            names.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name.trim() } }.toSet()

        fun encode(kinds: Set<RecallKind>): String = entries.filter { it in kinds }.joinToString(",") { it.name }
    }
}

/**
 * 되새김 알림 설정. **이 기기에만 둡니다** — 글귀 알림 설정([ReminderSettings])처럼 서버와 주고받지 않습니다.
 *
 * 언제 울릴지는 사용자가 "간격마다"를 골랐습니다(2026-12-17, 내 추천은 정한 시각이었음). 글귀 반복 노출과 같은 방식으로
 * 시작~끝 사이에서 시작 시각부터 [intervalMinutes]마다 울리되, 간격과 시간은 글귀 알림과 따로입니다.
 */
data class RecallSettings(
    val enabled: Boolean = false,
    val kinds: Set<RecallKind> = RecallKind.entries.toSet(),
    val intervalMinutes: Int = 180,
    val startHour: Int = 9,
    val startMinute: Int = 0,
    val endHour: Int = 21,
    val endMinute: Int = 0
) {
    val effectiveIntervalMinutes: Int
        get() = intervalMinutes.coerceAtLeast(MIN_INTERVAL_MINUTES)

    /** 켜 두었고 고른 갈래가 하나라도 있어야 알람을 겁니다. */
    val active: Boolean
        get() = enabled && kinds.isNotEmpty()

    companion object {
        const val MIN_INTERVAL_MINUTES = 30
        val INTERVAL_CHOICES = listOf(30, 60, 120, 180, 360, 720)
    }
}

/** 되새김 알림 하나에 실을 글. */
data class RecallMessage(
    val title: String,
    val text: String,
    /** 잠금 화면에 보이는 글 — 무엇을 되새길 차례인지만 말하고 내용은 싣지 않습니다(사용자가 정함, 2026-12-17). */
    val publicText: String
)

/**
 * 되새김 알림이 무엇을 고르고 어떻게 적는지. 알람·알림·화면과 떼어 시험합니다.
 */
object Recall {
    /** 최근에 보여 준 것을 몇 개까지 기억할지. 이 안의 것은 다른 것이 남아 있는 한 다시 고르지 않습니다. */
    const val RECENT_LIMIT = 40

    fun candidates(items: List<ContentItemEntity>, kinds: Set<RecallKind>): List<ContentItemEntity> =
        items.filter { item ->
            RecallKind.of(item.type)?.let { it in kinds } == true && (item.title.isNotBlank() || item.body.isNotBlank())
        }

    /**
     * 다음에 보여 줄 것 하나.
     *
     * 갈래를 먼저 고르고(방금 보여 준 갈래는 다른 갈래가 있으면 건너뜀) 그 안에서 고릅니다. 기록을 통째로 섞어 고르면
     * 원칙을 서른 개 적은 사람에게는 행복한 순간이 거의 오지 않습니다. 갈래 안에서는 최근에 보여 주지 않은 것 가운데
     * 아무거나, 모두 최근에 보았으면 가장 오래전에 본 것입니다.
     */
    fun pick(
        items: List<ContentItemEntity>,
        kinds: Set<RecallKind>,
        recent: List<String>,
        random: Random = Random.Default
    ): ContentItemEntity? {
        val pool = candidates(items, kinds)
        if (pool.isEmpty()) return null
        val byKind = pool.groupBy { RecallKind.of(it.type)!! }
        val lastKind = recent.lastOrNull()?.let { id -> pool.firstOrNull { it.syncId == id } }?.let { RecallKind.of(it.type) }
        val kindChoices = byKind.keys.sortedBy { it.ordinal }.filter { it != lastKind }
            .ifEmpty { byKind.keys.sortedBy { it.ordinal } }
        val inKind = byKind.getValue(kindChoices[random.nextInt(kindChoices.size)]).sortedBy { it.id }
        val fresh = inKind.filter { it.syncId !in recent }
        return if (fresh.isNotEmpty()) fresh[random.nextInt(fresh.size)] else inKind.minBy { recent.lastIndexOf(it.syncId) }
    }

    /** 보여 준 것을 맨 뒤에 붙입니다. 같은 것이 있으면 앞의 자리는 지웁니다. */
    fun remember(recent: List<String>, syncId: String): List<String> =
        (recent.filter { it != syncId } + syncId).takeLast(RECENT_LIMIT)

    fun message(item: ContentItemEntity, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): RecallMessage {
        val kind = RecallKind.of(item.type)
        val title = when (item.type) {
            ContentType.PRINCIPLE -> "내 원칙"
            ContentType.NOT_TO_DO -> "내 금지"
            ContentType.VISION -> "내 이상향"
            ContentType.GOAL -> "내 목표"
            ContentType.ROLE_MODEL -> "내 롤모델"
            ContentType.HAPPY_MOMENT -> "행복했던 순간 · " + dateLabel(
                Instant.ofEpochMilli(item.createdAt).atZone(zone).toLocalDate(), today
            )
            else -> item.type.label
        }
        // 행복한 순간은 제목이 글의 첫 줄이라([Happy.titleOf]) 글만 씁니다. 다른 것은 제목 아래 적어 둔 설명을 붙입니다.
        val name = item.title.trim()
        val body = item.body.trim()
        val text = when {
            body.isEmpty() -> name
            name.isEmpty() || body.startsWith(name) -> body
            else -> "$name\n$body"
        }
        val publicText = when (kind) {
            RecallKind.HAPPY -> "행복했던 순간 하나를 떠올릴 때예요"
            RecallKind.GOAL -> "${item.type.label} 하나를 되새길 때예요"
            null -> "되새길 때예요"
            else -> "${kind.label} 하나를 되새길 때예요"
        }
        return RecallMessage(title = title, text = text, publicText = publicText)
    }

    private fun dateLabel(date: LocalDate, today: LocalDate): String =
        if (date.year == today.year) "${date.monthValue}월 ${date.dayOfMonth}일"
        else "${date.year}년 ${date.monthValue}월 ${date.dayOfMonth}일"
}
