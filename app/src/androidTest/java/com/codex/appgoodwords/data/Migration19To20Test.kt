package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class Migration19To20Test {
    @Test fun theUpgradePreservesAnInboxItemAndCanStoreAConcept() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-19-20-test.db"
        context.deleteDatabase(name)
        val inbox = ContentItemEntity(id = 1, syncId = "pending-concept", type = ContentType.INBOX, title = "인지 부하", body = "원문")
        val before = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            before.contentItemDao().insert(inbox)
            // Room이 지은 표는 지금 모양입니다. 19의 모양으로 되돌려야 그 뒤의 ALTER가 실제로 걸립니다.
            MigrationChain.rollBackTo(before.openHelper.writableDatabase, 19)
        } finally { before.close() }

        val after = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*MigrationChain.from(19)).build()
        try {
            assertEquals(MigrationChain.LATEST, after.openHelper.writableDatabase.version)
            assertEquals(inbox, after.contentItemDao().getById(inbox.id))
            val concept = inbox.copy(type = ContentType.CONCEPT, updatedAt = inbox.updatedAt + 1)
            after.contentItemDao().insert(concept)
            assertEquals(concept, after.contentItemDao().getById(inbox.id))
        } finally {
            after.close()
            context.deleteDatabase(name)
        }
    }
}
