package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 30→31은 공부 노트의 핵심 카드 표(`study_cards`)를 새로 짓습니다(사용자가 정함, 2026-12-11). 다른 표는 건드리지 않습니다.
 *
 * 마이그레이션이 없거나 틀리면 `fallbackToDestructiveMigration()`이 사용자 DB를 조용히 전부 지웁니다.
 * 그래서 쓰던 노트가 그대로 남는지, 새 표에 실제로 쓰고 읽을 수 있는지를 봅니다.
 */
class Migration30To31Test {
    @Test fun theUpgradeKeepsNotesAndOpensTheCardTable() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "migration-30-31-test.db"
            context.deleteDatabase(name)

            val note = ContentItemEntity(
                id = 1, syncId = "note-1", updatedAt = 5_000L, type = ContentType.CONCEPT, title = "TCP 연결",
                body = "3-way handshake", createdAt = 4_000L, rotation = QuoteRotation.NORMAL
            )
            val memo = ContentMemoEntity(
                id = 1, syncId = "memo-1", contentItemId = 1, contentItemSyncId = "note-1", contentTitle = "TCP 연결",
                body = "내일 다시 보기", createdAt = 6_000L, updatedAt = 6_000L
            )
            val before = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                before.contentItemDao().insert(note)
                before.contentMemoDao().insert(memo)
                // Room이 만든 DB에는 이미 새 표가 있습니다. 30의 모양으로 되돌려 놓아야 마이그레이션이 실제로 표를 짓는 길을 시험합니다.
                before.openHelper.writableDatabase.execSQL("DROP TABLE study_cards")
                before.openHelper.writableDatabase.version = 30
            } finally {
                before.close()
            }

            val after = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_30_31)
                .build()
            try {
                assertEquals(31, after.openHelper.writableDatabase.version)
                // 쓰던 노트와 메모가 그대로 있어야 합니다. 비었으면 통째로 지워진 것입니다.
                assertEquals(listOf(note), after.contentItemDao().getAll())
                assertEquals(listOf(memo), after.contentMemoDao().getAll())
                assertTrue(after.studyCardDao().getAll().isEmpty())

                // 새 표는 엔티티 그대로 쓰고 읽힙니다(칸 모양이 다르면 Room이 여기서 거부합니다).
                val card = StudyCardEntity(
                    id = 1, syncId = "card-1", updatedAt = 7_000L, noteSyncId = "note-1", question = "연결 수립 단계는?",
                    answer = "SYN → SYN-ACK → ACK", box = 2, dueDate = "2026-12-14", reviewCount = 2,
                    lastReviewedAt = 7_000L, createdAt = 6_500L
                )
                after.studyCardDao().insert(card)
                assertEquals(listOf(card), after.studyCardDao().getByNoteSyncId("note-1"))
            } finally {
                after.close()
                context.deleteDatabase(name)
            }
        }
    }
}
