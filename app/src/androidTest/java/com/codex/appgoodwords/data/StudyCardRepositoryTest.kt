package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * 공부 노트의 핵심 카드가 실제 Room에서 담기고, 넘겨지고, 지워지는지 봅니다(사용자가 정함, 2026-12-11). 메모리 DB만 씁니다.
 *
 * 지울 때 표식이 없으면 다른 기기에서 다음 병합에 되살아납니다. 노트를 지우면 카드도 함께 지워야 주인 없는 카드가 남지 않습니다.
 */
class StudyCardRepositoryTest {
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository
    private var noteId = 0L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = AppRepository(
            database = database,
            contentItemDao = database.contentItemDao(),
            exposureEventDao = database.exposureEventDao(),
            routineDao = database.routineDao(),
            routineCheckDao = database.routineCheckDao(),
            routineMemoDao = database.routineMemoDao(),
            contentMemoDao = database.contentMemoDao(),
            linkMetadataFetcher = LinkMetadataFetcher(),
            deletionDao = database.deletionDao(),
            studyCardDao = database.studyCardDao()
        )
        runBlocking {
            noteId = database.contentItemDao().insert(
                ContentItemEntity(syncId = "note-1", type = ContentType.CONCEPT, title = "TCP 연결", body = "3-way handshake")
            )
        }
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun cardsAreAddedInOrderAndTheSameQuestionOnlyOnce() {
        runBlocking {
            val added = repository.addStudyCards(
                noteId,
                listOf(
                    StudyCardDraft(" 연결 수립 단계는? ", " SYN → SYN-ACK → ACK "),
                    StudyCardDraft("왜 세 번?", "양쪽 순번 확인"),
                    StudyCardDraft("연결  수립 단계는?", "되풀이"),
                    StudyCardDraft("답 없는 물음", "  ")
                )
            )
            val again = repository.addStudyCards(noteId, listOf(StudyCardDraft("왜 세 번?", "또")))

            assertEquals(2, added)
            assertEquals(0, again)
            val cards = repository.getStudyCards(noteId)
            assertEquals(listOf("연결 수립 단계는?", "왜 세 번?"), cards.map { it.question })
            assertEquals("SYN → SYN-ACK → ACK", cards.first().answer)
            assertTrue(cards.all { it.noteSyncId == "note-1" && it.box == 0 && it.dueDate.isEmpty() })
        }
    }

    @Test
    fun onlyNotesTakeCards() {
        runBlocking {
            val quoteId = database.contentItemDao().insert(
                ContentItemEntity(type = ContentType.QUOTE, title = "글귀", body = "오늘을 살자")
            )

            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repository.addStudyCards(quoteId, listOf(StudyCardDraft("Q", "A"))) }
            }
        }
    }

    @Test
    fun aReviewMovesTheDayAndAnEditKeepsIt() {
        runBlocking {
            repository.addStudyCards(noteId, listOf(StudyCardDraft("Q1", "A1"), StudyCardDraft("Q2", "A2")))
            val (first, second) = repository.getStudyCards(noteId)
            val now = 1_765_425_600_000L // 2025-12-11 12:00 KST 언저리. 날짜는 기기 시간대로 셉니다.
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()

            repository.reviewStudyCard(first.id, knew = true, now = now)
            repository.reviewStudyCard(first.id, knew = true, now = now)
            repository.updateStudyCard(first.id, " Q1 고침 ", "A1 고침")

            val stored = database.studyCardDao().getById(first.id)!!
            assertEquals(2, stored.box)
            assertEquals(today.plusDays(3).toString(), stored.dueDate)
            assertEquals("Q1 고침", stored.question)
            assertEquals("A1 고침", stored.answer)
            // 같은 노트에 같은 물음으로 고칠 수는 없습니다.
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { repository.updateStudyCard(second.id, "q1 고침", "x") }
            }
        }
    }

    @Test
    fun deletingACardOrItsNoteLeavesTombstones() {
        runBlocking {
            repository.addStudyCards(noteId, listOf(StudyCardDraft("Q1", "A1"), StudyCardDraft("Q2", "A2"), StudyCardDraft("Q3", "A3")))
            val cards = repository.getStudyCards(noteId)

            repository.deleteStudyCard(cards[0].id)
            repository.deleteContent(noteId)

            assertTrue(database.studyCardDao().getAll().isEmpty())
            val tombstones = database.deletionDao().getAll()
            assertEquals(
                cards.map { it.syncId }.toSet(),
                tombstones.filter { it.entityType == SyncEntityType.STUDY_CARD }.map { it.syncId }.toSet()
            )
            assertTrue(tombstones.any { it.syncId == "note-1" && it.entityType == SyncEntityType.CONTENT_ITEM })
        }
    }
}
