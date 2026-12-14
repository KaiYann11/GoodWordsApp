package com.codex.appgoodwords.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.codex.appgoodwords.AppGoodWordsApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 노트에서 고른 문장을 새 글귀로(사용자가 정함, 2026-12-14). 노트는 그대로, 새 글귀는 이은 줄로 노트와 이어지고 지은이는 비웁니다.
 * 메모로 시작해 같은 날 아이디어·공부 노트로 넓혔습니다.
 */
class MemoQuoteRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val container = (context as AppGoodWordsApplication).container
    private val repository = container.repository

    @Before
    fun setUp() = clearAll()

    @After
    fun tearDown() = clearAll()

    private fun clearAll() = runBlocking {
        container.database.recordLinkDao().let { dao -> dao.deleteBySyncIds(dao.getAll().map { it.syncId }) }
        container.database.contentItemDao().clearAll()
        container.database.deletionDao().clearAll()
    }

    private suspend fun memo(title: String = "회의 메모", body: String = "작은 일부터 끝내면 큰 일도 끝난다. 내일은 일찍 자자."): ContentItemEntity {
        val id = container.database.contentItemDao().insert(ContentItemEntity(type = ContentType.MEMO, title = title, body = body))
        return container.database.contentItemDao().getById(id)!!
    }

    @Test
    fun theMemoStaysAndANewQuoteIsLinkedToIt() = runBlocking {
        val source = memo()

        val quote = repository.quoteFromNote(source.id, "  작은 일부터 끝내면 큰 일도 끝난다.  ")

        val items = container.database.contentItemDao().getAll()
        assertEquals(2, items.size)
        val kept = items.single { it.id == source.id }
        assertEquals(ContentType.MEMO, kept.type)
        assertEquals(source.body, kept.body)
        assertEquals(ContentType.QUOTE, quote.type)
        assertEquals("작은 일부터 끝내면 큰 일도 끝난다.", quote.body)
        // 제목은 메모 제목(홈 카드의 머리), 지은이는 비웁니다.
        assertEquals("회의 메모", quote.title)
        assertEquals("", quote.author)
        val link = container.database.recordLinkDao().getTouching(source.syncId).single()
        assertEquals(RecordRef.of(quote), link.otherEnd(RecordRef.of(source)))
    }

    @Test
    fun aMemoWithoutATitleLendsTheQuoteItsOwnFirstWords() = runBlocking {
        val source = memo(title = "")

        val quote = repository.quoteFromNote(source.id, "내일은 일찍 자자.")

        assertEquals("내일은 일찍 자자.", quote.title)
    }

    @Test
    fun theSameQuoteIsNotKeptTwiceButTheWholeMemoCanBecomeOne() = runBlocking {
        val source = memo()

        // 메모 자신과는 견주지 않습니다 — 통째로 골라도 담깁니다.
        repository.quoteFromNote(source.id, source.body)
        val again = runCatching { repository.quoteFromNote(source.id, " ${source.body} ") }

        assertEquals(SuggestedQuotes.OWNED_MESSAGE, again.exceptionOrNull()?.message)
        assertEquals(1, container.database.contentItemDao().getAll().count { it.type == ContentType.QUOTE })
    }

    @Test
    fun ideasAndStudyNotesGiveQuotesTooAndStayAsTheyWere() = runBlocking {
        val dao = container.database.contentItemDao()
        val idea = dao.getById(dao.insert(ContentItemEntity(type = ContentType.IDEA, title = "번뜩", body = "생각을 적어야 남는다. 그다음이 실천이다.")))!!
        val study = dao.getById(dao.insert(ContentItemEntity(type = ContentType.CONCEPT, title = "복리", body = "이자에 이자가 붙는다. 시간이 무기다.")))!!

        val fromIdea = repository.quoteFromNote(idea.id, "생각을 적어야 남는다.")
        val fromStudy = repository.quoteFromNote(study.id, "시간이 무기다.")

        assertEquals("번뜩", fromIdea.title)
        assertEquals("복리", fromStudy.title)
        assertEquals("", fromStudy.author)
        assertEquals(ContentType.IDEA, dao.getById(idea.id)!!.type)
        assertEquals(ContentType.CONCEPT, dao.getById(study.id)!!.type)
        assertEquals(RecordRef.of(fromIdea), container.database.recordLinkDao().getTouching(idea.syncId).single().otherEnd(RecordRef.of(idea)))
        assertEquals(RecordRef.of(fromStudy), container.database.recordLinkDao().getTouching(study.syncId).single().otherEnd(RecordRef.of(study)))
    }

    @Test
    fun onlyNotesAndOnlyPickedTextAreAccepted() = runBlocking {
        val source = memo()
        val goal = container.database.contentItemDao().insert(ContentItemEntity(type = ContentType.GOAL, title = "목표", body = "매일 걷기"))

        assertTrue(runCatching { repository.quoteFromNote(source.id, "   ") }.isFailure)
        assertEquals(NoteQuoteSources.REJECTED, runCatching { repository.quoteFromNote(goal, "매일 걷기") }.exceptionOrNull()?.message)
        assertEquals(0, container.database.contentItemDao().getAll().count { it.type == ContentType.QUOTE })
    }
}
