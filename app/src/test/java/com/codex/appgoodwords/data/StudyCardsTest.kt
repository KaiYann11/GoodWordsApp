package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * 핵심 카드를 언제 다시 볼지(사용자가 정함, 2026-12-11 — 알았다 1→3→7→14→30일, 헷갈렸다는 내일 다시).
 */
class StudyCardsTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 12, 11)
    private val noon = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun knowingItClimbsOneBoxAtATime() {
        var card = card("c")
        val dues = (1..6).map {
            card = StudyCards.review(card, knew = true, now = noon, zone = zone)
            card.box to card.dueDate
        }

        // 1·3·7·14·30일 뒤, 맨 위 상자에서는 30일마다입니다.
        assertEquals(
            listOf(
                1 to "2026-12-12",
                2 to "2026-12-14",
                3 to "2026-12-18",
                4 to "2026-12-25",
                5 to "2027-01-10",
                5 to "2027-01-10"
            ),
            dues
        )
        assertEquals(6, card.reviewCount)
        assertEquals(noon, card.lastReviewedAt)
    }

    @Test
    fun unsureSendsItBackToTomorrow() {
        val high = card("c").copy(box = 4, dueDate = "2026-12-11", reviewCount = 4)

        val after = StudyCards.review(high, knew = false, now = noon, zone = zone)

        assertEquals(1, after.box)
        assertEquals("2026-12-12", after.dueDate)
        assertEquals(5, after.reviewCount)
    }

    @Test
    fun aReviewIsAlwaysNewerThanWhatItReplaces() {
        // 시계가 뒤로 간 기기에서 눌러도 동기화에서 이겨야 합니다(updatedAt이 큰 쪽이 남습니다).
        val card = card("c").copy(updatedAt = noon + 60_000L)

        val after = StudyCards.review(card, knew = true, now = noon, zone = zone)

        assertEquals(noon + 60_001L, after.updatedAt)
    }

    @Test
    fun overdueCardsComeFirstThenNewOnes() {
        val note = note("n1")
        val cards = listOf(
            card("new-1").copy(createdAt = 10L),
            card("due-today").copy(box = 2, dueDate = "2026-12-11"),
            card("later").copy(box = 3, dueDate = "2026-12-12"),
            card("overdue").copy(box = 1, dueDate = "2026-12-08"),
            card("new-2").copy(createdAt = 20L)
        )

        val queue = StudyCards.today(cards, listOf(note), today, zone).queue

        assertEquals(listOf("overdue", "due-today", "new-1", "new-2"), queue.map { it.syncId })
    }

    @Test
    fun onlyTenNewCardsADay() {
        // AI로 여러 장 담아도 한꺼번에 쏟아지지 않습니다. 오늘 이미 처음 본 카드도 그 열 장에 셉니다.
        val seenToday = (1..3).map {
            card("seen-$it").copy(box = 1, dueDate = "2026-12-12", reviewCount = 1, lastReviewedAt = noon)
        }
        val fresh = (1..20).map { card("new-$it").copy(createdAt = it.toLong()) }

        val result = StudyCards.today(seenToday + fresh, listOf(note("n1")), today, zone)

        assertEquals((1..7).map { "new-$it" }, result.queue.map { it.syncId })
        assertEquals(3, result.reviewedToday)
    }

    @Test
    fun cardsOfAGoneNoteDoNotShow() {
        // 노트를 지웠거나 다른 종류로 옮겼으면 눌러 갈 노트가 없습니다.
        val moved = note("n2").copy(type = ContentType.MEMO)
        val cards = listOf(card("kept"), card("gone").copy(noteSyncId = "n9"), card("moved").copy(noteSyncId = "n2"))

        val queue = StudyCards.today(cards, listOf(note("n1"), moved), today, zone).queue

        assertEquals(listOf("kept"), queue.map { it.syncId })
    }

    @Test
    fun aCardWithABrokenDateIsDueRatherThanLost() {
        val queue = StudyCards.today(listOf(card("c").copy(box = 2, dueDate = "언젠가")), listOf(note("n1")), today, zone).queue

        assertEquals(listOf("c"), queue.map { it.syncId })
    }

    @Test
    fun theScheduleLineSaysWhenItComesBack() {
        assertEquals("새 카드", StudyCards.scheduleLine(card("c"), today))
        assertEquals("오늘 볼 차례", StudyCards.scheduleLine(card("c").copy(box = 1, dueDate = "2026-12-10"), today))
        assertEquals("내일 다시", StudyCards.scheduleLine(card("c").copy(box = 1, dueDate = "2026-12-12"), today))
        assertEquals("12월 25일에 다시", StudyCards.scheduleLine(card("c").copy(box = 4, dueDate = "2026-12-25"), today))
        assertEquals("2027년 1월 10일에 다시", StudyCards.scheduleLine(card("c").copy(box = 5, dueDate = "2027-01-10"), today))
    }

    @Test
    fun theExplanationGlanceBecomesACard() {
        val note = note("n1").copy(id = 7, title = "멱등성")
        val memo = ContentMemoEntity(
            id = 1, contentItemId = 7, contentItemSyncId = "n1", contentTitle = "멱등성",
            body = ConceptExplanation.memoBody("한눈에 보기\n여러 번 해도 결과가 같은 성질\n\n쉽게 풀면\n엘리베이터 버튼")
        )

        val draft = StudyCards.fromExplanation(note, listOf(memo))

        assertEquals(StudyCardDraft("멱등성", "여러 번 해도 결과가 같은 성질"), draft)
    }

    @Test
    fun noExplanationNoCard() {
        val note = note("n1").copy(id = 7)
        val mine = ContentMemoEntity(id = 1, contentItemId = 7, contentItemSyncId = "n1", contentTitle = "t", body = "내 메모")

        assertNull(StudyCards.fromExplanation(note, listOf(mine)))
    }

    @Test
    fun questionsMatchIgnoringSpacesAndCase() {
        assertTrue(StudyCards.sameQuestion(" TCP  연결은? ", "tcp 연결은?"))
    }

    private fun note(syncId: String) = ContentItemEntity(
        id = 1, syncId = syncId, type = ContentType.CONCEPT, title = "TCP", body = "공부한 것", createdAt = 1L, updatedAt = 1L
    )

    private fun card(syncId: String) = StudyCardEntity(
        id = 1, syncId = syncId, updatedAt = 1L, noteSyncId = "n1", question = "물음 $syncId", answer = "답", createdAt = 1L
    )
}
