package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AiSortApplyTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AppRepository

    @Before fun prepare() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = AppRepository(db, db.contentItemDao(), db.exposureEventDao(), db.routineDao(), db.routineCheckDao(),
            db.routineMemoDao(), db.contentMemoDao(), LinkMetadataFetcher(), deletionDao = db.deletionDao(),
            todoDao = db.todoDao(), bookDao = db.bookDao(), bookReadingLogDao = db.bookReadingLogDao())
    }
    @After fun close() { db.close() }

    private suspend fun source(): ContentItemEntity {
        val source = ContentItemEntity(syncId = "source", type = ContentType.INBOX, title = "원문", body = "원문 전체",
            imageUris = listOf("content://test/image"), sourceUrl = "https://example.org/source", updatedAt = 10)
        val id = db.contentItemDao().insert(source)
        repo.saveContentMemo(id, "내 덧메모")
        return source.copy(id = id)
    }

    @Test fun inheritsIdentityAttachmentsAndMemosAndAppliesOnlyOnce() = runBlocking {
        val source = source()
        val plan = AiSort.plan(listOf(AiSortProposal(AiSortKind.TODO, title = "반납"),
            AiSortProposal(AiSortKind.QUOTE, body = "고친 문장", author = "저자"),
            AiSortProposal(AiSortKind.IDEA, body = "아이디어")), false)
        assertEquals(3, repo.applyAiSort(source.syncId, "request", plan))
        val inherited = repo.getContentBySyncId(source.syncId)!!
        assertEquals(source.id, inherited.id)
        assertEquals(ContentType.QUOTE, inherited.type)
        assertEquals("고친 문장", inherited.body)
        assertEquals(source.imageUris, inherited.imageUris)
        assertEquals(source.sourceUrl, inherited.sourceUrl)
        assertTrue(inherited.updatedAt > source.updatedAt)
        assertEquals(source.syncId, db.contentMemoDao().getAll().single().contentItemSyncId)
        assertEquals(0, repo.applyAiSort(source.syncId, "request", plan))
        assertEquals(1, db.todoDao().getAll().size)
        assertEquals(2, db.contentItemDao().getAll().size)
    }

    @Test fun createsTodoRoutineAndBookQuoteAndDeletesSourceWithTombstones() = runBlocking {
        val source = source()
        val bookId = db.bookDao().insert(BookEntity(syncId = "book", title = "책", author = "작가"))
        val plan = AiSort.plan(listOf(
            AiSortProposal(AiSortKind.TODO, title = "반납", dueDate = "2026-12-02", time = "09:00"),
            AiSortProposal(AiSortKind.ROUTINE, title = "한 장 읽기", weekdays = listOf(1, 3, 5), time = "08:30"),
            AiSortProposal(AiSortKind.BOOK_QUOTE, body = "책의 문장", bookSyncId = "book", bookTitle = "책", page = 12)
        ), false)
        assertEquals(3, repo.applyAiSort(source.syncId, "request", plan))
        assertNull(repo.getContentBySyncId(source.syncId))
        val todo = db.todoDao().getAll().single()
        assertEquals("2026-12-02", todo.dueDate)
        assertNotNull(todo.remindAt)
        val routine = db.routineDao().getAll().single()
        assertEquals(listOf(1, 3, 5), RoutineSchedule.isoDaysOf(routine.weekdays))
        assertEquals(510, routine.timeOfDay)
        val quote = db.contentItemDao().getAll().single()
        assertEquals("book", quote.bookSyncId)
        assertEquals(12, quote.bookPage)
        assertEquals(12, db.bookDao().getById(bookId)!!.currentPage)
        val deletions = db.deletionDao().getAll()
        assertTrue(deletions.any { it.syncId == source.syncId && it.entityType == SyncEntityType.CONTENT_ITEM })
        assertTrue(deletions.any { it.entityType == SyncEntityType.CONTENT_MEMO })
        assertEquals(0, repo.applyAiSort(source.syncId, "request", plan))
    }

    @Test fun bookQuoteMovesProgressAndAddsToTheReview() = runBlocking {
        val source = source()
        val bookId = db.bookDao().insert(BookEntity(syncId = "book", title = "책", totalPages = 300, currentPage = 40, review = "앞 글"))
        val plan = AiSort.plan(listOf(AiSortProposal(AiSortKind.BOOK_QUOTE, body = "책의 문장", bookSyncId = "book", bookTitle = "책", page = 57)), false)
        assertEquals(1, repo.applyAiSort(source.syncId, "request", plan))
        val book = db.bookDao().getById(bookId)!!
        assertEquals(57, book.currentPage)
        assertTrue(book.review, book.review.startsWith("앞 글\n\n"))
        assertTrue(book.review, book.review.endsWith(" · 57쪽\n책의 문장"))
        assertEquals(1, db.bookReadingLogDao().getAll().size)
    }

    @Test fun bookQuoteCanSkipProgressOrReview() = runBlocking {
        val bookId = db.bookDao().insert(BookEntity(syncId = "book", title = "책", currentPage = 40))
        val first = source()
        repo.applyAiSort(first.syncId, "r1", AiSort.plan(listOf(AiSortProposal(AiSortKind.BOOK_QUOTE, body = "진도는 두고",
            bookSyncId = "book", page = 57, linkProgress = false)), false))
        var book = db.bookDao().getById(bookId)!!
        assertEquals(40, book.currentPage)
        assertTrue(book.review, book.review.endsWith(" · 57쪽\n진도는 두고"))
        val reviewBefore = book.review
        val second = ContentItemEntity(syncId = "source2", type = ContentType.INBOX, title = "둘째", body = "둘째 원문")
        db.contentItemDao().insert(second)
        repo.applyAiSort("source2", "r2", AiSort.plan(listOf(AiSortProposal(AiSortKind.BOOK_QUOTE, body = "독후감은 두고",
            bookSyncId = "book", page = 60, addToReview = false)), false))
        book = db.bookDao().getById(bookId)!!
        assertEquals(60, book.currentPage)
        assertEquals(reviewBefore, book.review)
    }

    @Test fun anEarlierOrUnknownPageKeepsProgressAndUsesTheCurrentPage() = runBlocking {
        val bookId = db.bookDao().insert(BookEntity(syncId = "book", title = "책", currentPage = 80))
        val source = source()
        repo.applyAiSort(source.syncId, "r", AiSort.plan(listOf(AiSortProposal(AiSortKind.BOOK_QUOTE, body = "쪽 모름",
            bookSyncId = "book")), false))
        val book = db.bookDao().getById(bookId)!!
        assertEquals(80, book.currentPage)
        assertTrue(book.review, book.review.endsWith(" · 80쪽\n쪽 모름"))
        assertEquals(0, db.contentItemDao().getAll().single().bookPage)
    }

    @Test fun keptOriginalStillCannotProduceDuplicatesAfterRepositoryRecreation() = runBlocking {
        val source = source()
        val plan = AiSort.plan(listOf(AiSortProposal(AiSortKind.TODO, title = "할 일")), true)
        assertEquals(1, repo.applyAiSort(source.syncId, "request", plan))
        val reopened = AppRepository(db, db.contentItemDao(), db.exposureEventDao(), db.routineDao(), db.routineCheckDao(),
            db.routineMemoDao(), db.contentMemoDao(), LinkMetadataFetcher(), deletionDao = db.deletionDao(), todoDao = db.todoDao())
        assertEquals(0, reopened.applyAiSort(source.syncId, "request", plan))
        assertEquals(ContentType.INBOX, repo.getContentBySyncId(source.syncId)!!.type)
        assertEquals(1, db.todoDao().getAll().size)
        assertTrue(db.deletionDao().getAll().isEmpty())
    }

    @Test fun deletedOutputTombstoneAlsoPreventsReapplication() = runBlocking {
        val source = source()
        val plan = AiSort.plan(listOf(AiSortProposal(AiSortKind.TODO, title = "할 일")), true)
        repo.applyAiSort(source.syncId, "request", plan)
        repo.deleteTodo(db.todoDao().getAll().single().id)
        assertEquals(0, repo.applyAiSort(source.syncId, "request", plan))
        assertTrue(db.todoDao().getAll().isEmpty())
    }

    @Test fun invalidLaterProposalRollsBackEveryEarlierWrite() = runBlocking {
        val source = source()
        val plan = AiSort.plan(listOf(AiSortProposal(AiSortKind.MEMO, body = "새 내용"),
            AiSortProposal(AiSortKind.TODO, title = "할 일"),
            AiSortProposal(AiSortKind.BOOK_QUOTE, body = "없는 책", bookSyncId = "missing")), false)
        assertTrue(runCatching { repo.applyAiSort(source.syncId, "request", plan) }.isFailure)
        assertEquals(source, repo.getContentBySyncId(source.syncId))
        assertTrue(db.todoDao().getAll().isEmpty())
        assertTrue(db.deletionDao().getAll().isEmpty())
    }

    @Test fun duplicateSharedTextReturnsOriginalIdentityWithoutChangingOldShareBehavior() = runBlocking {
        val draft = SharedText.toDraft("같은 글")!!
        val first = repo.saveSharedContent(draft)
        val next = repo.saveSharedContent(draft)
        assertFalse(first.alreadyKept)
        assertTrue(next.alreadyKept)
        assertEquals(first.syncId, next.syncId)
        assertEquals(1, db.contentItemDao().getAll().size)
    }
}
