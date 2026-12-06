package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class InboxBookReviewTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AppRepository
    @Before fun prepare() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = repository(true)
    }
    private fun repository(withLinks: Boolean) = AppRepository(db, db.contentItemDao(), db.exposureEventDao(),
        db.routineDao(), db.routineCheckDao(), db.routineMemoDao(), db.contentMemoDao(), LinkMetadataFetcher(),
        bookDao = db.bookDao(), recordLinkDao = if (withLinks) db.recordLinkDao() else null)
    @After fun close() { db.close() }

    private suspend fun source(): ContentItemEntity {
        val item = ContentItemEntity(type = ContentType.INBOX, title = "shared", body = "first line\n\nsecond line",
            imageUris = listOf("content://test/image"), videoUris = listOf("content://test/video"),
            sourceUrl = "https://example.org", bookSyncId = "chosen", bookPage = 42, updatedAt = 10)
        val id = db.contentItemDao().insert(item)
        repo.saveContentMemo(id, "my note")
        return item.copy(id = id)
    }
    @Test fun appendsOnlyToSelectedBookPreservingEverythingAndRejectsRepeat() = runBlocking {
        val item = source()
        val other = BookEntity(syncId = "other", title = "Same title", review = "other review")
        db.bookDao().insert(other)
        val chosen = BookEntity(syncId = "chosen", title = "Same title", currentPage = 90, review = "existing", updatedAt = 10)
        db.bookDao().insert(chosen)
        repo.classifyInboxAsBookReview(item.id, "chosen")
        val savedBook = db.bookDao().getBySyncId("chosen")!!
        assertTrue(savedBook.review.startsWith("existing\n\n"))
        assertTrue(savedBook.review.contains("42쪽\nfirst line\n\nsecond line"))
        assertEquals(90, savedBook.currentPage)
        assertEquals("other review", db.bookDao().getBySyncId("other")!!.review)
        val saved = db.contentItemDao().getById(item.id)!!
        assertEquals(item.copy(type = ContentType.MEMO, updatedAt = saved.updatedAt), saved)
        assertTrue(saved.updatedAt > item.updatedAt)
        assertEquals("my note", db.contentMemoDao().getByContentItemId(item.id).single().body)
        assertNotNull(RecordLinks.between(db.recordLinkDao().getAll(), RecordRef.of(saved), RecordRef.of(savedBook)))
        assertTrue(runCatching { repo.classifyInboxAsBookReview(item.id, "chosen") }.isFailure)
        assertEquals(savedBook.review, db.bookDao().getBySyncId("chosen")!!.review)
    }
    @Test fun missingBookKeepsOriginalInInbox() = runBlocking {
        val item = source()
        assertTrue(runCatching { repo.classifyInboxAsBookReview(item.id, "missing") }.isFailure)
        assertEquals(item, db.contentItemDao().getById(item.id))
    }
    @Test fun failedLinkRollsBackReviewAndClassification() = runBlocking {
        val item = source()
        db.bookDao().insert(BookEntity(syncId = "chosen", title = "Book", review = "original"))
        assertTrue(runCatching { repository(false).classifyInboxAsBookReview(item.id, "chosen") }.isFailure)
        assertEquals(item, db.contentItemDao().getById(item.id))
        assertEquals("original", db.bookDao().getBySyncId("chosen")!!.review)
    }
}
