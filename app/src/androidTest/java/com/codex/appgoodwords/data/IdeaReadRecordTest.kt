package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class IdeaReadRecordTest {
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

    @Test fun ideaCannotBecomeAReadRecord() = runBlocking {
        val id = db.contentItemDao().insert(ContentItemEntity(type = ContentType.IDEA, title = "idea", body = "thought"))
        assertFalse(repo.markContentConfirmed(id, ExposureTrigger.DETAIL_CHECK))
        assertEquals(0, db.contentItemDao().getById(id)!!.showCount)
        assertTrue(db.exposureEventDao().getAll().isEmpty())
    }
}
