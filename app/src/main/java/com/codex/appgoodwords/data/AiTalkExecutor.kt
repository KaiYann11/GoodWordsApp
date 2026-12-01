package com.codex.appgoodwords.data

import androidx.room.withTransaction
import java.time.LocalDate
import java.time.ZoneId

/**
 * Room과 DataStore 사이에는 공통 거래가 없습니다. SQL 커밋 전에 변경분을 먼저 내구성 있게 적습니다.
 * APPLYING 복구는 그 변경분을 대조할 뿐 실행을 반복하지 않습니다. 일부분만 맞으면 사용자의 후속 수정을 덮지 않습니다.
 */
class AiTalkExecutor(private val db: AppDatabase, private val repository: AppRepository,
    private val snapshot: suspend () -> AppDataSnapshot) {
    suspend fun apply(state: AiTalkState, journal: suspend (String, String) -> Unit): Int = db.withTransaction {
        check(state.undoAfter.isBlank()) { "이미 실행을 시작한 요청입니다." }
        val selected = state.actions.filter { it.selected }
        require(selected.isNotEmpty())
        val today = LocalDate.now()
        selected.forEach { require(AiTalk.issue(it, today) == null) { AiTalk.issue(it, today).orEmpty() } }
        val before = snapshot()
        selected.forEach { action -> perform(action, today) }
        val after = snapshot()
        val changedBefore = AiTalkJournal.changed(before, after)
        val changedAfter = AiTalkJournal.changed(after, before)
        journal(AppDataJson.toJson(changedBefore).toString(), AppDataJson.toJson(changedAfter).toString())
        selected.size
    }

    private suspend fun perform(a: AiTalkAction, today: LocalDate) {
        var s = snapshot()
        var target = a.target
        if (a.create && target.isBlank() && AiTalk.canCreate(a)) {
            if (a.kind in listOf(AiTalkKind.ROUTINE_CHECK, AiTalkKind.ROUTINE_MEMO)) {
                val old = s.routines.map { it.syncId }.toSet()
                repository.saveRoutine(RoutineDraft(title = a.name))
                target = snapshot().routines.single { it.syncId !in old }.syncId
            } else target = repository.saveBook(BookDraft(title = a.name)).syncId
            s = snapshot()
        }
        fun routine() = s.routines.singleOrNull { it.syncId == target } ?: error("루틴을 다시 골라 주세요.")
        fun book() = s.books.singleOrNull { it.syncId == target } ?: error("책을 다시 골라 주세요.")
        val date = AiSort.date(a.date) ?: today
        when (a.kind) {
            AiTalkKind.ROUTINE_CHECK -> checkNotNull(repository.checkRoutineOn(routine().id, date))
            AiTalkKind.ROUTINE_MEMO -> repository.saveRoutineMemo(routine().id, a.text, date)
            AiTalkKind.TODO_DONE -> {
                val todo = s.todos.singleOrNull { it.syncId == target && !it.isDone } ?: error("열린 할 일을 다시 골라 주세요.")
                checkNotNull(repository.toggleTodoDone(todo.id))
            }
            AiTalkKind.BOOK_PROGRESS -> checkNotNull(repository.updateBookProgress(book().id, a.amount, date))
            AiTalkKind.MOOD -> checkNotNull(repository.saveMoodLog(date, requireNotNull(DiaryMood.fromCode(a.mood))))
            AiTalkKind.GOAL_TIME -> repository.addGoalTime(s.items.single { it.syncId == target && it.type == ContentType.GOAL }.id,
                a.amount, a.text, RoutineDays.checkTime(date, System.currentTimeMillis(), ZoneId.systemDefault()))
            AiTalkKind.DIARY_APPEND -> {
                val diary = s.diaries.filter { it.entryDate == date.toString() && it.kind == DiaryKind.FREE.name }
                    .maxWithOrNull(compareBy<DiaryEntity> { it.createdAt }.thenBy { it.syncId })
                val draft = diary?.let(DiaryDraft::from) ?: DiaryDraft(entryDate = date)
                repository.saveDiary(draft.copy(body = listOf(draft.body, a.text.trim()).filter { it.isNotBlank() }.joinToString("\n\n")))
            }
            AiTalkKind.BOOK -> repository.saveBook(BookDraft(title = a.name, note = a.text))
            AiTalkKind.ADD -> {
                val p = AiSort.clean(a.proposal)
                val title = p.title.ifBlank { p.body.take(160) }
                val body = p.body.ifBlank { p.title }
                // 제목을 본문에서 끌어왔으면 덧말(할 일·루틴의 메모)에 같은 글을 또 넣지 않습니다(1.29.0과 같음).
                val note = if (p.title.isBlank()) "" else p.body
                when (p.kind) {
                    AiSortKind.TODO -> {
                        val due = AiSort.date(p.dueDate)
                        val minutes = RoutineSchedule.parseClock(p.time)
                        repository.saveTodo(TodoDraft(title = title, note = note, dueDate = due,
                            remindAt = if (due != null && minutes != null) due.atStartOfDay().plusMinutes(minutes.toLong())
                                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() else null))
                    }
                    AiSortKind.ROUTINE -> repository.saveRoutine(RoutineDraft(title = title, note = note,
                        weekdays = RoutineSchedule.normalized(RoutineSchedule.maskOf(p.weekdays)), timeOfDay = RoutineSchedule.parseClock(p.time)))
                    AiSortKind.BOOK_QUOTE -> repository.extractQuoteFromBook(book().id, body, p.page)
                    AiSortKind.HAPPY_MOMENT -> repository.saveHappyMoment(0, body, date, emptyList(), emptyList())
                    AiSortKind.LIKE -> repository.saveLike(0, title, p.category, p.body, emptyList())
                    else -> {
                        val type = requireNotNull(p.kind.contentType)
                        if (type.isGoal) repository.saveGoal(0, type, title, body)
                        else {
                            // 직접 담을 때와 같은 다듬기·확인을 거칩니다(주소면 링크·영상으로 고르지 않고 고른 종류를 지킴).
                            val draft = ContentNormalizer.normalize(ContentDraft(type = type, title = title, body = body,
                                author = p.author, category = p.category)).copy(type = type)
                            ContentNormalizer.validate(draft)
                            repository.saveContent(draft)
                        }
                    }
                }
            }
        }
    }

    suspend fun committed(state: AiTalkState): Boolean = db.withTransaction {
        if (state.undoAfter.isBlank()) return@withTransaction false
        val before = AppDataJson.fromJsonText(state.undoBefore)
        val after = AppDataJson.fromJsonText(state.undoAfter)
        AiTalkJournal.matches(snapshot(), after, before)
    }

    suspend fun undo(state: AiTalkState) = db.withTransaction {
        check(state.undoAfter.isNotBlank())
        val before = AppDataJson.fromJsonText(state.undoBefore)
        val after = AppDataJson.fromJsonText(state.undoAfter)
        val current = snapshot()
        check(AiTalkJournal.matches(current, after, before)) { "실행 뒤 바뀐 기록이 있어 묶음을 되돌리지 않았습니다." }
        val now = System.currentTimeMillis()
        restore(before, after, current, now)
    }
    private suspend fun restore(before: AppDataSnapshot, after: AppDataSnapshot, current: AppDataSnapshot, now: Long) {
        after.routineChecks.filter { row -> before.routineChecks.none { it.syncId == row.syncId } }.forEach { row ->
            db.routineCheckDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.ROUTINE_CHECK, now))
        }
        before.routineChecks.forEach { row ->
            val live = current.routineChecks.single { it.syncId == row.syncId }
            db.routineCheckDao().insert(row.copy(id = live.id, routineId = live.routineId))
        }
        after.routineMemos.filter { row -> before.routineMemos.none { it.syncId == row.syncId } }.forEach { row ->
            db.routineMemoDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.ROUTINE_MEMO, now))
        }
        before.routineMemos.forEach { row ->
            val live = current.routineMemos.single { it.syncId == row.syncId }
            db.routineMemoDao().insert(row.copy(id = live.id, routineId = live.routineId, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.bookReadingLogs.filter { row -> before.bookReadingLogs.none { it.syncId == row.syncId } }.forEach { row ->
            db.bookReadingLogDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.BOOK_READING_LOG, now))
        }
        before.bookReadingLogs.forEach { row ->
            val live = current.bookReadingLogs.single { it.syncId == row.syncId }
            db.bookReadingLogDao().insert(row.copy(id = live.id, bookId = live.bookId, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.goalTimeLogs.filter { row -> before.goalTimeLogs.none { it.syncId == row.syncId } }.forEach { row ->
            db.goalTimeLogDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.GOAL_TIME_LOG, now))
        }
        before.goalTimeLogs.forEach { row ->
            val live = current.goalTimeLogs.single { it.syncId == row.syncId }
            db.goalTimeLogDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.moodLogs.filter { row -> before.moodLogs.none { it.syncId == row.syncId } }.forEach { row ->
            db.moodLogDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.MOOD_LOG, now))
        }
        before.moodLogs.forEach { row ->
            val live = current.moodLogs.single { it.syncId == row.syncId }
            db.moodLogDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.diaries.filter { row -> before.diaries.none { it.syncId == row.syncId } }.forEach { row ->
            db.diaryDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.DIARY, now))
        }
        before.diaries.forEach { row ->
            val live = current.diaries.single { it.syncId == row.syncId }
            db.diaryDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.todos.filter { row -> before.todos.none { it.syncId == row.syncId } }.forEach { row ->
            db.todoDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.TODO, now))
        }
        before.todos.forEach { row ->
            val live = current.todos.single { it.syncId == row.syncId }
            db.todoDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.books.filter { row -> before.books.none { it.syncId == row.syncId } }.forEach { row ->
            db.bookDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.BOOK, now))
        }
        before.books.forEach { row ->
            val live = current.books.single { it.syncId == row.syncId }
            db.bookDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.routines.filter { row -> before.routines.none { it.syncId == row.syncId } }.forEach { row ->
            db.routineDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.ROUTINE, now))
        }
        before.routines.forEach { row ->
            val live = current.routines.single { it.syncId == row.syncId }
            db.routineDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
        after.items.filter { row -> before.items.none { it.syncId == row.syncId } }.forEach { row ->
            db.contentItemDao().deleteBySyncIds(listOf(row.syncId))
            db.deletionDao().insert(DeletionEntity(row.syncId, SyncEntityType.CONTENT_ITEM, now))
        }
        before.items.forEach { row ->
            val live = current.items.single { it.syncId == row.syncId }
            db.contentItemDao().insert(row.copy(id = live.id, updatedAt = maxOf(now, live.updatedAt + 1)))
        }
    }
}

internal object AiTalkJournal {
    /** a에만 있는(바뀌었거나 새로 생긴) 줄. 체크·글귀가 수천 줄이어도 한 번 훑도록 해시 집합으로 견줍니다. */
    fun changed(a: AppDataSnapshot, b: AppDataSnapshot): AppDataSnapshot = empty().copy(
        routineChecks = a.routineChecks.filterNot(b.routineChecks.toHashSet()::contains),
        routineMemos = a.routineMemos.filterNot(b.routineMemos.toHashSet()::contains),
        bookReadingLogs = a.bookReadingLogs.filterNot(b.bookReadingLogs.toHashSet()::contains),
        goalTimeLogs = a.goalTimeLogs.filterNot(b.goalTimeLogs.toHashSet()::contains),
        moodLogs = a.moodLogs.filterNot(b.moodLogs.toHashSet()::contains),
        diaries = a.diaries.filterNot(b.diaries.toHashSet()::contains),
        todos = a.todos.filterNot(b.todos.toHashSet()::contains),
        books = a.books.filterNot(b.books.toHashSet()::contains),
        routines = a.routines.filterNot(b.routines.toHashSet()::contains),
        items = a.items.filterNot(b.items.toHashSet()::contains)
    )
    fun matches(current: AppDataSnapshot, expected: AppDataSnapshot, other: AppDataSnapshot): Boolean {
        run {
            val ids = (expected.routineChecks + other.routineChecks).map { it.syncId }.toSet()
            val actual = current.routineChecks.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0, routineId = 0) }
            if (actual != expected.routineChecks.associate { it.syncId to it.copy(id = 0, routineId = 0) }) return false
        }
        run {
            val ids = (expected.routineMemos + other.routineMemos).map { it.syncId }.toSet()
            val actual = current.routineMemos.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0, routineId = 0) }
            if (actual != expected.routineMemos.associate { it.syncId to it.copy(id = 0, routineId = 0) }) return false
        }
        run {
            val ids = (expected.bookReadingLogs + other.bookReadingLogs).map { it.syncId }.toSet()
            val actual = current.bookReadingLogs.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0, bookId = 0) }
            if (actual != expected.bookReadingLogs.associate { it.syncId to it.copy(id = 0, bookId = 0) }) return false
        }
        run {
            val ids = (expected.goalTimeLogs + other.goalTimeLogs).map { it.syncId }.toSet()
            val actual = current.goalTimeLogs.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.goalTimeLogs.associate { it.syncId to it.copy(id = 0) }) return false
        }
        run {
            val ids = (expected.moodLogs + other.moodLogs).map { it.syncId }.toSet()
            val actual = current.moodLogs.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.moodLogs.associate { it.syncId to it.copy(id = 0) }) return false
        }
        run {
            val ids = (expected.diaries + other.diaries).map { it.syncId }.toSet()
            val actual = current.diaries.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.diaries.associate { it.syncId to it.copy(id = 0) }) return false
        }
        run {
            val ids = (expected.todos + other.todos).map { it.syncId }.toSet()
            val actual = current.todos.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.todos.associate { it.syncId to it.copy(id = 0) }) return false
        }
        run {
            val ids = (expected.books + other.books).map { it.syncId }.toSet()
            val actual = current.books.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.books.associate { it.syncId to it.copy(id = 0) }) return false
        }
        run {
            val ids = (expected.routines + other.routines).map { it.syncId }.toSet()
            val actual = current.routines.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.routines.associate { it.syncId to it.copy(id = 0) }) return false
        }
        run {
            val ids = (expected.items + other.items).map { it.syncId }.toSet()
            val actual = current.items.filter { it.syncId in ids }.associate { it.syncId to it.copy(id = 0) }
            if (actual != expected.items.associate { it.syncId to it.copy(id = 0) }) return false
        }
        return true
    }
    private fun empty() = AppDataSnapshot(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), ReminderSettings())
}
