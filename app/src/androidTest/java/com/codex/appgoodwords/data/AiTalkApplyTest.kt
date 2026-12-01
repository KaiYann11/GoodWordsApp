package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

class AiTalkApplyTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: AppRepository
    private lateinit var executor: AiTalkExecutor
    private val text = "오늘 도서관에서 읽은 문장을 오래 생각했다. 일상에서 작은 행동을 이어 가는 일이 어떤 의미인지 내 경험과 함께 적어 두고, 다음에 다시 읽으며 오늘의 마음을 떠올리고 싶다."
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = AppRepository(db, db.contentItemDao(), db.exposureEventDao(), db.routineDao(), db.routineCheckDao(),
            db.routineMemoDao(), db.contentMemoDao(), LinkMetadataFetcher(), deletionDao = db.deletionDao(),
            diaryDao = db.diaryDao(), todoDao = db.todoDao(), bookDao = db.bookDao(), moodLogDao = db.moodLogDao(),
            bookReadingLogDao = db.bookReadingLogDao(), goalTimeLogDao = db.goalTimeLogDao())
        executor = AiTalkExecutor(db, repo, ::snapshot)
    }
    @After fun close() { db.close() }
    private suspend fun snapshot() = AppDataSnapshot(db.contentItemDao().getAll(), emptyList(), db.routineDao().getAll(),
        db.routineCheckDao().getAll(), db.routineMemoDao().getAll(), ReminderSettings(),
        diaries = db.diaryDao().getAll(), todos = db.todoDao().getAll(), books = db.bookDao().getAll(),
        moodLogs = db.moodLogDao().getAll(), bookReadingLogs = db.bookReadingLogDao().getAll(), goalTimeLogs = db.goalTimeLogDao().getAll())
    private suspend fun apply(state: AiTalkState): AiTalkState {
        var saved = state
        executor.apply(state) { before, after -> saved = state.copy(status = AiTalkStatus.APPLIED, undoBefore = before, undoAfter = after) }
        return AiTalk.decode(AiTalk.encode(listOf(saved))).single()
    }
    @Test fun laterFailureAndJournalFailureBothRollbackEverything() = runBlocking {
        val first = AiTalkAction(AiTalkKind.ADD, proposal = AiSortProposal(AiSortKind.MEMO, body = text))
        val missing = AiTalkAction(AiTalkKind.TODO_DONE, target = "missing")
        assertTrue(runCatching { apply(AiTalkState(actions = listOf(first, missing))) }.isFailure)
        assertTrue(snapshot().items.isEmpty())
        assertTrue(runCatching { executor.apply(AiTalkState(actions = listOf(first))) { _, _ -> error("disk full") } }.isFailure)
        assertTrue(snapshot().items.isEmpty())
    }
    @Test fun allMutationKindsUndoTogetherIncludingRepeatAndExistingReadingDay() = runBlocking {
        val day = LocalDate.now().minusDays(1)
        val routineId = db.routineDao().insert(RoutineEntity(syncId = "routine", title = "운동"))
        val goalId = repo.saveGoal(0, ContentType.GOAL, "꾸준히 배우기", text)
        val goal = repo.getContentItem(goalId)!!
        val book = repo.saveBook(BookDraft(title = "오래 읽고 싶은 책", totalPagesText = "300"))
        repo.updateBookProgress(book.id, 20, day)
        val todo = repo.saveTodo(TodoDraft(title = "매주 책 반납", dueDate = LocalDate.now(), repeat = TodoRepeatKind.WEEKLY))
        repo.saveDiary(DiaryDraft(entryDate = day, body = "원래 적어 둔 글\n\n$text"))
        val before = snapshot()
        val state = apply(AiTalkState(actions = listOf(
            AiTalkAction(AiTalkKind.ROUTINE_CHECK, target = "routine", date = day.toString()),
            AiTalkAction(AiTalkKind.ROUTINE_MEMO, target = "routine", date = day.toString(), text = text),
            AiTalkAction(AiTalkKind.TODO_DONE, target = todo.syncId),
            AiTalkAction(AiTalkKind.BOOK_PROGRESS, target = book.syncId, date = day.toString(), amount = 180),
            AiTalkAction(AiTalkKind.MOOD, date = day.toString(), mood = "GOOD"),
            AiTalkAction(AiTalkKind.GOAL_TIME, target = goal.syncId, date = day.toString(), amount = 45, text = text),
            AiTalkAction(AiTalkKind.DIARY_APPEND, date = day.toString(), text = text),
            AiTalkAction(AiTalkKind.ADD, proposal = AiSortProposal(AiSortKind.MEMO, body = text)),
            AiTalkAction(AiTalkKind.BOOK, name = "새로 담는 책", text = text)
        )))
        assertEquals(2, snapshot().routineChecks.size)
        assertEquals(2, snapshot().todos.size)
        assertEquals(180, repo.getBookById(book.id)!!.currentPage)
        assertTrue(executor.committed(state))
        assertTrue(runCatching { executor.apply(state) { _, _ -> fail("must not write") } }.isFailure)
        executor.undo(state)
        val after = snapshot()
        assertEquals(before.items.map { it.syncId }, after.items.map { it.syncId })
        assertEquals(before.diaries.single().body, after.diaries.single().body)
        assertEquals(before.books.single().currentPage, after.books.single().currentPage)
        assertEquals(before.bookReadingLogs.single().startPage, after.bookReadingLogs.single().startPage)
        assertEquals(before.bookReadingLogs.single().endPage, after.bookReadingLogs.single().endPage)
        assertEquals(before.todos.single().repeatedAt, after.todos.single().repeatedAt)
        assertFalse(after.todos.single().isDone)
        assertTrue(after.routineChecks.isEmpty()); assertTrue(after.routineMemos.isEmpty())
        assertTrue(after.moodLogs.isEmpty()); assertTrue(after.goalTimeLogs.isEmpty())
        val types = db.deletionDao().getAll().map { it.entityType }.toSet()
        assertTrue(types.containsAll(setOf(SyncEntityType.ROUTINE_CHECK, SyncEntityType.ROUTINE_MEMO,
            SyncEntityType.TODO, SyncEntityType.MOOD_LOG, SyncEntityType.GOAL_TIME_LOG, SyncEntityType.CONTENT_ITEM, SyncEntityType.BOOK)))
        assertEquals(routineId, after.routines.single().id)
    }
    @Test fun newDiaryAndReadingLogAreDeletedAndExistingMoodIsNotDeleted() = runBlocking {
        val day = LocalDate.now()
        val book = repo.saveBook(BookDraft(title = "책"))
        val mood = repo.saveMoodLog(day, DiaryMood.GOOD)!!
        val state = apply(AiTalkState(actions = listOf(
            AiTalkAction(AiTalkKind.MOOD, date = day.toString(), mood = "GOOD"),
            AiTalkAction(AiTalkKind.DIARY_APPEND, date = day.toString(), text = text),
            AiTalkAction(AiTalkKind.BOOK_PROGRESS, target = book.syncId, date = day.toString(), amount = 50))))
        executor.undo(state)
        assertEquals(listOf(mood.syncId), snapshot().moodLogs.map { it.syncId })
        assertTrue(snapshot().diaries.isEmpty()); assertTrue(snapshot().bookReadingLogs.isEmpty())
        assertTrue(db.deletionDao().getAll().any { it.entityType == SyncEntityType.BOOK_READING_LOG })
    }
    @Test fun laterEditBlocksUndoInsteadOfOverwritingIt() = runBlocking {
        val book = repo.saveBook(BookDraft(title = "책"))
        val state = apply(AiTalkState(actions = listOf(AiTalkAction(AiTalkKind.BOOK_PROGRESS, target = book.syncId,
            date = LocalDate.now().toString(), amount = 30))))
        repo.updateBookProgress(book.id, 60)
        assertTrue(runCatching { executor.undo(state) }.isFailure)
        assertEquals(60, repo.getBookById(book.id)!!.currentPage)
    }
}
