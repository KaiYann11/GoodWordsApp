package com.codex.appgoodwords.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 옛 판 DB를 지금 판까지 올려 보는 시험이 함께 씁니다(2026-12-10).
 *
 * 17→18~21→22 시험은 사슬을 22까지만 이어서, 판이 22를 넘은 뒤로 돌리면 "A migration from 22 to 30 was required"로
 * 떨어졌습니다. 평소 묶음에 없어 몰랐습니다. 사슬과 "그 판 뒤에 ALTER로 더한 칸"을 여기 한 곳에 두면, 새 판을 낼 때
 * 아래 두 목록에 한 줄씩만 더하면 됩니다.
 *
 * - [all]: 새 마이그레이션을 끝에 더합니다. [LATEST]도 함께 올립니다.
 * - [addedColumns]: 새 판이 `ALTER TABLE … ADD COLUMN`을 쓰면 그 칸을 적습니다. Room이 지금 모양으로 지은 표에는 칸이
 *   이미 있어서, 지워 두지 않으면 ALTER가 "칸이 이미 있다"로 깨집니다. 표를 새로 짓는 것은 `IF NOT EXISTS`라 적지 않습니다.
 */
internal object MigrationChain {
    const val LATEST = 31

    private val all: List<Migration> = listOf(
        AppDatabase.MIGRATION_17_18,
        AppDatabase.MIGRATION_18_19,
        AppDatabase.MIGRATION_19_20,
        AppDatabase.MIGRATION_20_21,
        AppDatabase.MIGRATION_21_22,
        AppDatabase.MIGRATION_22_23,
        AppDatabase.MIGRATION_23_24,
        AppDatabase.MIGRATION_24_25,
        AppDatabase.MIGRATION_25_26,
        AppDatabase.MIGRATION_26_27,
        AppDatabase.MIGRATION_27_28,
        AppDatabase.MIGRATION_28_29,
        AppDatabase.MIGRATION_29_30,
        AppDatabase.MIGRATION_30_31
    )

    /** 판(그 판으로 올리는 마이그레이션) → 그때 더한 칸(표, 칸). */
    private val addedColumns: Map<Int, List<Pair<String, String>>> = mapOf(
        22 to listOf("books" to "review"),
        23 to listOf("content_items" to "linkedRoutineSyncIds"),
        27 to listOf("todos" to "imageUris"),
        28 to listOf("routines" to "weekdays", "routines" to "timeOfDay"),
        29 to listOf("todos" to "repeatRule", "todos" to "repeatedAt"),
        30 to listOf("content_items" to "rotation")
    )

    /** [version]에서 지금 판까지 잇는 마이그레이션. */
    fun from(version: Int): Array<Migration> = all.filter { it.startVersion >= version }.toTypedArray()

    /** 지금 모양으로 지은 DB를 [version]의 모양으로 되돌립니다. 그 뒤에 더한 칸을 지우고 판 번호를 낮춥니다. */
    fun rollBackTo(database: SupportSQLiteDatabase, version: Int) {
        addedColumns.filterKeys { it > version }.values.flatten().forEach { (table, column) ->
            database.execSQL("ALTER TABLE $table DROP COLUMN $column")
        }
        database.version = version
    }
}
