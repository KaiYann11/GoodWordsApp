package com.codex.appgoodwords.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ContentItemEntity::class,
        ExposureEventEntity::class,
        RoutineEntity::class,
        RoutineCheckEntity::class,
        RoutineMemoEntity::class,
        ContentMemoEntity::class,
        DeletionEntity::class,
        DiaryEntity::class,
        TodoEntity::class,
        BookEntity::class,
        GrowthReportEntity::class,
        MoodLogEntity::class,
        BookReadingLogEntity::class,
        StepCountEntity::class,
        WalkEntity::class,
        GoalTimeLogEntity::class,
        RecordLinkEntity::class,
        StudyCardEntity::class
    ],
    version = 31,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contentItemDao(): ContentItemDao
    abstract fun exposureEventDao(): ExposureEventDao
    abstract fun routineDao(): RoutineDao
    abstract fun routineCheckDao(): RoutineCheckDao
    abstract fun routineMemoDao(): RoutineMemoDao
    abstract fun contentMemoDao(): ContentMemoDao
    abstract fun deletionDao(): DeletionDao
    abstract fun diaryDao(): DiaryDao
    abstract fun todoDao(): TodoDao
    abstract fun bookDao(): BookDao
    abstract fun growthReportDao(): GrowthReportDao
    abstract fun moodLogDao(): MoodLogDao
    abstract fun bookReadingLogDao(): BookReadingLogDao
    abstract fun stepCountDao(): StepCountDao
    abstract fun walkDao(): WalkDao
    abstract fun goalTimeLogDao(): GoalTimeLogDao
    abstract fun recordLinkDao(): RecordLinkDao
    abstract fun studyCardDao(): StudyCardDao

    companion object {
        /**
         * 공부 노트의 핵심 카드를 담을 자리를 만듭니다(사용자가 정함, 2026-12-11). 기존 표는 건드리지 않습니다.
         *
         * 옮겨 올 것이 없습니다 — 이제부터 쌓습니다. 칸·인덱스 이름은 [StudyCardEntity]와 정확히 같아야 합니다.
         */
        val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS study_cards (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "noteSyncId TEXT NOT NULL, " +
                        "question TEXT NOT NULL, " +
                        "answer TEXT NOT NULL, " +
                        "box INTEGER NOT NULL, " +
                        "dueDate TEXT NOT NULL, " +
                        "reviewCount INTEGER NOT NULL, " +
                        "lastReviewedAt INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_study_cards_syncId ON study_cards (syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_study_cards_noteSyncId ON study_cards (noteSyncId)")
            }
        }

        /**
         * 글귀가 돌아오는 빈도를 더합니다(사용자가 정함, 2026-12-09 — 더 자주·덜 자주·그만 보기). 다른 표는 건드리지 않습니다.
         *
         * 이미 있는 기록은 모두 보통(`NORMAL`)입니다. 칸 이름은 [ContentItemEntity.rotation]과 정확히 같아야 합니다.
         */
        val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE content_items ADD COLUMN rotation TEXT NOT NULL DEFAULT 'NORMAL'")
            }
        }

        /**
         * 할 일에 반복을 더합니다(사용자가 정함, 2026-11-19). 다른 표는 건드리지 않습니다.
         *
         * 규칙은 빈 글이 기본값입니다 — 이미 있는 할 일은 모두 한 번뿐입니다. 다음 회차를 만든 때는 NULL이 "아직"입니다.
         * 칸 이름은 [TodoEntity.repeatRule]·[TodoEntity.repeatedAt]과 정확히 같아야 합니다.
         */
        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE todos ADD COLUMN repeatRule TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE todos ADD COLUMN repeatedAt INTEGER")
            }
        }

        /**
         * 루틴에 요일과 시각을 더합니다(사용자가 정함, 2026-11-17). 다른 표는 건드리지 않습니다.
         *
         * 요일은 매일(127)을 기본값으로 둡니다 — 이미 있는 루틴도 매일입니다. 시각은 NULL이 상시입니다.
         * 칸 이름은 [RoutineEntity.weekdays]·[RoutineEntity.timeOfDay]와 정확히 같아야 합니다.
         */
        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE routines ADD COLUMN weekdays INTEGER NOT NULL DEFAULT 127")
                database.execSQL("ALTER TABLE routines ADD COLUMN timeOfDay INTEGER")
            }
        }

        /**
         * 할 일에 사진 칸을 더합니다(사용자가 정함, 2026-11-15). 다른 표는 건드리지 않습니다.
         *
         * 빈 목록(`[]`)을 기본값으로 둡니다 — 일기·보관함의 `imageUris`와 같습니다. NULL을 허용하면 읽는 쪽마다
         * "없음"과 "빈 목록"을 따로 다뤄야 합니다. 칸 이름은 [TodoEntity.imageUris]와 정확히 같아야 합니다.
         */
        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE todos ADD COLUMN imageUris TEXT NOT NULL DEFAULT '[]'")
            }
        }

        /**
         * 기록끼리 잇는 줄을 담을 자리를 만듭니다(사용자가 정함, 2026-11-12). 기존 표는 건드리지 않습니다.
         *
         * 행복한 순간·좋아하는 것은 보관함 종류라 표가 따로 없습니다(`content_items`의 `type`이 이름으로 담깁니다).
         * 옮겨 올 것이 없습니다 — 이제부터 쌓습니다. 칸·인덱스 이름은 [RecordLinkEntity]와 정확히 같아야 합니다.
         */
        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS record_links (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "fromKind TEXT NOT NULL, " +
                        "fromSyncId TEXT NOT NULL, " +
                        "toKind TEXT NOT NULL, " +
                        "toSyncId TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_record_links_syncId ON record_links (syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_record_links_fromSyncId ON record_links (fromSyncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_record_links_toSyncId ON record_links (toSyncId)")
            }
        }

        /**
         * 목표에 들인 시간을 담을 자리를 만듭니다(사용자가 정함, 2026-11-08). 기존 표는 건드리지 않습니다.
         *
         * 옮겨 올 것이 없습니다 — 이제부터 쌓습니다. 칸·인덱스 이름은 [GoalTimeLogEntity]와 정확히 같아야 합니다.
         */
        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS goal_time_logs (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "goalSyncId TEXT NOT NULL, " +
                        "minutes INTEGER NOT NULL, " +
                        "note TEXT NOT NULL, " +
                        "loggedAt INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_goal_time_logs_syncId ON goal_time_logs (syncId)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_goal_time_logs_goalSyncId_loggedAt ON goal_time_logs (goalSyncId, loggedAt)"
                )
            }
        }

        /**
         * 하루 걸음 수와 걷기를 담을 자리를 만듭니다(사용자가 정함, 2026-11-07). 기존 표는 건드리지 않습니다.
         *
         * 옮겨 올 것이 없습니다. 걸음 수는 Health Connect에서 지난 30일을 다시 읽어 오고, 걷기는 이제부터 기록합니다.
         * 칸·인덱스 이름은 [StepCountEntity]·[WalkEntity]와 정확히 같아야 합니다 — 어긋나면 Room이 열기를 거부합니다.
         */
        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS step_counts (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "date TEXT NOT NULL, " +
                        "steps INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_step_counts_syncId ON step_counts (syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_step_counts_date ON step_counts (date)")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS walks (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "startedAt INTEGER NOT NULL, " +
                        "endedAt INTEGER NOT NULL, " +
                        "distanceMeters INTEGER NOT NULL, " +
                        "steps INTEGER NOT NULL, " +
                        "path TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_walks_syncId ON walks (syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_walks_startedAt ON walks (startedAt)")
            }
        }

        /**
         * 이상향·목표·롤모델에 이어 둔 루틴을 담을 자리를 만듭니다. 세 종류 자체는 표를 건드리지 않습니다.
         *
         * 빈 목록(`[]`)을 기본값으로 둡니다. 글귀처럼 루틴을 잇지 않는 기록이 대부분이고, NULL을 허용하면
         * 읽는 쪽마다 "없음"과 "빈 목록"을 따로 다뤄야 합니다(첨부 칸 `imageUris`와 같은 방식).
         */
        val MIGRATION_22_23 = object : Migration(22, 23) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE content_items ADD COLUMN linkedRoutineSyncIds TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        /**
         * 책에 독후감 자리를 만듭니다. 원칙 종류는 표를 건드리지 않습니다.
         *
         * 빈 문자열을 기본값으로 둡니다. NULL을 허용하면 읽는 쪽마다 "없음"과 "빈 글"을
         * 따로 다뤄야 하는데, 안 쓴 독후감과 지운 독후감은 사용자에게 같은 것입니다.
         */
        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE books ADD COLUMN review TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 날짜별 독서 기록을 담을 자리를 만듭니다.
         *
         * 지난 기록은 옮겨 올 것이 없습니다. 책에는 마지막 쪽만 남아 있어서 언제 읽었는지
         * 알 수 없기 때문입니다. 독서 걸음은 이 표가 쌓이는 오늘부터 셉니다.
         */
        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS book_reading_logs (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "bookId INTEGER NOT NULL, " +
                        "bookSyncId TEXT NOT NULL, " +
                        "bookTitle TEXT NOT NULL, " +
                        "readDate TEXT NOT NULL, " +
                        "startPage INTEGER NOT NULL, " +
                        "endPage INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_book_reading_logs_syncId " +
                        "ON book_reading_logs (syncId)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_book_reading_logs_bookSyncId " +
                        "ON book_reading_logs (bookSyncId)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_book_reading_logs_readDate " +
                        "ON book_reading_logs (readDate)"
                )
            }
        }

        /** 테이블은 그대로 두고, 개념 종류를 모르는 앱·서버와 형식을 구분합니다. */
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(database: SupportSQLiteDatabase) = Unit
        }

        /** 테이블은 그대로 두고, 금지(NOT_TO_DO) 종류를 모르는 앱·서버와 형식을 구분합니다. */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(database: SupportSQLiteDatabase) = Unit
        }

        /** 저장 구조는 같고, 임시저장소·메모 종류를 모르는 서버와 동기화하지 않도록 버전을 맞춥니다. */
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(database: SupportSQLiteDatabase) = Unit
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE content_items ADD COLUMN imageUris TEXT NOT NULL DEFAULT '[]'"
                )
                database.execSQL(
                    "ALTER TABLE content_items ADD COLUMN videoUris TEXT NOT NULL DEFAULT '[]'"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("UPDATE content_items SET showCount = 0, lastShownAt = NULL")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS routines (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "note TEXT NOT NULL, " +
                        "category TEXT NOT NULL, " +
                        "reminderEnabled INTEGER NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS routine_checks (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "routineId INTEGER NOT NULL, " +
                        "routineTitle TEXT NOT NULL, " +
                        "checkedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(routineId) REFERENCES routines(id) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_routine_checks_checkedAt ON routine_checks(checkedAt)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_routine_checks_routineId_checkedAt " +
                        "ON routine_checks(routineId, checkedAt)"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS routine_memos (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "routineId INTEGER NOT NULL, " +
                        "routineTitle TEXT NOT NULL, " +
                        "body TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(routineId) REFERENCES routines(id) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_routine_memos_createdAt ON routine_memos(createdAt)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_routine_memos_routineId_createdAt " +
                        "ON routine_memos(routineId, createdAt)"
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS routine_checks_new (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "routineId INTEGER NOT NULL, " +
                        "routineTitle TEXT NOT NULL, " +
                        "checkedAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL(
                    "INSERT INTO routine_checks_new (id, routineId, routineTitle, checkedAt) " +
                        "SELECT id, routineId, routineTitle, checkedAt FROM routine_checks"
                )
                database.execSQL("DROP TABLE routine_checks")
                database.execSQL("ALTER TABLE routine_checks_new RENAME TO routine_checks")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_routine_checks_checkedAt ON routine_checks(checkedAt)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_routine_checks_routineId_checkedAt " +
                        "ON routine_checks(routineId, checkedAt)"
                )

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS routine_memos_new (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "routineId INTEGER NOT NULL, " +
                        "routineTitle TEXT NOT NULL, " +
                        "body TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL(
                    "INSERT INTO routine_memos_new (id, routineId, routineTitle, body, createdAt) " +
                        "SELECT id, routineId, routineTitle, body, createdAt FROM routine_memos"
                )
                database.execSQL("DROP TABLE routine_memos")
                database.execSQL("ALTER TABLE routine_memos_new RENAME TO routine_memos")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_routine_memos_createdAt ON routine_memos(createdAt)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_routine_memos_routineId_createdAt " +
                        "ON routine_memos(routineId, createdAt)"
                )
            }
        }

        /**
         * 기기 간 병합을 위한 스키마.
         *
         * 각 레코드에 기기와 무관한 syncId를 부여하고, 수정 가능한 레코드에는 updatedAt을 둡니다.
         * 삭제는 deletions 표식으로 남겨야 상대 기기에서 되살아나지 않습니다.
         * 노출 순환 기준인 lastSurfacedAt도 여기서 항목으로 옮겨, 이력을 지워도 순환이 유지되게 합니다.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // SQLite에는 uuid()가 없어 randomblob으로 충분히 고유한 값을 만든다.
                val newSyncId = "lower(hex(randomblob(16)))"

                database.execSQL("ALTER TABLE content_items ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE content_items ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE content_items ADD COLUMN lastSurfacedAt INTEGER")
                database.execSQL("UPDATE content_items SET syncId = $newSyncId WHERE syncId = ''")
                database.execSQL("UPDATE content_items SET updatedAt = createdAt WHERE updatedAt = 0")
                // 기존 노출 이력에서 마지막 노출 시각을 끌어와 순환 상태를 잃지 않게 한다.
                database.execSQL(
                    "UPDATE content_items SET lastSurfacedAt = (" +
                        "SELECT MAX(occurredAt) FROM exposure_events " +
                        "WHERE exposure_events.contentItemId = content_items.id " +
                        "AND exposure_events.eventType = 'SURFACED')"
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_content_items_syncId ON content_items(syncId)"
                )

                database.execSQL("ALTER TABLE routines ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE routines ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                database.execSQL("UPDATE routines SET syncId = $newSyncId WHERE syncId = ''")
                database.execSQL("UPDATE routines SET updatedAt = createdAt WHERE updatedAt = 0")
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_routines_syncId ON routines(syncId)"
                )

                database.execSQL("ALTER TABLE routine_memos ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE routine_memos ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                database.execSQL("UPDATE routine_memos SET syncId = $newSyncId WHERE syncId = ''")
                database.execSQL("UPDATE routine_memos SET updatedAt = createdAt WHERE updatedAt = 0")
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_routine_memos_syncId ON routine_memos(syncId)"
                )

                database.execSQL("ALTER TABLE routine_checks ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("UPDATE routine_checks SET syncId = $newSyncId WHERE syncId = ''")
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_routine_checks_syncId ON routine_checks(syncId)"
                )

                database.execSQL("ALTER TABLE exposure_events ADD COLUMN syncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("UPDATE exposure_events SET syncId = $newSyncId WHERE syncId = ''")
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_exposure_events_syncId ON exposure_events(syncId)"
                )

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS deletions (" +
                        "syncId TEXT PRIMARY KEY NOT NULL, " +
                        "entityType TEXT NOT NULL, " +
                        "deletedAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_deletions_deletedAt ON deletions(deletedAt)")
            }
        }

        /**
         * 자식 레코드가 부모를 기기와 무관하게 가리키도록 syncId 참조를 추가합니다.
         *
         * 8에서는 이벤트가 부모를 contentItemId(기기마다 따로 증가하는 값)로만 가리켰습니다.
         * 그래서 두 기기를 병합하면 A기기 id=1과 B기기 id=1이 한 DB에 함께 들어와,
         * 이벤트가 엉뚱한 항목에 붙고 같은 id끼리 서로를 덮어썼습니다.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE exposure_events ADD COLUMN contentItemSyncId TEXT NOT NULL DEFAULT ''"
                )
                database.execSQL("ALTER TABLE routine_checks ADD COLUMN routineSyncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE routine_memos ADD COLUMN routineSyncId TEXT NOT NULL DEFAULT ''")

                // 한 기기 안에서는 숫자 id가 정확하므로, 지금 참조를 syncId로 옮겨 둔다.
                database.execSQL(
                    "UPDATE exposure_events SET contentItemSyncId = COALESCE((" +
                        "SELECT syncId FROM content_items WHERE content_items.id = exposure_events.contentItemId" +
                        "), '')"
                )
                database.execSQL(
                    "UPDATE routine_checks SET routineSyncId = COALESCE((" +
                        "SELECT syncId FROM routines WHERE routines.id = routine_checks.routineId" +
                        "), '')"
                )
                database.execSQL(
                    "UPDATE routine_memos SET routineSyncId = COALESCE((" +
                        "SELECT syncId FROM routines WHERE routines.id = routine_memos.routineId" +
                        "), '')"
                )
            }
        }

        /**
         * 일기와 할 일을 추가합니다.
         *
         * 둘 다 기존 표에 손대지 않고 새 표만 만듭니다. 기존 데이터는 그대로 남습니다.
         * 날짜는 기기 시간대가 달라도 같은 날로 읽히도록 ISO 문자열(`yyyy-MM-dd`)로 둡니다.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS diaries (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "entryDate TEXT NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "body TEXT NOT NULL, " +
                        "imageUris TEXT NOT NULL, " +
                        "videoUris TEXT NOT NULL, " +
                        "audioUris TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_diaries_syncId ON diaries(syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_diaries_entryDate ON diaries(entryDate)")

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS todos (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "note TEXT NOT NULL, " +
                        "dueDate TEXT NOT NULL, " +
                        // 알람과 완료 시각은 없을 수 있어 NULL을 허용한다.
                        "remindAt INTEGER, " +
                        "doneAt INTEGER, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_todos_syncId ON todos(syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_todos_dueDate ON todos(dueDate)")
            }
        }

        /**
         * 일기에 날씨와 기분을 붙입니다.
         *
         * 이미 쓴 일기는 고른 적이 없으므로 빈 문자열이 됩니다. 화면에서는 아무것도 안 보입니다.
         * 값은 [DiaryWeather]·[DiaryMood]의 이름이고, 모르는 값이 들어와도 읽기만 실패합니다.
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE diaries ADD COLUMN weather TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE diaries ADD COLUMN mood TEXT NOT NULL DEFAULT ''")
            }
        }

        /**
         * 독서 관리를 추가합니다.
         *
         * 책 표를 새로 만들고, 글귀가 어느 책 몇 쪽에서 나왔는지 가리킬 열을 붙입니다.
         * 책은 `bookSyncId`로 가리킵니다. 숫자 id는 기기마다 따로 증가해서
         * 다른 기기로 넘어가면 엉뚱한 책을 가리킵니다.
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS books (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "title TEXT NOT NULL, " +
                        "author TEXT NOT NULL, " +
                        "totalPages INTEGER NOT NULL, " +
                        "currentPage INTEGER NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "note TEXT NOT NULL, " +
                        // 시작·완독 시각은 없을 수 있어 NULL을 허용한다.
                        "startedAt INTEGER, " +
                        "finishedAt INTEGER, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_books_syncId ON books(syncId)")
                database.execSQL("CREATE INDEX IF NOT EXISTS index_books_status ON books(status)")

                database.execSQL("ALTER TABLE content_items ADD COLUMN bookSyncId TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE content_items ADD COLUMN bookPage INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 감사·반성 일기를 추가합니다.
         *
         * 이미 쓴 일기는 자유 일기(`FREE`)가 되고 답은 비어 있습니다. 화면에서 달라지는 것이 없습니다.
         * 물음마다 열을 따로 두지 않고 답을 한 목록으로 담는 이유는,
         * 물음이 바뀌거나 늘 때마다 스키마를 또 고쳐야 하기 때문입니다.
         */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE diaries ADD COLUMN kind TEXT NOT NULL DEFAULT 'FREE'")
                database.execSQL("ALTER TABLE diaries ADD COLUMN answers TEXT NOT NULL DEFAULT '[]'")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE routines ADD COLUMN orderIndex INTEGER NOT NULL DEFAULT 0")
                // 전부 0으로 두면 차례가 뒤죽박죽으로 보인다. 지금까지 보이던 줄(새 루틴이 위)을
                // 그대로 번호로 굳혀서, 사용자가 앱을 열었을 때 어제와 같은 순서를 본다.
                database.execSQL(
                    "UPDATE routines SET orderIndex = (" +
                        "SELECT COUNT(*) FROM routines AS newer " +
                        "WHERE newer.createdAt > routines.createdAt " +
                        "OR (newer.createdAt = routines.createdAt AND newer.id > routines.id))"
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // AI가 써 준 성장 피드백을 담는 표입니다. 목록 열은 JSON 문자열로 들어갑니다.
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS growth_reports (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "period TEXT NOT NULL, " +
                        "periodStart TEXT NOT NULL, " +
                        "periodEnd TEXT NOT NULL, " +
                        "model TEXT NOT NULL, " +
                        "strengths TEXT NOT NULL, " +
                        "improvements TEXT NOT NULL, " +
                        "suggestedQuote TEXT NOT NULL, " +
                        "suggestedQuoteAuthor TEXT NOT NULL, " +
                        "suggestedRoutines TEXT NOT NULL, " +
                        "guide TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                // syncId가 두 벌이면 병합이 어느 쪽인지 알 수 없게 됩니다.
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_growth_reports_syncId ON growth_reports (syncId)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_growth_reports_createdAt ON growth_reports (createdAt)"
                )
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // 일기를 쓰지 않은 날에도 기분만 남길 수 있게 하는 표입니다.
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS mood_logs (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "entryDate TEXT NOT NULL, " +
                        "mood TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                // syncId가 두 벌이면 병합이 어느 쪽인지 알 수 없게 됩니다.
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_mood_logs_syncId ON mood_logs (syncId)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_mood_logs_entryDate ON mood_logs (entryDate)"
                )
                // 예전 일기의 기분은 옮기지 않습니다. 일기에 딸린 것은 일기에 그대로 두고,
                // 찍어 둔 것이 없는 날은 DayMood가 일기에서 읽습니다. 옮기면 일기를 고칠 때
                // 두 값이 어긋나기 시작합니다.
            }
        }

        /**
         * 글귀에 메모를 달고, 글귀에서 루틴을 뽑을 수 있게 합니다.
         *
         * 새 표(`content_memos`)와 루틴의 출처 열을 함께 붙입니다. 기존 표의 내용은 건드리지
         * 않으므로 이미 담아 둔 글귀와 루틴은 그대로 남습니다. 출처를 모르던 시절의 루틴은
         * 빈 문자열이 되어, 화면에서는 그냥 직접 만든 루틴으로 보입니다.
         */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS content_memos (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "syncId TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "contentItemId INTEGER NOT NULL, " +
                        // 숫자 id는 기기마다 따로 증가해서 기기 간에는 이 값으로 글귀를 가리킨다.
                        "contentItemSyncId TEXT NOT NULL, " +
                        "contentTitle TEXT NOT NULL, " +
                        "body TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL" +
                        ")"
                )
                // syncId가 두 벌이면 병합이 어느 쪽인지 알 수 없게 됩니다.
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_content_memos_syncId ON content_memos (syncId)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_content_memos_createdAt ON content_memos (createdAt)"
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_content_memos_contentItemId_createdAt " +
                        "ON content_memos (contentItemId, createdAt)"
                )

                // 이 루틴을 뽑아낸 글귀. 책을 가리키는 bookSyncId와 같은 이유로 syncId를 씁니다.
                database.execSQL(
                    "ALTER TABLE routines ADD COLUMN sourceContentSyncId TEXT NOT NULL DEFAULT ''"
                )
            }
        }
    }
}
