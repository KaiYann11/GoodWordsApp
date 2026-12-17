package com.codex.appgoodwords.data

import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 되새김 알림(1.43.0)이 무엇을 고르고 어떻게 적는지. */
class RecallTest {
    private val seoul = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 12, 17)
    private var nextId = 1L

    private fun item(type: ContentType, title: String, body: String = "", createdAt: Long = 0L) =
        ContentItemEntity(id = nextId++, syncId = "s${nextId}", type = type, title = title, body = body, createdAt = createdAt)

    @Test
    fun onlyTheChosenKindsAreCandidates() {
        val principle = item(ContentType.PRINCIPLE, "정직하게")
        val ban = item(ContentType.NOT_TO_DO, "야식")
        val quote = item(ContentType.QUOTE, "남의 좋은 말")
        val like = item(ContentType.LIKE, "노을")
        val vision = item(ContentType.VISION, "차분한 사람")

        val all = RecallKind.entries.toSet()
        assertEquals(listOf(principle, ban, vision), Recall.candidates(listOf(principle, ban, quote, like, vision), all))
        assertEquals(listOf(ban), Recall.candidates(listOf(principle, ban, quote), setOf(RecallKind.NOT_TO_DO)))
        assertTrue(Recall.candidates(listOf(principle), emptySet()).isEmpty())
    }

    @Test
    fun emptyRecordsAreSkipped() {
        assertNull(Recall.pick(listOf(item(ContentType.PRINCIPLE, " ", " ")), RecallKind.entries.toSet(), emptyList()))
    }

    @Test
    fun itDoesNotRepeatTheKindItJustShowed() {
        val principles = (1..30).map { item(ContentType.PRINCIPLE, "원칙 $it") }
        val happy = item(ContentType.HAPPY_MOMENT, "바다", "바다를 봤다")
        repeat(20) { seed ->
            val picked = Recall.pick(principles + happy, RecallKind.entries.toSet(), listOf(principles[0].syncId), Random(seed))
            assertEquals("원칙을 방금 보았으면 행복한 순간", happy, picked)
        }
    }

    @Test
    fun recentOnesWaitWhileOthersRemain() {
        val a = item(ContentType.PRINCIPLE, "가")
        val b = item(ContentType.PRINCIPLE, "나")
        val c = item(ContentType.PRINCIPLE, "다")
        repeat(20) { seed ->
            assertEquals(c, Recall.pick(listOf(a, b, c), setOf(RecallKind.PRINCIPLE), listOf(a.syncId, b.syncId), Random(seed)))
        }
        // 모두 최근에 보았으면 가장 오래전에 본 것.
        assertEquals(b, Recall.pick(listOf(a, b, c), setOf(RecallKind.PRINCIPLE), listOf(b.syncId, c.syncId, a.syncId)))
    }

    @Test
    fun everyChosenKindComesUp() {
        val items = listOf(
            item(ContentType.PRINCIPLE, "원칙"),
            item(ContentType.NOT_TO_DO, "금지"),
            item(ContentType.HAPPY_MOMENT, "순간", "순간"),
            item(ContentType.GOAL, "목표")
        )
        var recent = emptyList<String>()
        val seen = mutableSetOf<RecallKind>()
        val random = Random(7)
        var lastKind: RecallKind? = null
        repeat(40) {
            val picked = Recall.pick(items, RecallKind.entries.toSet(), recent, random)!!
            val kind = RecallKind.of(picked.type)!!
            assertNotEquals("같은 갈래가 잇달아 오지 않음", lastKind, kind)
            lastKind = kind
            seen += kind
            recent = Recall.remember(recent, picked.syncId)
        }
        assertEquals(RecallKind.entries.toSet(), seen)
    }

    @Test
    fun rememberKeepsTheNewestLastAndCapsTheList() {
        assertEquals(listOf("b", "a"), Recall.remember(listOf("a", "b"), "a"))
        val long = (1..Recall.RECENT_LIMIT).map { "x$it" }
        val after = Recall.remember(long, "new")
        assertEquals(Recall.RECENT_LIMIT, after.size)
        assertEquals("new", after.last())
        assertFalse("x1" in after)
    }

    @Test
    fun theMessageSaysItIsMine() {
        val principle = Recall.message(item(ContentType.PRINCIPLE, "정직하게", "작은 것부터"), today, seoul)
        assertEquals("내 원칙", principle.title)
        assertEquals("정직하게\n작은 것부터", principle.text)
        assertEquals("원칙 하나를 되새길 때예요", principle.publicText)

        val ban = Recall.message(item(ContentType.NOT_TO_DO, "야식"), today, seoul)
        assertEquals("내 금지", ban.title)
        assertEquals("야식", ban.text)

        assertEquals("내 롤모델", Recall.message(item(ContentType.ROLE_MODEL, "할머니"), today, seoul).title)
        assertEquals("이상향 하나를 되새길 때예요", Recall.message(item(ContentType.VISION, "차분한 나"), today, seoul).publicText)
    }

    @Test
    fun aHappyMomentShowsItsDateAndTextOnce() {
        val march = LocalDate.of(2026, 3, 2).atStartOfDay(seoul).toInstant().toEpochMilli()
        val lastYear = LocalDate.of(2025, 7, 9).atStartOfDay(seoul).toInstant().toEpochMilli()
        val text = "바다를 봤다\n바람이 좋았다"
        val moment = Recall.message(item(ContentType.HAPPY_MOMENT, Happy.titleOf(text), text, march), today, seoul)
        assertEquals("행복했던 순간 · 3월 2일", moment.title)
        assertEquals(text, moment.text)
        assertEquals("행복했던 순간 하나를 떠올릴 때예요", moment.publicText)
        assertEquals(
            "행복했던 순간 · 2025년 7월 9일",
            Recall.message(item(ContentType.HAPPY_MOMENT, "x", "x", lastYear), today, seoul).title
        )
    }

    @Test
    fun theLockScreenTextNeverCarriesTheRecord() {
        val secret = item(ContentType.NOT_TO_DO, "비밀스러운 금지", "아무도 모르는 까닭")
        val message = Recall.message(secret, today, seoul)
        assertFalse(message.publicText.contains("비밀"))
        assertFalse(message.publicText.contains("까닭"))
    }

    @Test
    fun kindsSurviveSavingAndUnknownNamesAreDropped() {
        val kinds = setOf(RecallKind.HAPPY, RecallKind.PRINCIPLE)
        assertEquals(kinds, RecallKind.parse(RecallKind.encode(kinds)))
        assertEquals(setOf(RecallKind.GOAL), RecallKind.parse("GOAL,OLD_KIND"))
        assertTrue(RecallKind.parse("").isEmpty())
    }

    @Test
    fun turnedOffOrNothingChosenMeansNoAlarm() {
        assertFalse(RecallSettings().active)
        assertTrue(RecallSettings(enabled = true).active)
        assertFalse(RecallSettings(enabled = true, kinds = emptySet()).active)
    }
}
