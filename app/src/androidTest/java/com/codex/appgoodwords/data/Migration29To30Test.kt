package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 29→30은 보관함 기록에 돌아오는 빈도(`rotation`)를 더합니다(사용자가 정함, 2026-12-09 — 더 자주·덜 자주·그만 보기).
 * 다른 표는 건드리지 않습니다.
 *
 * 마이그레이션이 없거나 틀리면 `fallbackToDestructiveMigration()`이 사용자 DB를 조용히 전부 지웁니다.
 * 그래서 쓰던 글귀가 그대로 남는지, 이미 있던 글귀가 보통이 되는지, 새 칸에 실제로 쓰고 읽을 수 있는지를 봅니다.
 */
class Migration29To30Test {
    @Test fun theUpgradeKeepsQuotesAtTheNormalPace() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "migration-29-30-test.db"
            context.deleteDatabase(name)

            // 기본값을 쓰면 칸이 빠져도 통과해 버립니다. 노출·읽음·즐겨찾기·책도 채웁니다.
            val quote = ContentItemEntity(
                id = 1, syncId = "quote-1", updatedAt = 5_000L, type = ContentType.QUOTE, title = "글귀", body = "오늘을 살자",
                author = "누군가", category = "동기", bookSyncId = "book-1", bookPage = 12, createdAt = 4_000L,
                lastShownAt = 6_000L, lastSurfacedAt = 7_000L, showCount = 3, isFavorite = true
            )
            val todo = TodoEntity(id = 1, syncId = "todo-1", updatedAt = 5_000L, title = "우체국", dueDate = "2026-11-19", createdAt = 4_000L, repeatRule = "WEEKLY")
            val before = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                before.contentItemDao().insert(quote)
                before.todoDao().insert(todo)
                // Room이 만든 표에는 이미 새 칸이 있습니다. 29의 모양으로 되돌려 놓아야 ALTER가 실제로 걸리는 길을 시험합니다.
                before.openHelper.writableDatabase.execSQL("ALTER TABLE content_items DROP COLUMN rotation")
                before.openHelper.writableDatabase.version = 29
            } finally {
                before.close()
            }

            val after = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_29_30, AppDatabase.MIGRATION_30_31)
                .build()
            try {
                assertEquals(31, after.openHelper.writableDatabase.version)
                // 쓰던 글귀가 그대로 있어야 합니다. 비었으면 통째로 지워진 것입니다. 이미 있던 글귀는 보통입니다.
                val items = after.contentItemDao().getAll()
                assertEquals(listOf(quote), items)
                assertEquals(QuoteRotation.NORMAL, items.single().rotation)
                assertEquals(listOf(todo), after.todoDao().getAll())

                // 새 칸은 엔티티 그대로 쓰고 읽힙니다(칸 모양이 다르면 Room이 여기서 거부합니다).
                val stopped = quote.copy(rotation = QuoteRotation.OFF)
                after.contentItemDao().insert(stopped)
                assertEquals(stopped, after.contentItemDao().getById(1))
            } finally {
                after.close()
                context.deleteDatabase(name)
            }
        }
    }
}
