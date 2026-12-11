package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 핵심 카드가 동기화를 지나도 그대로인지. 서버(`server/app_good_words_server.mjs`)와 같은 규칙이어야 합니다 —
 * 한쪽만 바꾸면 병합할 때마다 결과가 달라집니다.
 */
class StudyCardSyncTest {
    @Test
    fun cardsSurviveTheJsonRoundTripWithTheirBoxes() {
        val cards = listOf(card("c1").copy(id = 3, box = 3, dueDate = "2026-12-18", reviewCount = 4, lastReviewedAt = 9_000L))

        val json = AppDataJson.toJson(snapshot(studyCards = cards))
        val back = AppDataJson.fromJsonText(json.toString())

        assertEquals(cards, back.studyCards)
        assertEquals(1, json.getInt("studyCardCount"))
        assertEquals(32, json.getInt("schemaVersion"))
    }

    @Test
    fun aCardWithoutANoteOrQuestionIsNotAcceptedAndOddValuesAreTamed() {
        val text = """{"studyCards":[
            {"syncId":"no-note","noteSyncId":" ","question":"Q","answer":"A"},
            {"syncId":"no-q","noteSyncId":"n1","question":"  ","answer":"A"},
            {"syncId":"odd","noteSyncId":"n1","question":"Q","answer":"A","box":9,"dueDate":"내일","reviewCount":-2,"createdAt":5}
        ]}"""

        val back = AppDataJson.fromJsonText(text).studyCards

        assertEquals(listOf("odd"), back.map { it.syncId })
        assertEquals(StudyCards.MAX_BOX, back.single().box)
        assertEquals("", back.single().dueDate)
        assertEquals(0, back.single().reviewCount)
        assertEquals(5L, back.single().updatedAt)
    }

    @Test
    fun theLaterReviewWins() {
        // 두 기기에서 같은 카드를 눌렀으면 나중에 누른 쪽이 어디까지 외웠는지입니다.
        val phone = card("c").copy(box = 2, dueDate = "2026-12-14", updatedAt = 2_000L)
        val tablet = card("c").copy(box = 1, dueDate = "2026-12-12", updatedAt = 3_000L)

        val merged = SyncMerger.merge(
            local = snapshot(items = listOf(note("n1")), studyCards = listOf(phone)),
            remote = snapshot(studyCards = listOf(tablet))
        )

        assertEquals(listOf(tablet), merged.studyCards)
    }

    @Test
    fun theSameQuestionUnderTwoIdsBecomesOneCard() {
        val card = card("a")
        val copy = card.copy(syncId = "b", question = "  연결 수립  단계는? ", updatedAt = card.updatedAt + 1)

        val merged = SyncMerger.merge(
            local = snapshot(items = listOf(note("n1")), studyCards = listOf(card)),
            remote = snapshot(studyCards = listOf(copy))
        )

        assertEquals(listOf("b"), merged.studyCards.map { it.syncId })
    }

    @Test
    fun theSameQuestionInTwoNotesIsTwoCards() {
        val merged = SyncMerger.merge(
            local = snapshot(items = listOf(note("n1"), note("n2").copy(id = 2, title = "UDP")), studyCards = listOf(card("a"))),
            remote = snapshot(studyCards = listOf(card("b").copy(noteSyncId = "n2")))
        )

        assertEquals(setOf("a", "b"), merged.studyCards.map { it.syncId }.toSet())
    }

    @Test
    fun whenTwoNotesBecomeOneTheCardsMoveToTheSurvivor() {
        val older = note("n-old").copy(updatedAt = 1_000L)
        val newer = note("n-new").copy(id = 2, updatedAt = 2_000L)

        val merged = SyncMerger.merge(
            local = snapshot(items = listOf(older), studyCards = listOf(card("c").copy(noteSyncId = "n-old"))),
            remote = snapshot(items = listOf(newer))
        )

        assertEquals(listOf("n-new"), merged.items.map { it.syncId })
        assertEquals(listOf("n-new"), merged.studyCards.map { it.noteSyncId })
    }

    @Test
    fun aDeletedCardStaysDeleted() {
        val card = card("gone")
        val tombstone = DeletionEntity(syncId = "gone", entityType = SyncEntityType.STUDY_CARD, deletedAt = card.updatedAt + 10)

        val merged = SyncMerger.merge(
            local = snapshot(studyCards = listOf(card)),
            remote = snapshot().copy(deletions = listOf(tombstone))
        )

        assertTrue(merged.studyCards.isEmpty())
    }

    @Test
    fun onlyChangedCardsAreSent() {
        val old = card("old").copy(updatedAt = 100L)
        val reviewed = card("reviewed").copy(question = "다른 물음", updatedAt = 900L)

        val delta = SyncDelta.changedSince(snapshot(studyCards = listOf(old, reviewed)), since = 500L)

        assertEquals(listOf("reviewed"), delta.studyCards.map { it.syncId })
    }

    @Test
    fun reindexingNumbersCardsFromOne() {
        val reindexed = SnapshotReindexer.reindex(
            snapshot(studyCards = listOf(card("a").copy(id = 9), card("b").copy(id = 9, question = "둘째")))
        )

        assertEquals(listOf(1L, 2L), reindexed.studyCards.map { it.id })
    }

    private fun note(syncId: String) = ContentItemEntity(
        id = 1,
        syncId = syncId,
        type = ContentType.CONCEPT,
        title = "TCP",
        body = "공부한 것",
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun card(syncId: String) = StudyCardEntity(
        id = 1,
        syncId = syncId,
        updatedAt = 1_000L,
        noteSyncId = "n1",
        question = "연결 수립 단계는?",
        answer = "SYN → SYN-ACK → ACK",
        createdAt = 1_000L
    )

    private fun snapshot(
        items: List<ContentItemEntity> = emptyList(),
        studyCards: List<StudyCardEntity> = emptyList()
    ) = AppDataSnapshot(
        items = items,
        events = emptyList(),
        routines = emptyList(),
        routineChecks = emptyList(),
        routineMemos = emptyList(),
        settings = ReminderSettings(),
        studyCards = studyCards
    )
}
