package com.codex.appgoodwords.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AppDataSnapshot(
    val items: List<ContentItemEntity>,
    val events: List<ExposureEventEntity>,
    val routines: List<RoutineEntity>,
    val routineChecks: List<RoutineCheckEntity>,
    val routineMemos: List<RoutineMemoEntity>,
    val settings: ReminderSettings,
    /** 설정은 레코드가 아니라 한 덩어리여서 마지막으로 손댄 시각으로 승자를 정한다. */
    val settingsUpdatedAt: Long = 0L,
    val deletions: List<DeletionEntity> = emptyList(),
    val diaries: List<DiaryEntity> = emptyList(),
    val todos: List<TodoEntity> = emptyList(),
    val books: List<BookEntity> = emptyList(),
    val growthReports: List<GrowthReportEntity> = emptyList(),
    val moodLogs: List<MoodLogEntity> = emptyList(),
    /** 날짜별 독서 기록. 책에는 마지막 쪽만 남아서, 언제 읽었는지는 여기에만 있습니다. */
    val bookReadingLogs: List<BookReadingLogEntity> = emptyList(),
    /** 글귀에 달아 둔 메모. 루틴 메모와 같은 자리이되 붙는 곳이 다릅니다. */
    val contentMemos: List<ContentMemoEntity> = emptyList(),
    /** 날짜별 걸음 수. Health Connect에서 받아 적은 하루치입니다. */
    val stepCounts: List<StepCountEntity> = emptyList(),
    /** 기록한 걷기. 다 걸은 것만 담습니다 — 걷는 중인 길은 아직 기록이 아닙니다. */
    val walks: List<WalkEntity> = emptyList(),
    /** 목표에 들인 시간. 재는 중인 타이머는 담지 않습니다 — 남기기를 눌러야 기록입니다. */
    val goalTimeLogs: List<GoalTimeLogEntity> = emptyList(),
    /** 기록끼리 이은 줄. 방향이 없고 양쪽 기록을 syncId로 가리킵니다. */
    val recordLinks: List<RecordLinkEntity> = emptyList(),
    /** 공부 노트의 핵심 카드. 상자와 다음 볼 날을 함께 싣습니다. */
    val studyCards: List<StudyCardEntity> = emptyList(),
    /**
     * 서버가 알려 준 리비전 번호. 다음에 "이 뒤에 바뀐 것만" 달라고 할 때 씁니다.
     * 파일로 주고받을 때는 0입니다.
     */
    val serverRev: Long = 0L,
    /** 서버가 통째로 교체될 때마다 오르는 세대 번호. 세대가 바뀌면 리비전 번호는 뜻을 잃습니다. */
    val serverEpoch: Long = 0L,
    /**
     * 서버가 일부만 담아 보냈는지.
     *
     * true면 여기 없는 레코드는 "지워진 것"이 아니라 "안 바뀐 것"입니다.
     * 이때 DB를 통째로 갈아엎으면 담기지 않은 기록이 전부 사라집니다.
     */
    val partial: Boolean = false
) {
    /**
     * 담긴 기록 수. 내보내기가 "몇 개를 내보냈는지" 알릴 때 씁니다.
     *
     * 삭제 표식은 세지 않습니다. 사용자가 만든 기록이 아니라 병합용 자취입니다.
     */
    val recordCount: Int
        get() = items.size + events.size + routines.size + routineChecks.size + routineMemos.size +
            contentMemos.size + diaries.size + todos.size + books.size + growthReports.size +
            moodLogs.size + bookReadingLogs.size + stepCounts.size + walks.size + goalTimeLogs.size +
            recordLinks.size + studyCards.size
}

object AppDataJson {
    // 공부 노트의 핵심 카드(`studyCards`)가 생겼습니다(사용자가 정함, 2026-12-11). 옛 서버는 모르는 묶음을 버리고, 옛 앱은 받은
    // 카드를 버린 채 통째로 올려 서버의 카드까지 지울 수 있어 형식을 올립니다. Room은 31입니다.
    // 31은 글귀가 돌아오는 빈도(`rotation`, 2026-12-09)입니다.
    // 할 일에 반복(`repeatRule`)과 다음 회차를 만든 때(`repeatedAt`)가 생겼습니다(사용자가 정함, 2026-11-19). 옛 서버는 할 일의 모르는
    // 칸을 버리고, 옛 앱은 받은 반복을 버린 채 할 일을 고쳐 올려 서버의 것까지 한 번뿐인 할 일로 되돌리므로 형식을 올립니다. 같은 할 일
    // 판정에도 반복이 들어갑니다(같은 날 한 번뿐인 "월세"와 매달 "월세"는 다른 할 일). Room은 29입니다.
    // 29는 루틴의 요일·시각(2026-11-17), 28은 할 일의 사진(2026-11-15), 27은 행복한 순간·좋아하는 것과 기록끼리 이은 줄(2026-11-12),
    // 26은 목표에 들인 시간(2026-11-08), 25는 걸음 수·걷기(2026-11-07), 24는 같은 날 기분을 합쳐 지우는 옛 앱과 가르려고
    // 올렸습니다(2026-10-29).
    const val schemaVersion: Int = 32

    fun toJson(snapshot: AppDataSnapshot): JSONObject = JSONObject()
        .put("appName", "오늘의 글귀")
        .put("schemaVersion", schemaVersion)
        .put("exportedAt", formatTimestamp(System.currentTimeMillis()))
        .put("itemCount", snapshot.items.size)
        .put("eventCount", snapshot.events.size)
        .put("routineCount", snapshot.routines.size)
        .put("routineCheckCount", snapshot.routineChecks.size)
        .put("routineMemoCount", snapshot.routineMemos.size)
        .put("settings", snapshot.settings.toJson())
        .put("settingsUpdatedAt", snapshot.settingsUpdatedAt)
        .put(
            "deletions",
            JSONArray().apply {
                snapshot.deletions.forEach { deletion -> put(deletion.toJson()) }
            }
        )
        .put(
            "items",
            JSONArray().apply {
                snapshot.items.forEach { item -> put(item.toJson()) }
            }
        )
        .put(
            "exposureEvents",
            JSONArray().apply {
                snapshot.events.forEach { event -> put(event.toJson()) }
            }
        )
        .put(
            "routines",
            JSONArray().apply {
                snapshot.routines.forEach { routine -> put(routine.toJson()) }
            }
        )
        .put(
            "routineChecks",
            JSONArray().apply {
                snapshot.routineChecks.forEach { check -> put(check.toJson()) }
            }
        )
        .put(
            "routineMemos",
            JSONArray().apply {
                snapshot.routineMemos.forEach { memo -> put(memo.toJson()) }
            }
        )
        .put("diaryCount", snapshot.diaries.size)
        .put("todoCount", snapshot.todos.size)
        .put(
            "diaries",
            JSONArray().apply {
                snapshot.diaries.forEach { diary -> put(diary.toJson()) }
            }
        )
        .put(
            "todos",
            JSONArray().apply {
                snapshot.todos.forEach { todo -> put(todo.toJson()) }
            }
        )
        .put("bookCount", snapshot.books.size)
        .put(
            "books",
            JSONArray().apply {
                snapshot.books.forEach { book -> put(book.toJson()) }
            }
        )
        .put("growthReportCount", snapshot.growthReports.size)
        .put(
            "growthReports",
            JSONArray().apply {
                snapshot.growthReports.forEach { report -> put(report.toJson()) }
            }
        )
        .put("moodLogCount", snapshot.moodLogs.size)
        .put(
            "moodLogs",
            JSONArray().apply {
                snapshot.moodLogs.forEach { log -> put(log.toJson()) }
            }
        )
        .put("bookReadingLogCount", snapshot.bookReadingLogs.size)
        .put(
            "bookReadingLogs",
            JSONArray().apply {
                snapshot.bookReadingLogs.forEach { log -> put(log.toJson()) }
            }
        )
        .put("contentMemoCount", snapshot.contentMemos.size)
        .put(
            "contentMemos",
            JSONArray().apply {
                snapshot.contentMemos.forEach { memo -> put(memo.toJson()) }
            }
        )
        .put("stepCountCount", snapshot.stepCounts.size)
        .put(
            "stepCounts",
            JSONArray().apply {
                snapshot.stepCounts.forEach { count -> put(count.toJson()) }
            }
        )
        .put("walkCount", snapshot.walks.size)
        .put(
            "walks",
            JSONArray().apply {
                snapshot.walks.forEach { walk -> put(walk.toJson()) }
            }
        )
        .put("goalTimeLogCount", snapshot.goalTimeLogs.size)
        .put(
            "goalTimeLogs",
            JSONArray().apply {
                snapshot.goalTimeLogs.forEach { log -> put(log.toJson()) }
            }
        )
        .put("recordLinkCount", snapshot.recordLinks.size)
        .put(
            "recordLinks",
            JSONArray().apply {
                snapshot.recordLinks.forEach { link -> put(link.toJson()) }
            }
        )
        .put("studyCardCount", snapshot.studyCards.size)
        .put(
            "studyCards",
            JSONArray().apply {
                snapshot.studyCards.forEach { card -> put(card.toJson()) }
            }
        )

    fun fromJsonText(jsonText: String): AppDataSnapshot {
        val payload = JSONObject(jsonText)
        val settings = payload.optJSONObject("settings").toReminderSettings()
            .let { it.copy(intervalMinutes = it.effectiveIntervalMinutes) }
        return AppDataSnapshot(
            items = payload.optJSONArray("items").toContentItems(),
            events = payload.optJSONArray("exposureEvents").toExposureEvents(),
            routines = payload.optJSONArray("routines").toRoutines(),
            routineChecks = payload.optJSONArray("routineChecks").toRoutineChecks(),
            routineMemos = payload.optJSONArray("routineMemos").toRoutineMemos(),
            contentMemos = payload.optJSONArray("contentMemos").toContentMemos(),
            settings = settings,
            settingsUpdatedAt = payload.optLong("settingsUpdatedAt", 0L),
            deletions = payload.optJSONArray("deletions").toDeletions(),
            diaries = payload.optJSONArray("diaries").toDiaries(),
            todos = payload.optJSONArray("todos").toTodos(),
            books = payload.optJSONArray("books").toBooks(),
            growthReports = payload.optJSONArray("growthReports").toGrowthReports(),
            moodLogs = payload.optJSONArray("moodLogs").toMoodLogs(),
            bookReadingLogs = payload.optJSONArray("bookReadingLogs").toBookReadingLogs(),
            stepCounts = payload.optJSONArray("stepCounts").toStepCounts(),
            walks = payload.optJSONArray("walks").toWalks(),
            goalTimeLogs = payload.optJSONArray("goalTimeLogs").toGoalTimeLogs(),
            recordLinks = payload.optJSONArray("recordLinks").toRecordLinks(),
            studyCards = payload.optJSONArray("studyCards").toStudyCards(),
            serverRev = payload.optLong("rev", 0L),
            serverEpoch = payload.optLong("epoch", 0L),
            partial = payload.optBoolean("partial", false)
        )
    }

    private fun BookEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("title", title)
        .put("author", author)
        .put("totalPages", totalPages)
        .put("currentPage", currentPage)
        .put("status", status)
        .put("note", note)
        .put("review", review)
        // 없으면 JSONObject.NULL로 보냅니다. 0으로 보내면 1970년에 읽기 시작한 책이 됩니다.
        .put("startedAt", startedAt ?: JSONObject.NULL)
        .put("finishedAt", finishedAt ?: JSONObject.NULL)
        .put("createdAt", createdAt)

    private fun JSONArray?.toBooks(): List<BookEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val book = optJSONObject(index) ?: continue
                val title = book.optString("title").trim()
                // 제목이 없으면 목록에서 무엇인지 알 수 없어 놓을 자리가 없다.
                if (title.isBlank()) continue

                add(
                    BookEntity(
                        id = book.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(book.optString("syncId")),
                        updatedAt = book.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: book.optLong("createdAt", 0L),
                        title = title,
                        author = book.optString("author"),
                        totalPages = book.optInt("totalPages", 0).coerceAtLeast(0),
                        currentPage = book.optInt("currentPage", 0).coerceAtLeast(0),
                        // 모르는 상태가 와도 그대로 둡니다. 지우면 다음 업로드에서 서버 값까지 사라집니다.
                        status = book.optString("status").trim().ifBlank { BookStatus.READING.name },
                        note = book.optString("note"),
                        review = book.optString("review"),
                        startedAt = book.optNullableLong("startedAt"),
                        finishedAt = book.optNullableLong("finishedAt"),
                        createdAt = book.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun GrowthReportEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("period", period)
        .put("periodStart", periodStart)
        .put("periodEnd", periodEnd)
        .put("model", model)
        .put("strengths", JSONArray(strengths))
        .put("improvements", JSONArray(improvements))
        .put("suggestedQuote", suggestedQuote)
        .put("suggestedQuoteAuthor", suggestedQuoteAuthor)
        .put("suggestedRoutines", JSONArray(suggestedRoutines))
        .put("guide", guide)
        .put("createdAt", createdAt)
        .put("createdAtText", formatTimestamp(createdAt))

    private fun BookReadingLogEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("bookId", bookId)
        .put("bookSyncId", bookSyncId)
        .put("bookTitle", bookTitle)
        .put("readDate", readDate)
        .put("startPage", startPage)
        .put("endPage", endPage)
        .put("createdAt", createdAt)

    private fun JSONArray?.toBookReadingLogs(): List<BookReadingLogEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val log = optJSONObject(index) ?: continue
                val readDate = log.optString("readDate")
                // 어느 날 읽은 것인지 모르면 걸음에도 그래프에도 놓을 수 없습니다.
                if (readDate.isBlank()) continue
                add(
                    BookReadingLogEntity(
                        id = log.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(log.optString("syncId")),
                        updatedAt = log.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: log.optLong("createdAt", 0L),
                        bookId = log.optLong("bookId", 0L),
                        bookSyncId = log.optString("bookSyncId"),
                        bookTitle = log.optString("bookTitle"),
                        readDate = readDate,
                        startPage = log.optInt("startPage", 0),
                        endPage = log.optInt("endPage", 0),
                        createdAt = log.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun StepCountEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("date", date)
        .put("steps", steps)
        .put("createdAt", createdAt)

    private fun JSONArray?.toStepCounts(): List<StepCountEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val count = optJSONObject(index) ?: continue
                val date = count.optString("date")
                // 어느 날인지 모르면 걸은 날로도 그래프로도 놓을 수 없습니다.
                if (date.isBlank()) continue
                add(
                    StepCountEntity(
                        id = count.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(count.optString("syncId")),
                        updatedAt = count.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: count.optLong("createdAt", 0L),
                        date = date,
                        steps = count.optInt("steps", 0).coerceAtLeast(0),
                        createdAt = count.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun WalkEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("startedAt", startedAt)
        .put("endedAt", endedAt)
        .put("distanceMeters", distanceMeters)
        .put("steps", steps)
        .put("path", path)
        .put("createdAt", createdAt)

    private fun JSONArray?.toWalks(): List<WalkEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val walk = optJSONObject(index) ?: continue
                val startedAt = walk.optLong("startedAt", 0L)
                val endedAt = walk.optLong("endedAt", 0L)
                // 언제 걸었는지 모르거나 아직 걷는 중인 것은 받지 않습니다. 끝나지 않은 걷기가 다른 기기에서 와서
                // 이 기기의 "걷는 중"으로 보이면 끝낼 길이 없습니다.
                if (startedAt <= 0L || endedAt < startedAt) continue
                add(
                    WalkEntity(
                        id = walk.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(walk.optString("syncId")),
                        updatedAt = walk.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: walk.optLong("createdAt", 0L),
                        startedAt = startedAt,
                        endedAt = endedAt,
                        distanceMeters = walk.optInt("distanceMeters", 0).coerceAtLeast(0),
                        steps = walk.optInt("steps", 0).coerceAtLeast(0),
                        path = walk.optString("path"),
                        createdAt = walk.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun GoalTimeLogEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("goalSyncId", goalSyncId)
        .put("minutes", minutes)
        .put("note", note)
        .put("loggedAt", loggedAt)
        .put("createdAt", createdAt)

    private fun JSONArray?.toGoalTimeLogs(): List<GoalTimeLogEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val log = optJSONObject(index) ?: continue
                val goalSyncId = log.optString("goalSyncId").trim()
                val minutes = log.optInt("minutes", 0)
                // 어느 목표의 것인지 모르거나 들인 시간이 없으면 쌓을 곳도 셀 것도 없습니다.
                if (goalSyncId.isBlank() || minutes !in 1..GoalTime.MAX_MINUTES) continue
                val createdAt = log.optLong("createdAt", System.currentTimeMillis())
                add(
                    GoalTimeLogEntity(
                        id = log.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(log.optString("syncId")),
                        updatedAt = log.optLong("updatedAt", 0L).takeIf { it > 0L } ?: createdAt,
                        goalSyncId = goalSyncId,
                        minutes = minutes,
                        note = log.optString("note"),
                        loggedAt = log.optLong("loggedAt", 0L).takeIf { it > 0L } ?: createdAt,
                        createdAt = createdAt
                    )
                )
            }
        }
    }

    private fun RecordLinkEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("fromKind", fromKind)
        .put("fromSyncId", fromSyncId)
        .put("toKind", toKind)
        .put("toSyncId", toSyncId)
        .put("createdAt", createdAt)

    private fun JSONArray?.toRecordLinks(): List<RecordLinkEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val link = optJSONObject(index) ?: continue
                val fromKind = RecordKind.fromNameOrNull(link.optString("fromKind")) ?: continue
                val toKind = RecordKind.fromNameOrNull(link.optString("toKind")) ?: continue
                val fromSyncId = link.optString("fromSyncId").trim()
                val toSyncId = link.optString("toSyncId").trim()
                // 어느 기록인지 모르는 끝이 있거나 제 자신을 이은 줄은 보여 줄 것이 없습니다(서버 `normalizeRecordLink`와 같게).
                if (fromSyncId.isBlank() || toSyncId.isBlank()) continue
                if (fromKind == toKind && fromSyncId == toSyncId) continue
                val createdAt = link.optLong("createdAt", System.currentTimeMillis())
                add(
                    RecordLinkEntity(
                        id = link.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(link.optString("syncId")),
                        updatedAt = link.optLong("updatedAt", 0L).takeIf { it > 0L } ?: createdAt,
                        fromKind = fromKind.name,
                        fromSyncId = fromSyncId,
                        toKind = toKind.name,
                        toSyncId = toSyncId,
                        createdAt = createdAt
                    )
                )
            }
        }
    }

    private fun StudyCardEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("noteSyncId", noteSyncId)
        .put("question", question)
        .put("answer", answer)
        .put("box", box)
        .put("dueDate", dueDate)
        .put("reviewCount", reviewCount)
        .put("lastReviewedAt", lastReviewedAt)
        .put("createdAt", createdAt)

    private fun JSONArray?.toStudyCards(): List<StudyCardEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val card = optJSONObject(index) ?: continue
                val noteSyncId = card.optString("noteSyncId").trim()
                val question = card.optString("question").trim().take(StudyCards.QUESTION_LIMIT)
                // 어느 노트의 것인지 모르거나 물음이 없는 카드는 보여 줄 것이 없습니다(서버 `normalizeStudyCard`와 같게).
                if (noteSyncId.isBlank() || question.isBlank()) continue
                val dueDate = card.optString("dueDate").trim()
                    .takeIf { runCatching { java.time.LocalDate.parse(it) }.isSuccess }
                    .orEmpty()
                val createdAt = card.optLong("createdAt", System.currentTimeMillis())
                add(
                    StudyCardEntity(
                        id = card.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(card.optString("syncId")),
                        updatedAt = card.optLong("updatedAt", 0L).takeIf { it > 0L } ?: createdAt,
                        noteSyncId = noteSyncId,
                        question = question,
                        answer = card.optString("answer").take(StudyCards.ANSWER_LIMIT),
                        box = card.optInt("box", 0).coerceIn(0, StudyCards.MAX_BOX),
                        dueDate = dueDate,
                        reviewCount = card.optInt("reviewCount", 0).coerceAtLeast(0),
                        lastReviewedAt = card.optLong("lastReviewedAt", 0L).coerceAtLeast(0L),
                        createdAt = createdAt
                    )
                )
            }
        }
    }

    private fun MoodLogEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("entryDate", entryDate)
        .put("mood", mood)
        .put("createdAt", createdAt)

    private fun JSONArray?.toMoodLogs(): List<MoodLogEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val log = optJSONObject(index) ?: continue
                val entryDate = log.optString("entryDate")
                val mood = log.optString("mood")
                // 날짜나 기분이 없으면 어느 날의 무엇인지 알 수 없어 그래프에 놓을 수 없습니다.
                if (entryDate.isBlank() || mood.isBlank()) continue
                add(
                    MoodLogEntity(
                        id = log.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(log.optString("syncId")),
                        updatedAt = log.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: log.optLong("createdAt", 0L),
                        entryDate = entryDate,
                        mood = mood,
                        createdAt = log.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun JSONArray?.toGrowthReports(): List<GrowthReportEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val report = optJSONObject(index) ?: continue
                val restored = GrowthReportEntity(
                    id = report.optLong("id", 0L),
                    syncId = SyncIdentity.orNew(report.optString("syncId")),
                    updatedAt = report.optLong("updatedAt", 0L)
                        .takeIf { it > 0L }
                        ?: report.optLong("createdAt", 0L),
                    period = ReportPeriod.of(report.optString("period")).name,
                    periodStart = report.optString("periodStart"),
                    periodEnd = report.optString("periodEnd"),
                    model = report.optString("model"),
                    strengths = report.optJSONArray("strengths").toStringList(),
                    improvements = report.optJSONArray("improvements").toStringList(),
                    suggestedQuote = report.optString("suggestedQuote"),
                    suggestedQuoteAuthor = report.optString("suggestedQuoteAuthor"),
                    suggestedRoutines = report.optJSONArray("suggestedRoutines").toStringList(),
                    guide = report.optString("guide"),
                    createdAt = report.optLong("createdAt", System.currentTimeMillis())
                )
                // 알맹이가 하나도 없으면 화면에 놓아도 빈 카드만 보입니다.
                if (!restored.hasContent) continue
                add(restored)
            }
        }
    }

    private fun DiaryEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("entryDate", entryDate)
        .put("title", title)
        .put("body", body)
        .put("weather", weather)
        .put("mood", mood)
        .put("kind", kind)
        .put("answers", JSONArray(answers))
        .put("imageUris", JSONArray(imageUris))
        .put("videoUris", JSONArray(videoUris))
        .put("audioUris", JSONArray(audioUris))
        .put("createdAt", createdAt)

    private fun JSONArray?.toDiaries(): List<DiaryEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val diary = optJSONObject(index) ?: continue
                val entryDate = diary.optString("entryDate").trim()
                // 날짜가 없으면 어느 날 일기인지 알 수 없어 화면에 놓을 자리가 없다.
                if (entryDate.isBlank()) continue

                add(
                    DiaryEntity(
                        id = diary.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(diary.optString("syncId")),
                        updatedAt = diary.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: diary.optLong("createdAt", 0L),
                        entryDate = entryDate,
                        title = diary.optString("title"),
                        body = diary.optString("body"),
                        // 모르는 값이어도 그대로 둡니다. 여기서 지우면 다음 업로드 때 서버에서도 사라집니다.
                        weather = diary.optString("weather").trim(),
                        mood = diary.optString("mood").trim(),
                        // 옛 기기가 보낸 일기에는 종류가 없습니다. 물음 없이 쓴 일기로 봅니다.
                        kind = diary.optString("kind").trim().ifBlank { DiaryKind.FREE.name },
                        answers = diary.optJSONArray("answers").toAnswerList(),
                        imageUris = diary.optJSONArray("imageUris").toStringList(),
                        videoUris = diary.optJSONArray("videoUris").toStringList(),
                        audioUris = diary.optJSONArray("audioUris").toStringList(),
                        createdAt = diary.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun TodoEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("title", title)
        .put("note", note)
        .put("dueDate", dueDate)
        .put("remindAt", remindAt)
        .put("doneAt", doneAt)
        .put("createdAt", createdAt)
        .put("imageUris", JSONArray(imageUris))
        .put("repeatRule", repeatRule)
        .put("repeatedAt", repeatedAt)

    private fun JSONArray?.toTodos(): List<TodoEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val todo = optJSONObject(index) ?: continue
                val title = todo.optString("title").trim()
                // 마감일은 없어도 됩니다("언젠가" 할 일). 여기서 버리면 기기에서 만든 것이
                // 첫 동기화에 조용히 사라집니다.
                val dueDate = todo.optString("dueDate").trim()
                if (title.isBlank()) continue

                add(
                    TodoEntity(
                        id = todo.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(todo.optString("syncId")),
                        updatedAt = todo.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: todo.optLong("createdAt", 0L),
                        title = title,
                        note = todo.optString("note"),
                        dueDate = dueDate,
                        remindAt = todo.optNullableLong("remindAt"),
                        doneAt = todo.optNullableLong("doneAt"),
                        createdAt = todo.optLong("createdAt", System.currentTimeMillis()),
                        // 옛 파일·옛 서버의 할 일에는 사진 칸이 없습니다. 빈 목록으로 읽습니다.
                        imageUris = todo.optJSONArray("imageUris").toStringList(),
                        // 반복(사용자가 정함, 2026-11-19). 옛 파일에는 없고, 읽을 수 없는 꼴은 반복하지 않는 것으로 봅니다.
                        repeatRule = TodoRepeats.normalize(todo.optString("repeatRule")),
                        repeatedAt = todo.optNullableLong("repeatedAt")
                    )
                )
            }
        }
    }

    private fun DeletionEntity.toJson(): JSONObject = JSONObject()
        .put("syncId", syncId)
        .put("entityType", entityType.name)
        .put("deletedAt", deletedAt)
        .put("deletedAtText", formatTimestamp(deletedAt))

    private fun JSONArray?.toDeletions(): List<DeletionEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val deletion = optJSONObject(index) ?: continue
                val syncId = deletion.optString("syncId").trim()
                val entityType = SyncEntityType.fromNameOrNull(deletion.optString("entityType"))
                if (syncId.isBlank() || entityType == null) continue

                add(
                    DeletionEntity(
                        syncId = syncId,
                        entityType = entityType,
                        deletedAt = deletion.optLong("deletedAt", 0L)
                    )
                )
            }
        }
    }

    private fun ReminderSettings.toJson(): JSONObject = JSONObject()
        .put("remindersEnabled", remindersEnabled)
        .put("intervalMinutes", intervalMinutes)
        .put("preferredHour", preferredHour)
        .put("preferredMinute", preferredMinute)
        .put("repeatEndHour", repeatEndHour)
        .put("repeatEndMinute", repeatEndMinute)
        .put("categoryFilter", categoryFilter)
        .put("showOnLaunch", showOnLaunch)
        .put("lockScreenVisible", lockScreenVisible)
        .put("notificationSoundEnabled", notificationSoundEnabled)
        .put("dailySummaryEnabled", dailySummaryEnabled)
        .put("summaryHour", summaryHour)
        .put("summaryMinute", summaryMinute)

    private fun ContentItemEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("lastSurfacedAt", lastSurfacedAt ?: JSONObject.NULL)
        .put("type", type.name)
        .put("title", title)
        .put("body", body)
        .put("author", author)
        .put("sourceUrl", sourceUrl)
        .put("thumbnailUrl", thumbnailUrl)
        .put("category", category)
        .put("tags", JSONArray(tags))
        .put("imageUris", JSONArray(imageUris))
        .put("videoUris", JSONArray(videoUris))
        .put("bookSyncId", bookSyncId)
        .put("bookPage", bookPage)
        .put("linkedRoutineSyncIds", JSONArray(linkedRoutineSyncIds))
        .put("createdAt", createdAt)
        .put("createdAtText", formatTimestamp(createdAt))
        .put("lastShownAt", lastShownAt ?: JSONObject.NULL)
        .put("lastShownAtText", lastShownAt?.let(::formatTimestamp) ?: JSONObject.NULL)
        .put("showCount", showCount)
        .put("isFavorite", isFavorite)
        .put("rotation", rotation.name)

    private fun ExposureEventEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("contentItemId", contentItemId)
        .put("contentItemSyncId", contentItemSyncId)
        .put("contentTitle", contentTitle)
        .put("contentType", contentType.name)
        .put("eventType", eventType.name)
        .put("trigger", trigger.name)
        .put("occurredAt", occurredAt)
        .put("occurredAtText", formatTimestamp(occurredAt))

    private fun RoutineEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("title", title)
        .put("note", note)
        .put("category", category)
        .put("orderIndex", orderIndex)
        .put("sourceContentSyncId", sourceContentSyncId)
        .put("reminderEnabled", reminderEnabled)
        .put("createdAt", createdAt)
        .put("createdAtText", formatTimestamp(createdAt))
        // 요일은 ISO 번호(월=1 … 일=7), 시각은 `HH:mm`(상시는 빈 글자). 서버·웹이 같은 꼴을 읽습니다.
        .put("weekdays", JSONArray(RoutineSchedule.isoDaysOf(weekdays)))
        .put("time", RoutineSchedule.clockText(timeOfDay))

    private fun RoutineCheckEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("routineId", routineId)
        .put("routineSyncId", routineSyncId)
        .put("routineTitle", routineTitle)
        .put("checkedAt", checkedAt)
        .put("checkedAtText", formatTimestamp(checkedAt))

    private fun RoutineMemoEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("routineId", routineId)
        .put("routineSyncId", routineSyncId)
        .put("routineTitle", routineTitle)
        .put("body", body)
        .put("createdAt", createdAt)
        .put("createdAtText", formatTimestamp(createdAt))

    private fun ContentMemoEntity.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("syncId", syncId)
        .put("updatedAt", updatedAt)
        .put("contentItemId", contentItemId)
        .put("contentItemSyncId", contentItemSyncId)
        .put("contentTitle", contentTitle)
        .put("body", body)
        .put("createdAt", createdAt)
        .put("createdAtText", formatTimestamp(createdAt))

    private fun JSONObject?.toReminderSettings(): ReminderSettings {
        if (this == null) return ReminderSettings()
        return ReminderSettings(
            remindersEnabled = optBoolean("remindersEnabled", true),
            intervalMinutes = optInt("intervalMinutes", ReminderSettings.MIN_INTERVAL_MINUTES),
            preferredHour = optInt("preferredHour", 9),
            preferredMinute = optInt("preferredMinute", 0),
            repeatEndHour = optInt("repeatEndHour", 22),
            repeatEndMinute = optInt("repeatEndMinute", 0),
            categoryFilter = optString("categoryFilter"),
            showOnLaunch = optBoolean("showOnLaunch", true),
            lockScreenVisible = optBoolean("lockScreenVisible", true),
            notificationSoundEnabled = optBoolean("notificationSoundEnabled", true),
            dailySummaryEnabled = optBoolean("dailySummaryEnabled", true),
            summaryHour = optInt("summaryHour", 21),
            summaryMinute = optInt("summaryMinute", 0)
        )
    }

    private fun JSONArray?.toContentItems(): List<ContentItemEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val item = optJSONObject(index) ?: continue
                add(
                    ContentItemEntity(
                        id = item.optLong("id", 0L),
                        // 구버전 파일이나 구버전 서버가 준 레코드는 syncId가 없어 새로 부여한다.
                        syncId = SyncIdentity.orNew(item.optString("syncId")),
                        updatedAt = item.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: item.optLong("createdAt", 0L),
                        lastSurfacedAt = item.optNullableLong("lastSurfacedAt"),
                        type = item.optString("type").toEnumOrDefault(ContentType.QUOTE),
                        title = item.optString("title"),
                        body = item.optString("body"),
                        author = item.optString("author"),
                        sourceUrl = item.optString("sourceUrl"),
                        thumbnailUrl = item.optString("thumbnailUrl"),
                        category = item.optString("category"),
                        tags = item.optJSONArray("tags").toStringList(),
                        imageUris = item.optJSONArray("imageUris").toStringList(),
                        videoUris = item.optJSONArray("videoUris").toStringList(),
                        bookSyncId = item.optString("bookSyncId").trim(),
                        bookPage = item.optInt("bookPage", 0).coerceAtLeast(0),
                        // 22까지의 파일에는 없는 칸입니다. 없으면 이어 둔 루틴이 없는 것입니다.
                        linkedRoutineSyncIds = item.optJSONArray("linkedRoutineSyncIds").toStringList()
                            .map(String::trim).filter(String::isNotBlank).distinct(),
                        createdAt = item.optLong("createdAt", System.currentTimeMillis()),
                        lastShownAt = item.optNullableLong("lastShownAt"),
                        showCount = item.optInt("showCount", 0),
                        isFavorite = item.optBoolean("isFavorite", false),
                        // 30까지의 파일에는 없는 칸입니다. 없으면 보통입니다.
                        rotation = QuoteRotation.fromCode(item.optString("rotation"))
                    )
                )
            }
        }
    }

    private fun JSONArray?.toExposureEvents(): List<ExposureEventEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val event = optJSONObject(index) ?: continue
                add(
                    ExposureEventEntity(
                        id = event.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(event.optString("syncId")),
                        contentItemId = event.optLong("contentItemId", 0L),
                        contentItemSyncId = event.optString("contentItemSyncId").trim(),
                        contentTitle = event.optString("contentTitle"),
                        contentType = event.optString("contentType").toEnumOrDefault(ContentType.QUOTE),
                        eventType = event.optString("eventType").toEnumOrDefault(ExposureEventType.SHOWN),
                        trigger = event.optString("trigger").toEnumOrDefault(ExposureTrigger.MANUAL_REFRESH),
                        occurredAt = event.optLong("occurredAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun JSONArray?.toRoutines(): List<RoutineEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val routine = optJSONObject(index) ?: continue
                add(
                    RoutineEntity(
                        id = routine.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(routine.optString("syncId")),
                        updatedAt = routine.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: routine.optLong("createdAt", 0L),
                        title = routine.optString("title"),
                        note = routine.optString("note"),
                        category = routine.optString("category"),
                        // 순서를 모르던 시절의 백업에는 없다. 0으로 두면 만든 순서대로 줄을 선다.
                        orderIndex = routine.optInt("orderIndex", 0).coerceAtLeast(0),
                        // 글귀에서 뽑기 전의 백업에는 없다. 없으면 직접 만든 루틴으로 본다.
                        sourceContentSyncId = routine.optString("sourceContentSyncId").trim(),
                        reminderEnabled = routine.optBoolean("reminderEnabled", true),
                        createdAt = routine.optLong("createdAt", System.currentTimeMillis()),
                        // 옛 파일·옛 서버의 루틴에는 요일·시각이 없습니다. 매일·상시로 읽습니다.
                        weekdays = RoutineSchedule.normalized(routine.optJSONArray("weekdays").toIsoDayMask()),
                        timeOfDay = if (routine.isNull("time")) null else RoutineSchedule.parseClock(routine.optString("time"))
                    )
                )
            }
        }
    }

    private fun JSONArray?.toRoutineChecks(): List<RoutineCheckEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val check = optJSONObject(index) ?: continue
                add(
                    RoutineCheckEntity(
                        id = check.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(check.optString("syncId")),
                        routineId = check.optLong("routineId", 0L),
                        routineSyncId = check.optString("routineSyncId").trim(),
                        routineTitle = check.optString("routineTitle"),
                        checkedAt = check.optLong("checkedAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun JSONArray?.toRoutineMemos(): List<RoutineMemoEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val memo = optJSONObject(index) ?: continue
                val routineId = memo.optLong("routineId", 0L)
                val routineSyncId = memo.optString("routineSyncId").trim()
                val body = memo.optString("body").trim()
                // 어느 쪽으로도 루틴을 가리키지 못하는 메모는 화면에 붙을 곳이 없다.
                if ((routineId <= 0L && routineSyncId.isBlank()) || body.isBlank()) continue

                add(
                    RoutineMemoEntity(
                        id = memo.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(memo.optString("syncId")),
                        updatedAt = memo.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: memo.optLong("createdAt", 0L),
                        routineId = routineId,
                        routineSyncId = routineSyncId,
                        routineTitle = memo.optString("routineTitle"),
                        body = body,
                        createdAt = memo.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun JSONArray?.toContentMemos(): List<ContentMemoEntity> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val memo = optJSONObject(index) ?: continue
                val contentItemId = memo.optLong("contentItemId", 0L)
                val contentItemSyncId = memo.optString("contentItemSyncId").trim()
                val body = memo.optString("body").trim()
                // 어느 쪽으로도 글귀를 가리키지 못하는 메모는 화면에 붙을 곳이 없다.
                if ((contentItemId <= 0L && contentItemSyncId.isBlank()) || body.isBlank()) continue

                add(
                    ContentMemoEntity(
                        id = memo.optLong("id", 0L),
                        syncId = SyncIdentity.orNew(memo.optString("syncId")),
                        updatedAt = memo.optLong("updatedAt", 0L)
                            .takeIf { it > 0L }
                            ?: memo.optLong("createdAt", 0L),
                        contentItemId = contentItemId,
                        contentItemSyncId = contentItemSyncId,
                        contentTitle = memo.optString("contentTitle"),
                        body = body,
                        createdAt = memo.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val value = optString(index)
                if (value.isNotBlank()) {
                    add(value)
                }
            }
        }
    }

    /**
     * 일기 물음의 답. [toStringList]와 달리 빈칸을 버리지 않습니다.
     *
     * 답은 물음과 자리를 맞춰 놓은 목록이라, 빈칸을 버리면 뒤의 답이 다른 물음의 답이 됩니다.
     * 뒤쪽 빈칸만 [DiaryAnswers.normalize]와 같은 규칙으로 떼어 냅니다.
     */
    private fun JSONArray?.toAnswerList(): List<String> {
        if (this == null) return emptyList()
        val values = buildList {
            for (index in 0 until length()) {
                add(optString(index))
            }
        }
        return DiaryAnswers.normalize(values)
    }

    /** 요일 번호 목록을 비트로. 없거나 고른 것이 없으면 0입니다 — 읽는 쪽이 매일로 봅니다([RoutineSchedule.normalized]). */
    private fun JSONArray?.toIsoDayMask(): Int {
        if (this == null) return 0
        return RoutineSchedule.maskOf((0 until length()).map { optInt(it, 0) })
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        return if (isNull(key)) null else optLong(key)
    }

    private inline fun <reified T : Enum<T>> String.toEnumOrDefault(default: T): T {
        return runCatching { enumValueOf<T>(this) }.getOrDefault(default)
    }

    private fun formatTimestamp(timestamp: Long): String {
        return Instant.ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }
}
