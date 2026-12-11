package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 22→23은 보관함 기록에 "이어 둔 루틴" 칸을 더합니다. 이상향·목표·롤모델 세 종류 자체는 표를 건드리지 않습니다.
 *
 * 마이그레이션이 없거나 틀리면 `fallbackToDestructiveMigration()`이 사용자 DB를 조용히 전부 지웁니다.
 * 그래서 쓰던 기록이 그대로 남는지와, 새 칸에 실제로 쓸 수 있는지를 봅니다.
 */
class Migration22To23Test {
    @Test fun theUpgradeKeepsRecordsAndAddsRoomForLinkedRoutines() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration-22-23-test.db"
        context.deleteDatabase(name)

        val quote = ContentItemEntity(
            id = 1, syncId = "quote-1", type = ContentType.QUOTE, title = "글귀", body = "본문",
            tags = listOf("습관"), bookSyncId = "book-1", bookPage = 12
        )
        val memo = ContentMemoEntity(id = 1, syncId = "memo-1", contentItemId = 1, contentItemSyncId = "quote-1", contentTitle = "글귀", body = "덧메모")
        val routine = RoutineEntity(id = 1, syncId = "routine-1", title = "아침 산책")
        val before = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        try {
            before.contentItemDao().insert(quote)
            before.contentMemoDao().insert(memo)
            before.routineDao().insert(routine)
            // Room이 만든 표에는 이미 새 칸이 있습니다. 22의 모양으로 되돌려 놓아야
            // ALTER가 실제로 걸리는 길을 시험하게 됩니다(그러지 않으면 "칸이 이미 있다"로 끝납니다).
            before.openHelper.writableDatabase.execSQL("ALTER TABLE content_items DROP COLUMN linkedRoutineSyncIds")
            before.openHelper.writableDatabase.execSQL("ALTER TABLE todos DROP COLUMN imageUris")
            before.openHelper.writableDatabase.execSQL("ALTER TABLE routines DROP COLUMN weekdays")
            before.openHelper.writableDatabase.execSQL("ALTER TABLE routines DROP COLUMN timeOfDay")
            before.openHelper.writableDatabase.execSQL("ALTER TABLE todos DROP COLUMN repeatRule")
            before.openHelper.writableDatabase.execSQL("ALTER TABLE todos DROP COLUMN repeatedAt")
            before.openHelper.writableDatabase.execSQL("ALTER TABLE content_items DROP COLUMN rotation")
            before.openHelper.writableDatabase.version = 22
        } finally {
            before.close()
        }

        // 지금 판까지 잇습니다(Migration20To21Test와 같은 방식). 23→24·24→25·25→26은 표만, 26→27은 할 일에 칸 하나만 더하므로
        // 여기서 본 것을 건드리지 않습니다. 할 일의 새 칸도 위에서 지워 두어야 26→27의 ALTER가 "칸이 이미 있다"로 깨지지 않습니다.
        val after = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_22_23,
                AppDatabase.MIGRATION_23_24,
                AppDatabase.MIGRATION_24_25,
                AppDatabase.MIGRATION_25_26,
                AppDatabase.MIGRATION_26_27,
                AppDatabase.MIGRATION_27_28,
                AppDatabase.MIGRATION_28_29,
                AppDatabase.MIGRATION_29_30, AppDatabase.MIGRATION_30_31
            )
            .build()
        try {
            assertEquals(31, after.openHelper.writableDatabase.version)
            // 쓰던 기록이 그대로 있어야 합니다. 비었으면 통째로 지워진 것입니다.
            assertEquals(quote, after.contentItemDao().getById(quote.id))
            assertEquals(1, after.contentMemoDao().getAll().size)
            assertEquals(1, after.routineDao().getAll().size)
            // 옛 기록은 이어 둔 루틴이 빈 목록입니다. NULL이 아니어야 읽는 쪽이 갈라지지 않습니다.
            assertEquals(emptyList<String>(), after.contentItemDao().getById(quote.id)?.linkedRoutineSyncIds)

            // 새 종류는 새 칸과 함께 그대로 담깁니다.
            val goal = ContentItemEntity(
                id = 2, syncId = "goal-1", type = ContentType.GOAL, title = "올해 마라톤 완주", body = "",
                linkedRoutineSyncIds = listOf("routine-1")
            )
            after.contentItemDao().insert(goal)
            assertEquals(goal, after.contentItemDao().getById(goal.id))
        } finally {
            after.close()
            context.deleteDatabase(name)
        }
    }
}
