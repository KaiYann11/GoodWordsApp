package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class Migration17To18Test {
    @Test
    fun openingVersion17PreservesExistingRecords() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-17-18-test.db"
        context.deleteDatabase(name)
        val before = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries().build()
        val item = ContentItemEntity(
            id = 1, type = ContentType.QUOTE, title = "기존 글귀", body = "남아 있어야 할 원문",
            tags = listOf("기존 태그"), imageUris = listOf("content://test/photo"),
            bookSyncId = "existing-book", bookPage = 12
        )
        try {
            before.contentItemDao().insert(item)
            // Room이 지은 표는 지금 모양입니다. 17의 모양으로 되돌려야 그 뒤의 ALTER가 실제로 걸립니다.
            MigrationChain.rollBackTo(before.openHelper.writableDatabase, 17)
        } finally {
            before.close()
        }
        val after = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*MigrationChain.from(17)).allowMainThreadQueries().build()
        try {
            assertEquals(listOf(item), after.contentItemDao().getAll())
            assertEquals(MigrationChain.LATEST, after.openHelper.writableDatabase.version)
            val memo = item.copy(id = 2, syncId = "new-memo", type = ContentType.MEMO)
            after.contentItemDao().insert(memo)
            assertEquals(memo, after.contentItemDao().getById(2))
        } finally {
            after.close()
            context.deleteDatabase(name)
        }
    }
}
