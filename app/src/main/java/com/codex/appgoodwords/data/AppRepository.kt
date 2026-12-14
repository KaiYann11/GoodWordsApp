package com.codex.appgoodwords.data

import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

/** 공유해 온 것을 담고 나서 사용자에게 뭐라고 알릴지. */
data class SharedSaveResult(
    val title: String,
    /** 같은 주소가 이미 있어서 담지 않았으면 true. */
    val alreadyKept: Boolean,
    val syncId: String = ""
)

class AppRepository(
    private val database: AppDatabase,
    private val contentItemDao: ContentItemDao,
    private val exposureEventDao: ExposureEventDao,
    private val routineDao: RoutineDao,
    private val routineCheckDao: RoutineCheckDao,
    private val routineMemoDao: RoutineMemoDao,
    private val contentMemoDao: ContentMemoDao,
    private val linkMetadataFetcher: LinkMetadataFetcher,
    private val deletionDao: DeletionDao? = null,
    private val diaryDao: DiaryDao? = null,
    private val todoDao: TodoDao? = null,
    private val bookDao: BookDao? = null,
    private val growthReportDao: GrowthReportDao? = null,
    private val moodLogDao: MoodLogDao? = null,
    private val bookReadingLogDao: BookReadingLogDao? = null,
    private val goalTimeLogDao: GoalTimeLogDao? = null,
    private val recordLinkDao: RecordLinkDao? = null,
    private val studyCardDao: StudyCardDao? = null
) {
    /** 삭제 표식을 남긴다. 표식이 없으면 다른 기기에서 지운 항목이 되살아난다. */
    private suspend fun recordDeletion(syncId: String, entityType: SyncEntityType) {
        if (syncId.isBlank()) return
        deletionDao?.insert(
            DeletionEntity(
                syncId = syncId,
                entityType = entityType,
                deletedAt = System.currentTimeMillis()
            )
        )
    }

    fun observeAllContent(): Flow<List<ContentItemEntity>> = contentItemDao.observeAll()

    fun observeVideos(): Flow<List<ContentItemEntity>> = contentItemDao.observeByType(ContentType.VIDEO)

    fun observeExposureEvents(): Flow<List<ExposureEventEntity>> = exposureEventDao.observeAll()

    fun observeRoutines(): Flow<List<RoutineEntity>> = routineDao.observeAll()

    fun observeRoutineChecks(): Flow<List<RoutineCheckEntity>> = routineCheckDao.observeAll()

    fun observeRoutineMemos(): Flow<List<RoutineMemoEntity>> = routineMemoDao.observeAll()

    fun observeContentMemos(): Flow<List<ContentMemoEntity>> = contentMemoDao.observeAll()

    fun observeRoutineCheckCounts(start: Long, end: Long): Flow<List<RoutineCheckCount>> {
        return routineCheckDao.observeCountsBetween(start, end)
    }

    suspend fun saveContent(draft: ContentDraft) { saveContentRecord(draft) }

    private suspend fun saveContentRecord(draft: ContentDraft): Long {
        val existing = if (draft.id != 0L) contentItemDao.getById(draft.id) else null
        return contentItemDao.insert(
            ContentItemEntity(
                id = if (draft.id == 0L) 0 else draft.id,
                // 수정해도 syncId는 유지해야 다른 기기에서 같은 항목으로 인식된다.
                syncId = existing?.syncId ?: SyncIdentity.newId(),
                updatedAt = System.currentTimeMillis(),
                type = draft.type,
                title = draft.title.trim(),
                body = draft.body.trim(),
                author = draft.author.trim(),
                sourceUrl = draft.sourceUrl.trim(),
                thumbnailUrl = draft.thumbnailUrl.trim(),
                category = draft.category.trim(),
                tags = draft.tags.map(String::trim).filter(String::isNotBlank),
                imageUris = draft.imageUris.distinct(),
                videoUris = draft.videoUris.distinct(),
                // 편집 칸에 없는 것은 있던 그대로 둡니다. 예전에는 고칠 때마다 책에서 뽑은 글귀의 책·쪽이 지워졌습니다.
                bookSyncId = existing?.bookSyncId.orEmpty(),
                bookPage = existing?.bookPage ?: 0,
                linkedRoutineSyncIds = existing?.linkedRoutineSyncIds.orEmpty(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                lastShownAt = existing?.lastShownAt,
                lastSurfacedAt = existing?.lastSurfacedAt,
                showCount = existing?.showCount ?: 0,
                isFavorite = draft.isFavorite,
                // 고치기 칸에 없는 것이라 있던 그대로 둡니다. 빠지면 고칠 때마다 "그만 보기"가 풀립니다.
                rotation = existing?.rotation ?: QuoteRotation.NORMAL
            )
        )
    }

    /**
     * 이상향·목표·롤모델을 적거나 고칩니다.
     *
     * 고칠 때는 제목과 글만 바꿉니다. 되새긴 기록(덧메모)·이어 둔 루틴·홈에 두기는 그대로입니다 — 편집 칸에 없는
     * 것을 비우면 쌓아 온 것이 사라집니다.
     *
     * @return 저장한 기록의 id.
     */
    suspend fun saveGoal(id: Long, type: ContentType, title: String, body: String): Long {
        require(type.isGoal) { "목표 탭의 종류가 아닙니다." }
        val trimmed = title.trim()
        require(trimmed.isNotBlank()) {
            when (type) {
                ContentType.VISION -> "되고 싶은 모습을 한 줄로 적어 주세요."
                ContentType.ROLE_MODEL -> "닮고 싶은 사람의 이름을 적어 주세요."
                else -> "목표를 적어 주세요."
            }
        }
        val now = System.currentTimeMillis()
        val existing = if (id != 0L) contentItemDao.getById(id) else null
        if (existing != null) {
            check(existing.type.isGoal) { "목표 탭의 기록이 아닙니다." }
            contentItemDao.insert(existing.copy(title = trimmed, body = body.trim(), updatedAt = maxOf(now, existing.updatedAt + 1)))
            return existing.id
        }
        return contentItemDao.insert(
            ContentItemEntity(type = type, title = trimmed, body = body.trim(), createdAt = now, updatedAt = now)
        )
    }

    fun observeGoalTimeLogs(): Flow<List<GoalTimeLogEntity>> =
        goalTimeLogDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /**
     * 목표에 들인 시간과 그때 한 것을 남깁니다(사용자가 정함, 2026-11-08). 목표 칸에만 남깁니다 — 이상향·롤모델은 들인
     * 시간으로 따라가는 것이 아닙니다.
     *
     * @param loggedAt 그 시간을 들인 때. 타이머로 쟀으면 잰 것을 시작한 때입니다.
     * @return 남긴 기록의 id.
     */
    suspend fun addGoalTime(goalId: Long, minutes: Int, note: String, loggedAt: Long = System.currentTimeMillis()): Long {
        val dao = goalTimeLogDao ?: error("시간을 남길 수 없습니다.")
        val goal = contentItemDao.getById(goalId) ?: error("목표를 찾을 수 없습니다.")
        require(goal.type == ContentType.GOAL) { "들인 시간은 목표에만 남깁니다." }
        require(minutes in 1..GoalTime.MAX_MINUTES) { "1분부터 24시간까지 남길 수 있습니다." }
        val now = System.currentTimeMillis()
        return dao.insert(
            GoalTimeLogEntity(
                goalSyncId = goal.syncId,
                minutes = minutes,
                note = note.trim(),
                loggedAt = loggedAt,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun deleteGoalTime(id: Long): Int {
        val dao = goalTimeLogDao ?: return 0
        val existing = dao.getById(id)
        val removed = dao.deleteById(id)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.GOAL_TIME_LOG) }
        return removed
    }

    fun observeStudyCards(): Flow<List<StudyCardEntity>> =
        studyCardDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun getStudyCards(noteId: Long): List<StudyCardEntity> {
        val note = contentItemDao.getById(noteId) ?: return emptyList()
        return studyCardDao?.getByNoteSyncId(note.syncId).orEmpty()
    }

    /**
     * 공부 노트에 핵심 카드를 담습니다(사용자가 정함, 2026-12-11). 같은 노트에 같은 물음이 이미 있으면 그 카드는 건너뜁니다 —
     * 동기화도 같은 물음을 한 장으로 합칩니다([SyncDeduplicator]).
     *
     * @return 실제로 담은 카드 수.
     */
    suspend fun addStudyCards(noteId: Long, drafts: List<StudyCardDraft>): Int {
        val dao = studyCardDao ?: error("카드를 담을 수 없습니다.")
        return database.withTransaction {
            val note = contentItemDao.getById(noteId) ?: error("공부 노트를 찾을 수 없습니다.")
            require(note.type == ContentType.CONCEPT) { "핵심 카드는 공부 노트에만 담습니다." }
            val existing = dao.getByNoteSyncId(note.syncId).map { it.question }.toMutableList()
            var added = 0
            val base = System.currentTimeMillis()
            drafts.forEach { draft ->
                val question = draft.question.trim().take(StudyCards.QUESTION_LIMIT)
                val answer = draft.answer.trim().take(StudyCards.ANSWER_LIMIT)
                if (question.isBlank() || answer.isBlank()) return@forEach
                if (existing.any { StudyCards.sameQuestion(it, question) }) return@forEach
                existing += question
                // 한꺼번에 담아도 고른 차례가 카드의 차례가 되게 1밀리초씩 띄웁니다.
                val at = base + added
                dao.insert(
                    StudyCardEntity(
                        noteSyncId = note.syncId,
                        question = question,
                        answer = answer,
                        createdAt = at,
                        updatedAt = at
                    )
                )
                added++
            }
            added
        }
    }

    /** 카드의 물음과 답을 고칩니다. 상자와 다음 볼 날은 그대로입니다 — 고쳐 썼다고 외운 것이 사라지지는 않습니다. */
    suspend fun updateStudyCard(cardId: Long, question: String, answer: String) {
        val dao = studyCardDao ?: error("카드를 고칠 수 없습니다.")
        val q = question.trim().take(StudyCards.QUESTION_LIMIT)
        val a = answer.trim().take(StudyCards.ANSWER_LIMIT)
        require(q.isNotBlank()) { "물음을 적어 주세요." }
        require(a.isNotBlank()) { "답을 적어 주세요." }
        database.withTransaction {
            val card = dao.getById(cardId) ?: error("카드를 찾을 수 없습니다.")
            val others = dao.getByNoteSyncId(card.noteSyncId).filter { it.id != cardId }
            require(others.none { StudyCards.sameQuestion(it.question, q) }) { "이 노트에 같은 물음이 이미 있습니다." }
            dao.insert(card.copy(question = q, answer = a, updatedAt = maxOf(System.currentTimeMillis(), card.updatedAt + 1L)))
        }
    }

    suspend fun deleteStudyCard(cardId: Long): Int {
        val dao = studyCardDao ?: return 0
        val existing = dao.getById(cardId)
        val removed = dao.deleteById(cardId)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.STUDY_CARD) }
        return removed
    }

    /** 알았다([knew])/헷갈렸다를 누릅니다. 다음 볼 날은 [StudyCards.review]가 정합니다. */
    suspend fun reviewStudyCard(cardId: Long, knew: Boolean, now: Long = System.currentTimeMillis()): StudyCardEntity {
        val dao = studyCardDao ?: error("카드를 찾을 수 없습니다.")
        val card = dao.getById(cardId) ?: error("카드를 찾을 수 없습니다.")
        val reviewed = StudyCards.review(card, knew, now)
        dao.insert(reviewed)
        return reviewed
    }

    fun observeRecordLinks(): Flow<List<RecordLinkEntity>> =
        recordLinkDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /**
     * 행복한 순간을 적거나 고칩니다(사용자가 정함, 2026-11-12 — 글·날짜·사진 + 좋아하는 것 칩).
     *
     * [likeSyncIds]는 이 순간과 이어 둘 좋아하는 것 **전부**입니다. 칩에서 뺀 것은 줄을 지우고(표식), 새로 고른 것은 잇습니다.
     * 좋아하는 것이 아닌 기록과 이은 줄(상세의 "잇기")은 건드리지 않습니다. 날짜는 [Happy.momentTime]으로 그날의 시각이 됩니다.
     *
     * @return 저장한 순간의 id.
     */
    suspend fun saveHappyMoment(
        id: Long,
        text: String,
        date: LocalDate,
        imageUris: List<String>,
        likeSyncIds: List<String>,
        now: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long = database.withTransaction {
        val body = text.trim()
        require(body.isNotBlank()) { "무엇이 행복했는지 적어 주세요." }
        val existing = if (id != 0L) contentItemDao.getById(id) else null
        if (existing != null) check(existing.type == ContentType.HAPPY_MOMENT) { "행복한 순간이 아닙니다." }
        val moment = (existing ?: ContentItemEntity(type = ContentType.HAPPY_MOMENT, title = "", body = "")).copy(
            title = Happy.titleOf(body),
            body = body,
            imageUris = imageUris.map(String::trim).filter(String::isNotBlank).distinct(),
            createdAt = Happy.momentTime(date, existing?.createdAt, now, zoneId),
            updatedAt = maxOf(now, (existing?.updatedAt ?: 0L) + 1)
        )
        val insertedId = contentItemDao.insert(moment)
        setLikeLinks(RecordRef.of(moment), likeSyncIds, now)
        existing?.id ?: insertedId
    }

    /**
     * 좋아하는 것을 적거나 고칩니다. 새로 적는데 이름이 같은 것이 이미 있으면(띄어쓰기·대소문자는 상관없이) 그것을 돌려줍니다 —
     * 같은 이름이 둘이면 순간에 이을 칩도, 다른 글에 나온 이름도 둘로 갈립니다.
     *
     * @return 저장한(또는 이미 있던) 좋아하는 것의 id.
     */
    suspend fun saveLike(
        id: Long,
        name: String,
        category: String,
        why: String,
        imageUris: List<String>,
        now: Long = System.currentTimeMillis()
    ): Long {
        val title = name.trim()
        require(title.isNotBlank()) { "좋아하는 것의 이름을 적어 주세요." }
        val images = imageUris.map(String::trim).filter(String::isNotBlank).distinct()
        val existing = if (id != 0L) contentItemDao.getById(id) else null
        if (existing != null) {
            check(existing.type == ContentType.LIKE) { "좋아하는 것이 아닙니다." }
            contentItemDao.insert(
                existing.copy(
                    title = title,
                    category = category.trim(),
                    body = why.trim(),
                    imageUris = images,
                    updatedAt = maxOf(now, existing.updatedAt + 1)
                )
            )
            return existing.id
        }
        contentItemDao.getAll().firstOrNull { it.type == ContentType.LIKE && Happy.sameName(it.title, title) }?.let { return it.id }
        return contentItemDao.insert(
            ContentItemEntity(
                type = ContentType.LIKE,
                title = title,
                body = why.trim(),
                category = category.trim(),
                imageUris = images,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    /** 순간과 좋아하는 것 사이의 줄을 [likeSyncIds]에 맞춥니다. 좋아하는 것이 아닌 기록과 이은 줄은 그대로 둡니다. */
    private suspend fun setLikeLinks(moment: RecordRef, likeSyncIds: List<String>, now: Long) {
        val dao = recordLinkDao ?: return
        val likes = contentItemDao.getAll().filter { it.type == ContentType.LIKE }.mapTo(HashSet()) { it.syncId }
        val wanted = likeSyncIds.map(String::trim).filter { it in likes }.toSet()
        val likeLinks = dao.getTouching(moment.syncId).filter { link ->
            val other = link.otherEnd(moment)
            other != null && other.kind == RecordKind.CONTENT_ITEM.name && other.syncId in likes
        }
        likeLinks.filter { link -> link.otherEnd(moment)?.syncId !in wanted }.forEach { link ->
            dao.deleteById(link.id)
            recordDeletion(link.syncId, SyncEntityType.RECORD_LINK)
        }
        val have = likeLinks.mapNotNullTo(HashSet()) { it.otherEnd(moment)?.syncId }
        (wanted - have).forEach { likeSyncId ->
            dao.insert(
                RecordLinkEntity(
                    fromKind = moment.kind,
                    fromSyncId = moment.syncId,
                    toKind = RecordKind.CONTENT_ITEM.name,
                    toSyncId = likeSyncId,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }

    /**
     * 두 기록을 잇습니다(사용자가 정함, 2026-11-12). 이미 이어져 있으면(어느 쪽에서 이었든) 아무것도 하지 않습니다.
     *
     * @return 새로 이었으면 true.
     */
    suspend fun linkRecords(a: RecordRef, b: RecordRef, now: Long = System.currentTimeMillis()): Boolean {
        val dao = recordLinkDao ?: error("기록을 이을 수 없습니다.")
        require(RecordKind.fromNameOrNull(a.kind) != null && RecordKind.fromNameOrNull(b.kind) != null) { "이을 수 없는 기록입니다." }
        require(a.syncId.isNotBlank() && b.syncId.isNotBlank()) { "이을 수 없는 기록입니다." }
        require(a != b) { "같은 기록끼리는 이을 수 없습니다." }
        if (RecordLinks.between(dao.getTouching(a.syncId), a, b) != null) return false
        dao.insert(
            RecordLinkEntity(
                fromKind = a.kind,
                fromSyncId = a.syncId,
                toKind = b.kind,
                toSyncId = b.syncId,
                createdAt = now,
                updatedAt = now
            )
        )
        return true
    }

    /** 두 기록 사이의 줄을 지우고 표식을 남깁니다(표식이 없으면 다른 기기의 사본이 줄을 되살립니다). */
    suspend fun unlinkRecords(a: RecordRef, b: RecordRef): Int {
        val dao = recordLinkDao ?: return 0
        val links = dao.getTouching(a.syncId).filter { it.otherEnd(a) == b }
        links.forEach { link ->
            dao.deleteById(link.id)
            recordDeletion(link.syncId, SyncEntityType.RECORD_LINK)
        }
        return links.size
    }

    /** 이 이상향·목표·롤모델을 위해 하는 루틴을 바꿉니다. 루틴의 syncId로 가리킵니다. */
    suspend fun setGoalRoutines(id: Long, routineSyncIds: List<String>) {
        val existing = contentItemDao.getById(id) ?: error("목표를 찾을 수 없습니다.")
        check(existing.type.isGoal) { "목표 탭의 기록이 아닙니다." }
        val linked = routineSyncIds.map(String::trim).filter(String::isNotBlank).distinct()
        if (linked == existing.linkedRoutineSyncIds) return
        contentItemDao.insert(
            existing.copy(linkedRoutineSyncIds = linked, updatedAt = maxOf(System.currentTimeMillis(), existing.updatedAt + 1))
        )
    }

    /**
     * 공유하거나 붙여넣은 글은 먼저 임시저장소에 모읍니다.
     * 같은 원문을 연달아 보내도 한 번만 담되, 같은 주소의 다른 문장은 보존합니다.
     */
    suspend fun saveSharedContent(draft: ContentDraft): SharedSaveResult = database.withTransaction {
        val normalized = ContentNormalizer.normalize(draft.copy(type = ContentType.INBOX))
        ContentNormalizer.validate(normalized)

        val existing = contentItemDao.findInboxMatch(normalized.title, normalized.body, normalized.sourceUrl)
        if (existing != null) {
            return@withTransaction SharedSaveResult(
                title = existing.title.ifBlank { existing.body.take(24) },
                alreadyKept = true,
                syncId = existing.syncId
            )
        }

        // 넣은 줄의 syncId를 번호로 읽어 돌려줍니다. 칸 값으로 다시 찾지 않습니다 — 저장은 칸을 다듬어(trim) 넣으므로
        // 다듬기 전 값과 어긋나면 못 찾고, 그러면 공유가 통째로 되돌려집니다(1.29.0 검토에서 24번째 글자가 빈칸인 글이 그랬음).
        val id = saveContentRecord(normalized)
        SharedSaveResult(title = normalized.title, alreadyKept = false,
            syncId = requireNotNull(contentItemDao.getById(id)).syncId)
    }

    suspend fun getContentBySyncId(syncId: String): ContentItemEntity? = contentItemDao.getBySyncId(syncId)

    /**
     * 승인한 제안만 한 트랜잭션으로 담습니다. DataStore와 Room은 함께 커밋할 수 없으므로 새 기록에는
     * 요청별로 고정된 식별자를 줍니다. DB 커밋 직후 프로세스가 죽어 검토 상태가 남아도 재적용하지 않습니다.
     * 원문을 이어받았거나 지웠다면 원문의 종류/부재 자체가 완료 증거입니다.
     */
    suspend fun applyAiSort(syncId: String, requestId: String, plan: AiSortPlan): Int = database.withTransaction {
        require(requestId.isNotBlank())
        if (plan.proposals.isEmpty()) return@withTransaction 0
        val source = getContentBySyncId(syncId) ?: return@withTransaction 0
        if (source.type != ContentType.INBOX) return@withTransaction 0
        fun outputId(index: Int): String = java.util.UUID.nameUUIDFromBytes(
            "ai-sort:$syncId:$requestId:$index".toByteArray(Charsets.UTF_8)
        ).toString()
        val receipts = plan.proposals.indices.map(::outputId).toSet()
        if (routineDao.getAll().any { it.syncId in receipts } ||
            todoDao?.getAll().orEmpty().any { it.syncId in receipts } ||
            contentItemDao.getAll().any { it.syncId in receipts } ||
            deletionDao?.getAll().orEmpty().any { it.syncId in receipts }) return@withTransaction 0

        val checkedPlan = AiSort.plan(plan.proposals, !plan.deleteOriginal)
        require(checkedPlan == plan) { "담을 제안을 다시 확인해 주세요." }
        val books = bookDao?.getAll().orEmpty()
        val allItems = contentItemDao.getAll()
        val contentCategories = AiSort.contentCategories(allItems)
        val likeGroups = AiSort.likeGroups(allItems)
        plan.proposals.forEachIndexed { index, proposal ->
            val p = AiSort.clean(proposal)
            require(p.title.isNotBlank() || p.body.isNotBlank()) { "내용을 적어 주세요." }
            val title = p.title.ifBlank { p.body.take(160) }
            val body = p.body.ifBlank { p.title }
            // 제목을 본문에서 끌어왔으면 덧말(할 일·루틴의 메모)에 같은 글을 또 넣지 않습니다.
            val note = if (p.title.isBlank()) "" else p.body
            // 종류마다 맞는 갈래만 받습니다(AiSort.categoryChoices — 좋아하는 것의 갈래는 글귀 카테고리가 아님).
            val category = AiSort.categoryChoices(p.kind, contentCategories, likeGroups).firstOrNull { it == p.category }.orEmpty()
            val type = p.kind.contentType
            val now = System.currentTimeMillis()
            if (index == plan.inheritIndex) {
                val draft = ContentNormalizer.normalize(ContentDraft.fromItem(source).copy(
                    type = requireNotNull(type), title = title, body = body, author = p.author, category = category
                ))
                ContentNormalizer.validate(draft)
                // normalize의 주소 판정은 명시적으로 고른 종류를 덮지 않습니다. 출처 주소는 그대로 보존합니다.
                contentItemDao.insert(source.copy(type = type, title = draft.title, body = draft.body,
                    author = draft.author, category = draft.category, updatedAt = maxOf(now, source.updatedAt + 1)))
            } else when (p.kind) {
                AiSortKind.TODO -> {
                    val due = AiSort.date(p.dueDate)
                    val minutes = RoutineSchedule.parseClock(p.time)
                    val reminder = if (due != null && minutes != null) due.atStartOfDay().plusMinutes(minutes.toLong())
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() else null
                    val saved = saveTodo(TodoDraft(title = title, note = note, dueDate = due, remindAt = reminder))
                    requireNotNull(todoDao).insert(saved.copy(syncId = outputId(index)))
                }
                AiSortKind.ROUTINE -> {
                    val id = saveRoutineRecord(RoutineDraft(title = title, note = note, category = category,
                        weekdays = RoutineSchedule.normalized(RoutineSchedule.maskOf(p.weekdays)),
                        timeOfDay = RoutineSchedule.parseClock(p.time)))
                    routineDao.insert(requireNotNull(routineDao.getById(id)).copy(syncId = outputId(index)))
                }
                AiSortKind.BOOK_QUOTE -> {
                    val book = books.firstOrNull { it.syncId == p.bookSyncId }
                        ?: error("책을 찾을 수 없습니다. 글귀로 바꾸거나 책을 다시 골라 주세요.")
                    val quote = extractQuoteFromBook(book.id, body, p.page, advanceProgress = false)
                    contentItemDao.insert(quote.copy(syncId = outputId(index)))
                    linkBookQuote(book.id, body, p.page, p.linkProgress, p.addToReview)
                }
                else -> {
                    val kind = requireNotNull(type)
                    val normalized = ContentNormalizer.normalize(ContentDraft(type = kind, title = title,
                        body = body, author = p.author, sourceUrl = source.sourceUrl, category = category)).copy(type = kind)
                    ContentNormalizer.validate(normalized)
                    val previousIds = contentItemDao.getAll().map { it.id }.toSet()
                    val id = when {
                        kind.isGoal -> saveGoal(0, kind, normalized.title, normalized.body)
                        kind == ContentType.HAPPY_MOMENT -> saveHappyMoment(0, body, LocalDate.now(), emptyList(), emptyList())
                        kind == ContentType.LIKE -> saveLike(0, title, category, p.body, emptyList())
                        else -> saveContentRecord(normalized)
                    }
                    // 좋아하는 것은 기존 이름이 있으면 그 기록을 돌려줍니다. 그 식별자를 바꾸지 않습니다.
                    val saved = requireNotNull(contentItemDao.getById(id))
                    if (id !in previousIds) {
                        contentItemDao.insert(saved.copy(syncId = outputId(index)))
                    }
                }
            }
        }
        if (plan.deleteOriginal) deleteContent(source.id)
        plan.proposals.size
    }

    /** 복사본을 만들지 않고 분류만 바꿔 원문·첨부·메모와 기기 간 식별자를 지킵니다. */
    suspend fun classifyInboxItem(id: Long, destination: ContentType) = database.withTransaction {
        require(destination in listOf(ContentType.MEMO, ContentType.QUOTE, ContentType.IDEA)) {
            "옮길 곳을 선택해 주세요."
        }
        val item = contentItemDao.getById(id) ?: error("정리할 글을 찾을 수 없습니다.")
        check(item.type == ContentType.INBOX) { "이미 정리한 글입니다." }
        val type = ContentNormalizer.detectType(ContentDraft.fromItem(item).copy(type = destination))
        contentItemDao.insert(item.copy(type = type, updatedAt = maxOf(System.currentTimeMillis(), item.updatedAt + 1)))
    }

    /** 독후감 추가와 원문 분류를 함께 저장합니다. 재시도해도 같은 글을 두 번 붙이지 않습니다. */
    suspend fun classifyInboxAsBookReview(id: Long, bookSyncId: String) = database.withTransaction {
        val item = contentItemDao.getById(id) ?: error("정리할 글을 찾을 수 없습니다.")
        check(item.type == ContentType.INBOX) { "이미 정리한 글입니다." }
        val dao = bookDao ?: error("책을 찾을 수 없습니다.")
        val book = dao.getBySyncId(bookSyncId) ?: error("책을 찾을 수 없습니다. 다시 선택해 주세요.")
        val page = if (item.bookSyncId == book.syncId) item.bookPage else 0
        val entry = BookNotes.entry(LocalDate.now(), page, item.body.ifBlank { item.title })
            ?: error("독후감에 넣을 글이 없습니다.")
        val now = maxOf(System.currentTimeMillis(), book.updatedAt + 1, item.updatedAt + 1)
        dao.insert(book.copy(review = BookNotes.append(book.review, entry), updatedAt = now))
        // 독후감은 텍스트만 담으므로 첨부·덧메모·주소는 원문 메모에 보관합니다.
        contentItemDao.insert(item.copy(type = ContentType.MEMO, updatedAt = now))
        linkRecords(RecordRef.of(item), RecordRef.of(book), now)
    }

    /** AI 답을 붙이고 개념으로 옮기는 두 저장을 한꺼번에 끝냅니다. */
    /**
     * AI 설명을 원문 옆에 붙이고 개념으로 옮깁니다.
     *
     * 임시저장 글은 개념이 되고, 이미 개념인 것은 그 자리에서 답만 새로 받습니다
     * (직접 적어 둔 개념과 다시 묻는 경우입니다).
     */
    suspend fun saveConceptExplanation(id: Long, explanation: String): ContentItemEntity =
        database.withTransaction {
            val item = contentItemDao.getById(id) ?: error("설명할 글을 찾을 수 없습니다.")
            check(item.type == ContentType.INBOX || item.type == ContentType.CONCEPT) {
                "임시저장 글이나 개념만 AI에게 물어볼 수 있습니다."
            }
            val answer = ConceptExplanation.memoBody(explanation)
            val changedAt = maxOf(System.currentTimeMillis(), item.updatedAt + 1L)
            val concept = item.copy(type = ContentType.CONCEPT, updatedAt = changedAt)
            contentItemDao.insert(concept)
            // 다시 물으면 앞서 받은 설명 **자리에 덮어씁니다.** 새 줄로 쌓으면 카드가 옛 답을
            // 먼저 집고, 사용자가 직접 적은 메모와도 섞입니다. 같은 줄을 고치는 것이라
            // 삭제 표식은 필요 없습니다 — syncId가 그대로라 다른 기기도 고쳐진 것으로 읽습니다.
            val previousAnswer = contentMemoDao.getByContentItemId(concept.id)
                .filter { ConceptExplanation.fromMemo(it.body) != null }
                .minByOrNull { it.createdAt }
            contentMemoDao.insert(
                previousAnswer?.copy(updatedAt = changedAt, body = answer)
                    ?: ContentMemoEntity(
                        updatedAt = changedAt,
                        contentItemId = concept.id,
                        contentItemSyncId = concept.syncId,
                        contentTitle = concept.title.ifBlank { concept.body.take(24) },
                        body = answer,
                        createdAt = changedAt
                    )
            )
            concept
        }

    suspend fun getContentItem(id: Long): ContentItemEntity? = contentItemDao.getById(id)

    suspend fun deleteContent(id: Long) {
        val existing = contentItemDao.getById(id)
        // 글귀를 지우면 옆에 달아 둔 메모도 함께 사라지므로 표식을 함께 남긴다.
        // 빠뜨리면 지운 메모가 다음 병합에서 되살아나 주인 없는 메모로 떠돈다.
        val memos = contentMemoDao.getByContentItemId(id)
        // 목표면 들인 시간도 함께 지웁니다. 메모와 같은 까닭으로 표식을 남깁니다.
        val timeLogs = existing?.syncId?.takeIf { it.isNotBlank() }
            ?.let { goalTimeLogDao?.getByGoalSyncId(it) }
            .orEmpty()
        // 공부 노트면 핵심 카드도 함께 지웁니다. 같은 까닭으로 표식을 남깁니다.
        val cards = existing?.syncId?.takeIf { it.isNotBlank() }
            ?.let { studyCardDao?.getByNoteSyncId(it) }
            .orEmpty()
        contentItemDao.deleteById(id)
        memos.forEach { contentMemoDao.deleteById(it.id) }
        timeLogs.forEach { goalTimeLogDao?.deleteById(it.id) }
        cards.forEach { studyCardDao?.deleteById(it.id) }
        existing?.let { recordDeletion(it.syncId, SyncEntityType.CONTENT_ITEM) }
        memos.forEach { recordDeletion(it.syncId, SyncEntityType.CONTENT_MEMO) }
        timeLogs.forEach { recordDeletion(it.syncId, SyncEntityType.GOAL_TIME_LOG) }
        cards.forEach { recordDeletion(it.syncId, SyncEntityType.STUDY_CARD) }
    }

    /**
     * 글귀에 메모를 답니다.
     *
     * 루틴 메모와 달리 체크를 남기지 않습니다. 여기 적는 것은 실천이 아니라 생각이라,
     * 하루의 실천 수를 늘리면 통계가 한 일보다 부풀어 보입니다.
     */
    suspend fun saveContentMemo(contentItemId: Long, body: String): Long {
        val normalized = body.trim()
        return database.withTransaction {
            val item = contentItemDao.getById(contentItemId) ?: error("글귀를 찾을 수 없습니다.")
            require(normalized.isNotBlank()) { "메모 내용을 입력해 주세요." }
            contentMemoDao.insert(
                ContentMemoEntity(
                    contentItemId = item.id,
                    contentItemSyncId = item.syncId,
                    contentTitle = item.title.ifBlank { item.body.take(24) },
                    body = normalized
                )
            )
        }
    }

    suspend fun deleteContentMemo(id: Long): Int {
        val existing = contentMemoDao.getById(id)
        val removed = contentMemoDao.deleteById(id)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.CONTENT_MEMO) }
        return removed
    }

    suspend fun fetchLinkMetadata(url: String): LinkMetadata = linkMetadataFetcher.fetch(url)

    suspend fun getContentById(id: Long): ContentItemEntity? = contentItemDao.getById(id)

    suspend fun getRandomContent(category: String): ContentItemEntity? {
        return pickCandidate(category)
    }

    /**
     * 다음에 보여 줄 글귀를 골라 노출로 남깁니다.
     *
     * @param excludedId 지금 보여 주고 있는 것. 다른 것이 있으면 그것을 고릅니다 — "다음 글귀"를 눌렀는데 같은 것이
     *   다시 나오지 않게. 그것 하나뿐이면 그것입니다.
     */
    suspend fun pickFeaturedContent(
        category: String,
        trigger: ExposureTrigger,
        excludedId: Long = 0L
    ): ContentItemEntity? {
        val item = pickCandidate(category, excludedId) ?: return null
        recordContentSurfaced(item, trigger)
        return item
    }

    /**
     * 주기적으로 오는 위젯·알림 글귀, 위젯과 홈의 "다음 글귀"가 모두 여기서 고릅니다.
     *
     * **오늘 읽음 기록이 없는 글귀부터**(사용자가 정함, 2026-12-09 — "위젯 글귀가 오늘 수행이력 0인 것 위주로"). 읽음은 보관함의
     * "오늘 읽음"과 같은 기준([getTodayConfirmedIds])입니다. 그 안에서는 예전처럼 오래 안 본 것부터 고릅니다. 오늘 모두
     * 읽었으면(또는 안 읽은 것이 지금 보이는 것뿐이면) 예전 고르기로 돌아가 다른 글귀를 보여 줍니다.
     */
    private suspend fun pickCandidate(category: String, excludedId: Long = 0L): ContentItemEntity? {
        val readToday = getTodayConfirmedIds().toList()
        if (readToday.isNotEmpty()) {
            contentItemDao.pickLeastRecentlySurfaced(
                category = category,
                poolSize = SURFACE_POOL_SIZE,
                excludedId = excludedId,
                skippedIds = readToday
            )?.let { return it }
        }
        val other = contentItemDao.pickLeastRecentlySurfaced(
            category = category,
            poolSize = SURFACE_POOL_SIZE,
            excludedId = excludedId
        )
        if (other != null || excludedId == 0L) return other
        return contentItemDao.pickLeastRecentlySurfaced(category = category, poolSize = SURFACE_POOL_SIZE)
    }

    suspend fun recordContentSurfaced(
        item: ContentItemEntity,
        trigger: ExposureTrigger
    ) {
        val surfacedAt = System.currentTimeMillis()
        // 순환 기준을 항목에 직접 남긴다. 이력을 지워도 순환이 유지되어야 한다.
        contentItemDao.markSurfaced(item.id, surfacedAt)
        exposureEventDao.insert(
            ExposureEventEntity(
                contentItemId = item.id,
                contentItemSyncId = item.syncId,
                contentTitle = item.title.ifBlank { item.body.take(24) },
                contentType = item.type,
                eventType = ExposureEventType.SURFACED,
                trigger = trigger,
                occurredAt = surfacedAt
            )
        )
    }

    suspend fun recordContentViewed(
        contentItemId: Long,
        trigger: ExposureTrigger
    ) {
        val item = contentItemDao.getById(contentItemId) ?: return
        if (item.type.isPersonalRecord) return
        val viewedAt = System.currentTimeMillis()

        exposureEventDao.insert(
            ExposureEventEntity(
                contentItemId = item.id,
                contentItemSyncId = item.syncId,
                contentTitle = item.title.ifBlank { item.body.take(24) },
                contentType = item.type,
                eventType = ExposureEventType.SHOWN,
                trigger = trigger,
                occurredAt = viewedAt
            )
        )
    }

    suspend fun markContentConfirmed(
        contentItemId: Long,
        trigger: ExposureTrigger
    ): Boolean {
        val item = contentItemDao.getById(contentItemId) ?: return false
        if (!item.type.isReadingContent) return false
        val (start, end) = todayRange()
        val existingCount = exposureEventDao.countEventsForRange(
            contentItemId = contentItemId,
            eventType = ExposureEventType.CONFIRMED,
            start = start,
            end = end
        )
        if (existingCount > 0) {
            return false
        }

        val confirmedAt = System.currentTimeMillis()
        contentItemDao.markRead(item.id, confirmedAt)

        exposureEventDao.insert(
            ExposureEventEntity(
                contentItemId = item.id,
                contentItemSyncId = item.syncId,
                contentTitle = item.title.ifBlank { item.body.take(24) },
                contentType = item.type,
                eventType = ExposureEventType.CONFIRMED,
                trigger = trigger,
                occurredAt = confirmedAt
            )
        )
        return true
    }

    suspend fun toggleContentConfirmed(
        contentItemId: Long,
        trigger: ExposureTrigger
    ): Boolean {
        val (start, end) = todayRange()
        val existingCount = exposureEventDao.countEventsForRange(
            contentItemId = contentItemId,
            eventType = ExposureEventType.CONFIRMED,
            start = start,
            end = end
        )

        return if (existingCount > 0) {
            withdrawTodayConfirmed(contentItemId)
            false
        } else {
            markContentConfirmed(contentItemId, trigger)
        }
    }

    /**
     * 오늘 적은 읽음을 거둡니다 — 읽음을 다시 누를 때와 홈 글귀를 민 것의 되돌리기. 거둔 것이 없으면 false.
     *
     * **지운 것마다 삭제 표식을 남깁니다.** 읽음은 덧붙기만 하는 기록이라(`mergeAppendOnly`), 표식 없이 지우면 이미 서버에
     * 올라간 읽음이 서버와 웹에 그대로 남습니다(1.24.1까지 읽음을 다시 눌러 거둘 때가 그랬습니다).
     */
    suspend fun withdrawTodayConfirmed(contentItemId: Long): Boolean = database.withTransaction {
        val (start, end) = todayRange()
        val doomed = exposureEventDao.getEventsBetween(start, end)
            .filter { it.contentItemId == contentItemId && it.eventType == ExposureEventType.CONFIRMED }
        if (doomed.isEmpty()) return@withTransaction false
        exposureEventDao.deleteEventsForRange(
            contentItemId = contentItemId,
            eventType = ExposureEventType.CONFIRMED,
            start = start,
            end = end
        )
        doomed.forEach { recordDeletion(it.syncId, SyncEntityType.EXPOSURE_EVENT) }
        true
    }

    suspend fun clearTodayConfirmed(): Int {
        val (start, end) = todayRange()
        val doomed = exposureEventDao.getEventsBetween(start, end)
            .filter { it.eventType == ExposureEventType.CONFIRMED }
        val removed = exposureEventDao.deleteEventsByTypeForRange(
            eventType = ExposureEventType.CONFIRMED,
            start = start,
            end = end
        )
        doomed.forEach { recordDeletion(it.syncId, SyncEntityType.EXPOSURE_EVENT) }
        return removed
    }

    suspend fun deleteExposureEvents(ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        val doomed = ids.mapNotNull { exposureEventDao.getById(it) }
        val removed = exposureEventDao.deleteByIds(ids.toList())
        doomed.forEach { recordDeletion(it.syncId, SyncEntityType.EXPOSURE_EVENT) }
        return removed
    }

    suspend fun getTodayConfirmedIds(): Set<Long> {
        val (start, end) = todayRange()
        return exposureEventDao.getContentIdsForRange(
            eventType = ExposureEventType.CONFIRMED,
            start = start,
            end = end
        ).toSet()
    }

    suspend fun saveRoutine(draft: RoutineDraft) { saveRoutineRecord(draft) }

    private suspend fun saveRoutineRecord(draft: RoutineDraft): Long {
        val existing = if (draft.id != 0L) routineDao.getById(draft.id) else null
        return routineDao.insert(
            RoutineEntity(
                id = if (draft.id == 0L) 0 else draft.id,
                syncId = existing?.syncId ?: SyncIdentity.newId(),
                updatedAt = System.currentTimeMillis(),
                title = draft.title.trim(),
                note = draft.note.trim(),
                category = draft.category.trim(),
                // 새 루틴은 맨 뒤에 붙는다. 이름을 고칠 때 차례가 움직이면 하루 흐름이 흐트러진다.
                orderIndex = existing?.orderIndex ?: RoutineOrder.nextIndex(routineDao.maxOrderIndex()),
                // 어디서 뽑아냈는지는 한 번 정해지면 바뀌지 않는다. 이름만 고쳐도 출처가 지워지지
                // 않도록, 이미 붙어 있는 값을 먼저 지킨다.
                sourceContentSyncId = existing?.sourceContentSyncId
                    .orEmpty()
                    .ifBlank { draft.sourceContentSyncId.trim() },
                reminderEnabled = draft.reminderEnabled,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                weekdays = RoutineSchedule.normalized(draft.weekdays),
                timeOfDay = RoutineSchedule.normalizedTime(draft.timeOfDay)
            )
        )
    }

    /**
     * 글귀를 오늘부터 밟을 루틴으로 뽑아냅니다.
     *
     * 책에서 글귀를 뽑는 것([extractQuoteFromBook])과 같은 자리입니다. 모아 두는 것과
     * 실천하는 것이 한 앱에 있는데, 그 사이를 잇는 길이 AI 추천에만 있었습니다.
     *
     * **글귀 본문을 루틴 메모로 함께 옮깁니다.** 이름만 남기면 며칠 뒤에 왜 이걸 하기로 했는지
     * 알 수 없습니다. 뽑아낸 글귀는 `sourceContentSyncId`로 가리켜 두어, 나중에 그 글귀 쪽에서도
     * "이 글귀로 만든 루틴"을 볼 수 있습니다.
     */
    suspend fun extractRoutineFromContent(
        contentItemId: Long,
        title: String,
        note: String = ""
    ): RoutineEntity {
        val item = contentItemDao.getById(contentItemId) ?: error("글귀를 찾을 수 없습니다.")
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotBlank()) { "루틴 이름을 입력해 주세요." }

        val now = System.currentTimeMillis()
        val routine = RoutineEntity(
            syncId = SyncIdentity.newId(),
            updatedAt = now,
            title = trimmedTitle,
            note = note.trim().ifBlank { item.body.trim().ifBlank { item.title.trim() } },
            category = PRACTICE_CATEGORY,
            // 새 루틴은 하루의 맨 뒤에 붙습니다. 앞에 끼우면 이미 밟고 있는 차례가 흐트러집니다.
            orderIndex = RoutineOrder.nextIndex(routineDao.maxOrderIndex()),
            sourceContentSyncId = item.syncId,
            createdAt = now
        )
        val id = routineDao.insert(routine)
        return routine.copy(id = id)
    }

    /** 루틴을 한 칸 위/아래로 옮깁니다. 옮길 곳이 없으면 아무것도 하지 않고 false. */
    suspend fun moveRoutine(routineId: Long, up: Boolean): Boolean {
        return applyRoutineOrder { routines -> RoutineOrder.moved(routines, routineId, up) }
    }

    /**
     * 루틴을 [targetIndex] 자리로 한 번에 옮깁니다. 자리는 0부터 셉니다.
     *
     * 서른 개가 넘어가면 한 칸씩 올려서는 맨 위까지 가기 어렵습니다.
     */
    suspend fun moveRoutineTo(routineId: Long, targetIndex: Int): Boolean {
        return applyRoutineOrder { routines -> RoutineOrder.movedTo(routines, routineId, targetIndex) }
    }

    /**
     * 차례가 실제로 달라진 루틴만 저장합니다. 안 바뀐 것까지 `updatedAt`을 올리면
     * 서버가 새 리비전을 붙여 증분 동기화가 매번 루틴 전부를 실어 나릅니다.
     */
    private suspend fun applyRoutineOrder(
        compute: (List<RoutineEntity>) -> List<RoutineEntity>
    ): Boolean {
        return database.withTransaction {
            val changed = compute(routineDao.getAll())
            val now = System.currentTimeMillis()
            changed.forEach { routine -> routineDao.updateOrder(routine.id, routine.orderIndex, now) }
            changed.isNotEmpty()
        }
    }

    suspend fun deleteRoutine(id: Long) {
        val existing = routineDao.getById(id)
        // 루틴을 지우면 딸린 체크와 메모도 함께 사라지므로 표식을 함께 남긴다.
        val checks = routineCheckDao.getByRoutineId(id)
        val memos = routineMemoDao.getByRoutineId(id)
        routineDao.deleteById(id)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.ROUTINE) }
        checks.forEach { recordDeletion(it.syncId, SyncEntityType.ROUTINE_CHECK) }
        memos.forEach { recordDeletion(it.syncId, SyncEntityType.ROUTINE_MEMO) }
    }

    /**
     * 두 루틴을 하나로 합칩니다(사용자가 정함, 2026-11-02).
     *
     * [keepId]가 남습니다 — 차례·갈래·알림·글귀 출처는 그대로이고, 이름과 메모만 사용자가 고르거나 고친 [title]·[note]로
     * 바뀝니다. [mergeId]는 사라집니다. **이력은 모두 모읍니다** — 같은 날 둘 다 체크했으면 그날 두 번입니다(사용자가 정함).
     *
     * 체크는 한 번 적으면 바뀌지 않는 기록입니다(updatedAt이 없고, 서버도 같은 식별자는 다시 받지 않습니다). 그래서 남는
     * 루틴을 가리키게 고치지 않고, **같은 시각으로 남는 루틴 앞에 새로 적은 뒤 옛 체크는 지우고 표식을 남깁니다.** 고쳐 쓰면
     * 이 기기에서만 합쳐지고 다른 기기와 서버에는 옛 루틴의 체크가 그대로 남습니다. 메모는 고칠 수 있는 기록이라 남는 루틴을
     * 가리키게 고치고, 목표에 이어 둔 루틴도 옮깁니다.
     *
     * 새로 적은 체크는 시각이 지난날이라 "바뀐 것만" 보내는 동기화에 잡히지 않습니다. 부르는 쪽이 다음 동기화를 한 번
     * 통째로 보내게 합니다([SettingsStore.requestFullPush]).
     */
    suspend fun mergeRoutines(keepId: Long, mergeId: Long, title: String, note: String): RoutineMergeResult =
        database.withTransaction {
            require(keepId != mergeId) { "같은 루틴끼리는 합칠 수 없습니다." }
            val keep = routineDao.getById(keepId) ?: error("남길 루틴을 찾을 수 없습니다.")
            val gone = routineDao.getById(mergeId) ?: error("합칠 루틴을 찾을 수 없습니다.")
            val name = title.trim()
            require(name.isNotBlank()) { "루틴 이름을 입력해 주세요." }
            val now = System.currentTimeMillis()

            val kept = keep.copy(title = name, note = note.trim(), updatedAt = maxOf(now, keep.updatedAt + 1))
            routineDao.insert(kept)

            // 그날 무엇을 했는지는 그때의 이름으로 남깁니다(체크마다 이름을 함께 적어 두는 까닭과 같습니다).
            val oldChecks = routineCheckDao.getByRoutineId(gone.id)
            routineCheckDao.insertAll(
                oldChecks.map { check ->
                    RoutineCheckEntity(
                        routineId = kept.id,
                        routineSyncId = kept.syncId,
                        routineTitle = check.routineTitle,
                        checkedAt = check.checkedAt
                    )
                }
            )
            routineCheckDao.deleteBySyncIds(oldChecks.map { it.syncId })
            oldChecks.forEach { recordDeletion(it.syncId, SyncEntityType.ROUTINE_CHECK) }

            val memos = routineMemoDao.getByRoutineId(gone.id)
            memos.forEach { memo ->
                routineMemoDao.insert(
                    memo.copy(
                        routineId = kept.id,
                        routineSyncId = kept.syncId,
                        routineTitle = kept.title,
                        updatedAt = maxOf(now, memo.updatedAt + 1)
                    )
                )
            }

            // 사라지는 루틴을 이어 둔 목표는 남는 루틴을 가리키게 합니다. 둘 다 이어 두었으면 한 번만 남깁니다.
            contentItemDao.getAll()
                .filter { gone.syncId in it.linkedRoutineSyncIds }
                .forEach { item ->
                    val linked = item.linkedRoutineSyncIds.map { if (it == gone.syncId) kept.syncId else it }.distinct()
                    contentItemDao.insert(item.copy(linkedRoutineSyncIds = linked, updatedAt = maxOf(now, item.updatedAt + 1)))
                }

            // 사라지는 루틴과 이은 줄은 남는 루틴과 잇게 옮깁니다. 이미 남는 루틴과 이어진 기록이거나 남는 루틴 자신이면
            // 줄을 지웁니다(표식) — 같은 두 기록을 잇는 줄이 둘이거나 제 자신을 잇는 줄은 보여 줄 것이 없습니다.
            recordLinkDao?.let { dao ->
                val goneRef = RecordRef.of(gone)
                val keptRef = RecordRef.of(kept)
                val linkedToKept = dao.getTouching(kept.syncId).mapNotNullTo(HashSet()) { it.otherEnd(keptRef) }
                dao.getTouching(gone.syncId).forEach { link ->
                    val other = link.otherEnd(goneRef) ?: return@forEach
                    if (other == keptRef || other in linkedToKept) {
                        dao.deleteById(link.id)
                        recordDeletion(link.syncId, SyncEntityType.RECORD_LINK)
                    } else {
                        val changedAt = maxOf(now, link.updatedAt + 1)
                        dao.insert(
                            if (link.from == goneRef) link.copy(fromSyncId = kept.syncId, updatedAt = changedAt)
                            else link.copy(toSyncId = kept.syncId, updatedAt = changedAt)
                        )
                        linkedToKept.add(other)
                    }
                }
            }

            routineDao.deleteById(gone.id)
            recordDeletion(gone.syncId, SyncEntityType.ROUTINE)
            RoutineMergeResult(routine = kept, movedChecks = oldChecks.size, movedMemos = memos.size)
        }

    /** 주기 알림에 실을 루틴. 오늘 요일에 하는 것만 고릅니다(사용자가 정함, 2026-11-17). */
    suspend fun getRandomReminderRoutine(today: LocalDate = LocalDate.now()): RoutineEntity? {
        return routineDao.getRandomReminderRoutine(RoutineSchedule.bit(today.dayOfWeek))
    }

    /** 오늘 한 번 했다고 적고, 오늘 몇 번째인지 돌려줍니다. 알림·위젯의 수행이 씁니다. */
    suspend fun markRoutineDone(routineId: Long): Int {
        val now = System.currentTimeMillis()
        val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        return checkRoutineOn(routineId, today, now)?.count ?: 0
    }

    /**
     * [date]에 한 번 했다고 적습니다(사용자가 정함, 2026-11-18). 지난날이면 그날의 지금 시각으로 적습니다([RoutineDays.checkTime]).
     *
     * 지난날 체크는 "바뀐 것만" 보내는 동기화에 잡히지 않으므로, 부른 쪽이 다음 동기화를 통째로 보내게 해야 합니다
     * ([SettingsStore.requestFullPush]). 앞날에는 적지 않습니다.
     */
    suspend fun checkRoutineOn(
        routineId: Long,
        date: LocalDate,
        now: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): RoutineCheckResult? {
        require(!date.isAfter(Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate())) { "아직 오지 않은 날에는 적을 수 없습니다." }
        val routine = routineDao.getById(routineId) ?: return null
        val check = insertRoutineCheck(routine, RoutineDays.checkTime(date, now, zoneId))
        val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1
        return RoutineCheckResult(
            syncId = check.syncId,
            date = date,
            count = routineCheckDao.countForRange(routine.id, start, end)
        )
    }

    /**
     * 방금 적은 체크 하나를 지웁니다 — 스낵바의 되돌리기(사용자가 정함, 2026-11-18). 다른 기기와 서버에서도 지워지게 삭제
     * 표식을 남깁니다. 이미 없으면 false.
     */
    suspend fun undoRoutineCheck(syncId: String): Boolean = database.withTransaction {
        val removed = routineCheckDao.deleteBySyncId(syncId) > 0
        if (removed) recordDeletion(syncId, SyncEntityType.ROUTINE_CHECK)
        removed
    }

    private suspend fun insertRoutineCheck(
        routine: RoutineEntity,
        checkedAt: Long = System.currentTimeMillis()
    ): RoutineCheckEntity {
        val check = RoutineCheckEntity(
            routineId = routine.id,
            routineSyncId = routine.syncId,
            routineTitle = routine.title,
            checkedAt = checkedAt
        )
        routineCheckDao.insert(check)
        return check
    }

    /**
     * 메모를 남기고 그날 한 번 한 것으로 셉니다. 요일 알약으로 지난날을 보며 쓴 메모는 그날로 셉니다 — 그 카드의 회수가
     * 올라야 합니다(2026-11-18). 메모가 생긴 때([RoutineMemoEntity.createdAt])는 쓴 지금입니다.
     */
    suspend fun saveRoutineMemo(routineId: Long, body: String, date: LocalDate? = null): Long {
        val normalized = body.trim()
        val now = System.currentTimeMillis()
        val zoneId = ZoneId.systemDefault()
        val checkDay = date ?: Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate()
        require(!checkDay.isAfter(Instant.ofEpochMilli(now).atZone(zoneId).toLocalDate())) { "아직 오지 않은 날에는 적을 수 없습니다." }
        return database.withTransaction {
            val routine = routineDao.getById(routineId) ?: error("루틴을 찾을 수 없습니다.")
            require(normalized.isNotBlank()) { "메모 내용을 입력해 주세요." }
            val memoId = routineMemoDao.insert(
                RoutineMemoEntity(
                    routineId = routine.id,
                    routineSyncId = routine.syncId,
                    routineTitle = routine.title,
                    body = normalized
                )
            )
            insertRoutineCheck(routine, RoutineDays.checkTime(checkDay, now, zoneId))
            memoId
        }
    }

    suspend fun deleteRoutineMemo(id: Long): Int {
        val existing = routineMemoDao.getById(id)
        val removed = routineMemoDao.deleteById(id)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.ROUTINE_MEMO) }
        return removed
    }

    // ---- 일기 ----

    fun observeDiaries(): Flow<List<DiaryEntity>> =
        diaryDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun getDiaryById(id: Long): DiaryEntity? = diaryDao?.getById(id)

    suspend fun saveDiary(draft: DiaryDraft): Long {
        val dao = diaryDao ?: error("일기를 저장할 수 없습니다.")
        require(draft.hasSomethingToSave) { "내용이나 첨부를 하나는 넣어 주세요." }
        val existing = if (draft.id != 0L) dao.getById(draft.id) else null
        return dao.insert(
            DiaryEntity(
                id = if (draft.id == 0L) 0 else draft.id,
                // 고쳐도 syncId는 지켜야 다른 기기에서 같은 일기로 인식된다.
                syncId = existing?.syncId ?: SyncIdentity.newId(),
                updatedAt = System.currentTimeMillis(),
                entryDate = draft.entryDate.toString(),
                title = draft.title.trim(),
                body = draft.body.trim(),
                // 물음이 있는 일기는 날씨·기분을 비웁니다. 화면에 없는 값을 저장하면
                // 돌아보기의 기분 집계에 안 보이는 기분이 섞입니다.
                weather = draft.effectiveWeather,
                mood = draft.effectiveMood,
                kind = draft.kind.trim().ifBlank { DiaryKind.FREE.name },
                answers = DiaryAnswers.normalize(draft.answers),
                imageUris = draft.imageUris.distinct(),
                videoUris = draft.videoUris.distinct(),
                audioUris = draft.audioUris.distinct(),
                createdAt = existing?.createdAt ?: System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteDiary(id: Long) {
        val dao = diaryDao ?: return
        val existing = dao.getById(id)
        dao.deleteById(id)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.DIARY) }
    }

    // ---- 독서 ----

    // ---- AI 성장 피드백 ----

    fun observeGrowthReports(): Flow<List<GrowthReportEntity>> =
        growthReportDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun deleteGrowthReport(id: Long) {
        val dao = growthReportDao ?: return
        val existing = dao.getById(id) ?: return
        dao.deleteById(id)
        recordDeletion(existing.syncId, SyncEntityType.GROWTH_REPORT)
    }

    /**
     * 여러 편을 한 번에 지웁니다.
     *
     * 한 장씩만 지울 수 있으면 쌓인 것을 치울 방법이 없습니다. 표식은 **한 편마다** 남깁니다.
     * 빠뜨리면 지운 것이 다음 병합에서 되살아납니다.
     */
    suspend fun deleteGrowthReports(ids: List<Long>): Int {
        val dao = growthReportDao ?: return 0
        var removed = 0
        ids.forEach { id ->
            val existing = dao.getById(id) ?: return@forEach
            dao.deleteById(id)
            recordDeletion(existing.syncId, SyncEntityType.GROWTH_REPORT)
            removed += 1
        }
        return removed
    }

    // ---- 오늘 기분 ----

    fun observeMoodLogs(): Flow<List<MoodLogEntity>> =
        moodLogDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /**
     * 누른 때마다 새 기분을 남깁니다(사용자가 정함, 2026-10-29). 바로 이어 같은 것을 잘못
     * 누른 때만 거릅니다. 읽기와 쓰기를 한 거래로 묶어 동시에 들어온 두 누름도 한 번만 남깁니다.
     */
    suspend fun saveMoodLog(date: LocalDate, mood: DiaryMood, now: Long = System.currentTimeMillis()): MoodLogEntity? {
        val dao = moodLogDao ?: return null
        return database.withTransaction {
            val last = DayMood.logOn(dao.getOnDate(date.toString()), date)
            if (DayMood.isImmediateRepeat(last, mood, now)) return@withTransaction last
            val saved = MoodLogEntity(entryDate = date.toString(), mood = mood.name, createdAt = now, updatedAt = now)
            saved.copy(id = dao.insert(saved))
        }
    }

    /** 잘못 찍었을 때. 지운 표식을 남기지 않으면 다음 병합에서 되살아납니다. */
    suspend fun clearMoodLog(syncId: String) {
        val dao = moodLogDao ?: return
        database.withTransaction {
            val existing = dao.getBySyncId(syncId) ?: return@withTransaction
            dao.deleteBySyncIds(listOf(existing.syncId))
            recordDeletion(existing.syncId, SyncEntityType.MOOD_LOG)
        }
    }

    fun observeBooks(): Flow<List<BookEntity>> =
        bookDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun getBookById(id: Long): BookEntity? = bookDao?.getById(id)

    suspend fun saveBook(draft: BookDraft): BookEntity {
        val dao = bookDao ?: error("책을 저장할 수 없습니다.")
        val title = draft.title.trim()
        require(title.isNotBlank()) { "책 제목을 입력해 주세요." }
        val existing = if (draft.id != 0L) dao.getById(draft.id) else null
        val totalPages = draft.totalPages.coerceAtLeast(0)
        val book = BookEntity(
            id = if (draft.id == 0L) 0 else draft.id,
            // 고쳐도 syncId는 지켜야 다른 기기에서 같은 책으로 인식되고, 뽑아 둔 글귀도 출처를 잃지 않는다.
            syncId = existing?.syncId ?: SyncIdentity.newId(),
            updatedAt = System.currentTimeMillis(),
            title = title,
            author = draft.author.trim(),
            totalPages = totalPages,
            // 전체 쪽수를 줄였는데 현재 쪽이 그대로면 100%를 넘습니다.
            currentPage = draft.currentPage.coerceAtLeast(0).let { page ->
                if (totalPages > 0) page.coerceAtMost(totalPages) else page
            },
            status = draft.status.trim().ifBlank { BookStatus.READING.name },
            note = draft.note.trim(),
            // 독후감은 따로 쓰는 글이라 이 폼에 실려 오지 않습니다. 지키지 않으면 책 제목만
            // 고쳐도 써 둔 글이 통째로 사라집니다(startedAt과 같은 이유).
            review = existing?.review.orEmpty(),
            startedAt = existing?.startedAt ?: System.currentTimeMillis(),
            finishedAt = existing?.finishedAt,
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )
        val id = dao.insert(book)
        return book.copy(id = if (book.id == 0L) id else book.id)
    }

    /**
     * 읽은 쪽수를 고칩니다. 다 읽으면 상태도 함께 넘깁니다.
     *
     * [reviewNote]를 적었으면 독후감 끝에 `11월 9일 · 120쪽` 머리와 함께 붙입니다([BookNotes], 사용자가 정함, 2026-11-09).
     * 책 메모는 건드리지 않습니다.
     */
    suspend fun updateBookProgress(
        id: Long,
        currentPage: Int,
        today: LocalDate = LocalDate.now(),
        reviewNote: String = ""
    ): BookEntity? = database.withTransaction {
        val dao = bookDao ?: return@withTransaction null
        val existing = dao.getById(id) ?: return@withTransaction null
        val page = currentPage.coerceAtLeast(0).let { value ->
            if (existing.totalPages > 0) value.coerceAtMost(existing.totalPages) else value
        }
        // 마지막 쪽에 닿으면 다 읽은 것으로 봅니다. 따로 한 번 더 누르게 하지 않습니다.
        val finished = existing.totalPages > 0 && page >= existing.totalPages
        val reviewEntry = BookNotes.entry(today, page, reviewNote)
        val updated = existing.copy(
            currentPage = page,
            review = reviewEntry?.let { BookNotes.append(existing.review, it) } ?: existing.review,
            updatedAt = System.currentTimeMillis(),
            status = if (finished) BookStatus.FINISHED.name else BookStatus.READING.name,
            finishedAt = if (finished) existing.finishedAt ?: System.currentTimeMillis() else null
        )
        dao.insert(updated)
        recordReading(book = updated, previousPage = existing.currentPage, today = today)
        updated
    }

    /**
     * 오늘 이 책을 읽었다고 남깁니다.
     *
     * 책에는 마지막 쪽만 남아서, 이것이 없으면 "언제 읽었는지"를 되짚을 수 없습니다
     * ([BookReadingLogEntity]). 하루에 책 하나당 한 줄이고, 같은 날 또 적으면 마지막 쪽만
     * 올립니다. **처음 적을 때의 앞쪽은 그대로 둡니다** — 그래야 그날 읽은 쪽수가 맞습니다.
     */
    private suspend fun recordReading(book: BookEntity, previousPage: Int, today: LocalDate) {
        val dao = bookReadingLogDao ?: return
        val readDate = today.toString()
        val existing = dao.getByBookAndDate(bookId = book.id, readDate = readDate)
        val saved = BookReading.record(
            book = book,
            previousPage = previousPage,
            today = today,
            existing = existing,
            now = System.currentTimeMillis()
        )
        dao.insert(saved)
    }

    fun observeBookReadingLogs(): Flow<List<BookReadingLogEntity>> =
        bookReadingLogDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /**
     * 독후감을 저장합니다.
     *
     * 책의 다른 값은 건드리지 않습니다. 진도·상태까지 함께 쓰면, 글을 쓰는 동안 다른 기기에서
     * 올린 진도가 되돌아갑니다. `updatedAt`은 올려야 이 글이 다음 병합에서 이깁니다.
     */
    suspend fun saveBookReview(id: Long, review: String): BookEntity? {
        val dao = bookDao ?: return null
        val existing = dao.getById(id) ?: return null
        // 끝의 빈 줄만 떼어 냅니다. 가운데 빈 줄은 사용자가 문단을 나눈 자리입니다.
        val updated = existing.copy(review = review.trimEnd(), updatedAt = System.currentTimeMillis())
        dao.insert(updated)
        return updated
    }

    /** 다 읽음/다시 읽는 중을 오갑니다. */
    suspend fun toggleBookFinished(id: Long, today: LocalDate = LocalDate.now()): BookEntity? = database.withTransaction {
        val dao = bookDao ?: return@withTransaction null
        val existing = dao.getById(id) ?: return@withTransaction null
        val updated = BookReading.toggleFinished(existing, System.currentTimeMillis())
        dao.insert(updated)
        // 상태만 저장되고 독서가 빠지지 않도록 한 트랜잭션에서 남깁니다. 진도 기록과 겹쳐도 하루 한 줄입니다.
        if (BookReading.becameFinished(existing, updated)) {
            recordReading(book = updated, previousPage = existing.currentPage, today = today)
        }
        updated
    }

    suspend fun deleteBook(id: Long) {
        val dao = bookDao ?: return
        val existing = dao.getById(id) ?: return
        dao.deleteById(id)
        // 뽑아 둔 글귀는 남깁니다. 책을 정리했다고 밑줄 그은 문장까지 사라지면 안 됩니다.
        recordDeletion(existing.syncId, SyncEntityType.BOOK)
    }

    /**
     * 읽고 있는 책에서 글귀를 바로 뽑아 보관함에 넣습니다.
     *
     * 저자와 출처를 책에서 채워 주므로, 사용자는 문장과 쪽수만 적으면 됩니다.
     * 적은 쪽수가 지금 읽는 쪽보다 뒤면 진도도 함께 옮겨 줍니다. 뽑았다는 것은 거기까지 읽었다는 뜻입니다.
     */
    /**
     * 공유로 담은 책 글귀를 그 책의 진도·독후감과 잇습니다([AiSortProposal.linkProgress]·[AiSortProposal.addToReview]).
     *
     * 진도가 나아가면 [updateBookProgress]가 독후감 붙이기와 읽은 날 남기기까지 한 번에 합니다(진도 기록 창과 같은 길).
     * 진도가 그대로면 독후감에만 `12월 3일 · 120쪽` 머리와 함께 붙입니다 — 쪽을 모르면 지금 진도 쪽을 적습니다.
     */
    suspend fun linkBookQuote(bookId: Long, body: String, page: Int, linkProgress: Boolean, addToReview: Boolean, today: LocalDate = LocalDate.now()) {
        val dao = bookDao ?: return
        val book = dao.getById(bookId) ?: return
        val target = if (book.totalPages > 0) page.coerceAtMost(book.totalPages) else page
        val note = if (addToReview) body else ""
        if (linkProgress && target > book.currentPage) {
            updateBookProgress(bookId, target, today = today, reviewNote = note)
        } else if (addToReview) {
            val entry = BookNotes.entry(today, if (page > 0) page else book.currentPage, body) ?: return
            dao.insert(book.copy(review = BookNotes.append(book.review, entry), updatedAt = System.currentTimeMillis()))
        }
    }

    /**
     * 노트(메모·아이디어·공부 노트, [NoteQuoteSources])에서 고른 문장을 새 글귀로 담고 이은 줄로 잇습니다
     * (사용자가 정함, 2026-12-14 — 메모로 시작해 같은 날 아이디어·공부 노트로 넓힘).
     *
     * 노트는 그대로 둡니다 — 종류를 바꾸면 제 칸에서 사라지고, 내가 쓴 글 전체가 남의 좋은 말처럼 돌아옵니다.
     * 지은이는 비워 둡니다(사용자가 정함). 제목은 노트 제목이라 홈 카드에서 어디서 왔는지 머리로 보입니다.
     * 같은 글귀가 이미 보관함의 글귀에 있으면 담지 않습니다 — 노트 자신과는 견주지 않습니다(통째로 고르면 늘 같으니까요).
     *
     * @return 새 글귀.
     */
    suspend fun quoteFromNote(noteId: Long, body: String, author: String = ""): ContentItemEntity = database.withTransaction {
        val note = contentItemDao.getById(noteId) ?: error("노트를 찾을 수 없습니다.")
        require(NoteQuoteSources.accepts(note.type)) { NoteQuoteSources.REJECTED }
        val text = body.trim()
        require(text.isNotBlank()) { "글귀로 담을 문장을 골라 주세요." }
        val quotes = contentItemDao.getAll().filter { it.type == ContentType.QUOTE }
        check(!SuggestedQuotes.isOwned(text, quotes)) { SuggestedQuotes.OWNED_MESSAGE }
        val id = saveContentRecord(
            ContentDraft(type = ContentType.QUOTE, title = note.title.ifBlank { text.take(40) }, body = text, author = author)
        )
        val quote = requireNotNull(contentItemDao.getById(id))
        if (recordLinkDao != null) linkRecords(RecordRef.of(note), RecordRef.of(quote))
        quote
    }

    suspend fun extractQuoteFromBook(bookId: Long, body: String, page: Int, advanceProgress: Boolean = true): ContentItemEntity {
        val dao = bookDao ?: error("책을 찾을 수 없습니다.")
        val book = dao.getById(bookId) ?: error("책을 찾을 수 없습니다.")
        val text = body.trim()
        require(text.isNotBlank()) { "뽑아낼 글귀를 입력해 주세요." }

        val quote = ContentItemEntity(
            syncId = SyncIdentity.newId(),
            updatedAt = System.currentTimeMillis(),
            type = ContentType.QUOTE,
            title = book.title,
            body = text,
            author = book.author,
            category = BOOK_CATEGORY,
            bookSyncId = book.syncId,
            bookPage = page.coerceAtLeast(0),
            createdAt = System.currentTimeMillis()
        )
        val id = contentItemDao.insert(quote)

        // 전체 쪽수로 다듬은 뒤에도 진도가 나아갈 때만 읽은 날을 남깁니다. 마지막 쪽을 넘겨 적은
        // 글귀가 진도 없는 독서로 잡히면 서버 saveBook과 다른 날을 셉니다.
        val nextPage = if (book.totalPages > 0) page.coerceAtMost(book.totalPages) else page
        if (advanceProgress && nextPage > book.currentPage) {
            updateBookProgress(bookId, nextPage)
        }
        return quote.copy(id = id)
    }

    // ---- 할 일 ----

    fun observeTodos(): Flow<List<TodoEntity>> =
        todoDao?.observeAll() ?: kotlinx.coroutines.flow.flowOf(emptyList())

    suspend fun getTodoById(id: Long): TodoEntity? = todoDao?.getById(id)

    suspend fun getPendingTodoReminders(): List<TodoEntity> = todoDao?.getPendingReminders().orEmpty()

    /** 저장한 할 일을 그대로 돌려줍니다. 부르는 쪽이 알람을 다시 걸어야 하기 때문입니다. */
    suspend fun saveTodo(draft: TodoDraft): TodoEntity {
        val dao = todoDao ?: error("할 일을 저장할 수 없습니다.")
        val title = draft.title.trim()
        require(title.isNotBlank()) { "할 일 내용을 입력해 주세요." }
        val existing = if (draft.id != 0L) dao.getById(draft.id) else null
        val todo = TodoEntity(
            id = if (draft.id == 0L) 0 else draft.id,
            syncId = existing?.syncId ?: SyncIdentity.newId(),
            updatedAt = System.currentTimeMillis(),
            title = title,
            note = draft.note.trim(),
            // 날짜가 없으면 빈 문자열입니다. 열을 null 허용으로 바꾸지 않은 것은,
            // 이미 있는 DB와 서버가 이 열을 NOT NULL로 알고 있기 때문입니다.
            dueDate = draft.dueDate?.toString().orEmpty(),
            remindAt = draft.remindAt,
            // 고칠 때 완료 상태를 잃으면 끝낸 일이 되살아난다.
            doneAt = existing?.doneAt,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            imageUris = draft.imageUris.map(String::trim).filter(String::isNotBlank).distinct(),
            // 날짜가 없으면 반복하지 않습니다. 종류·날짜가 그대로면 있던 규칙(매달 31일 같은 날)을 지킵니다.
            repeatRule = TodoRepeats.ruleFor(draft.repeat, draft.dueDate, existing),
            // 고칠 때 잃으면 끝냄을 거뒀다 다시 끝낼 때 다음 회차가 또 생깁니다.
            repeatedAt = existing?.repeatedAt
        )
        val id = dao.insert(todo)
        return todo.copy(id = if (todo.id == 0L) id else todo.id)
    }

    /**
     * 완료 표시를 뒤집고 결과를 돌려줍니다. 끝낸 일의 알람은 부르는 쪽이 지웁니다.
     *
     * 반복하는 할 일을 끝내면 **다음 회차를 새 할 일로 함께 만듭니다**(사용자가 정함, 2026-11-19 — [TodoRepeats.nextOf]).
     * 한 번 만든 뒤로는 끝냄을 거뒀다 다시 끝내도 또 만들지 않습니다([TodoEntity.repeatedAt]). 다음 회차의 알람도 부르는 쪽이
     * 겁니다.
     */
    suspend fun toggleTodoDone(
        id: Long,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TodoToggle? = database.withTransaction {
        val dao = todoDao ?: return@withTransaction null
        val existing = dao.getById(id) ?: return@withTransaction null
        val now = System.currentTimeMillis()
        if (existing.isDone) {
            val undone = existing.copy(doneAt = null, updatedAt = now)
            dao.insert(undone)
            return@withTransaction TodoToggle(undone)
        }
        val next = TodoRepeats.nextOf(existing, today, now, zoneId)?.let { made ->
            made.copy(id = dao.insert(made))
        }
        val done = existing.copy(
            doneAt = now,
            updatedAt = now,
            repeatedAt = if (next != null) now else existing.repeatedAt
        )
        dao.insert(done)
        TodoToggle(done, next)
    }

    /**
     * 반복하는 할 일을 끝낸 것을 바로 되돌립니다(스낵바의 되돌리기). 끝냄을 거두고, 그때 만든 다음 회차를 지우고 표식을 남깁니다 —
     * 표식 없이 지우면 이미 올라간 다음 회차가 서버·웹에 남습니다. 거둔 할 일을 돌려줍니다.
     */
    suspend fun undoTodoRepeat(doneId: Long, nextSyncId: String): TodoEntity? = database.withTransaction {
        val dao = todoDao ?: return@withTransaction null
        val done = dao.getById(doneId) ?: return@withTransaction null
        if (dao.deleteBySyncId(nextSyncId) > 0) recordDeletion(nextSyncId, SyncEntityType.TODO)
        val restored = done.copy(doneAt = null, repeatedAt = null, updatedAt = System.currentTimeMillis())
        dao.insert(restored)
        restored
    }

    suspend fun deleteTodo(id: Long) {
        val dao = todoDao ?: return
        val existing = dao.getById(id)
        dao.deleteById(id)
        existing?.let { recordDeletion(it.syncId, SyncEntityType.TODO) }
    }

    suspend fun getTodayRoutineCheckCount(routineId: Long): Int {
        val (start, end) = todayRange()
        return routineCheckDao.countForRange(routineId, start, end)
    }

    fun todayRangeMillis(): Pair<Long, Long> = todayRange()

    /** AI가 권한 글귀가 이미 보관함에 있는지([SuggestedQuotes]). 담는 자리에서 두 벌을 막을 때 봅니다. */
    suspend fun isQuoteOwned(quote: String): Boolean = SuggestedQuotes.isOwned(quote, contentItemDao.getAll())

    /** 글귀가 돌아오는 빈도를 바꿉니다(사용자가 정함, 2026-12-09). 동기화되도록 `updatedAt`도 올립니다. */
    suspend fun setQuoteRotation(id: Long, rotation: QuoteRotation) {
        contentItemDao.updateRotation(id, rotation, System.currentTimeMillis())
    }

    suspend fun setFavorite(id: Long, isFavorite: Boolean) {
        contentItemDao.updateFavorite(id, isFavorite, System.currentTimeMillis())
    }

    suspend fun resetViewCounts(): Int {
        return contentItemDao.resetReadCounts(System.currentTimeMillis())
    }

    suspend fun removeCategory(category: String): Int {
        // 좋아하는 것의 갈래(음식·음악…)는 글귀의 카테고리와 이름이 같아도 다른 것이라 건드리지 않습니다.
        return contentItemDao.clearCategory(category.trim(), System.currentTimeMillis(), ContentType.happyTypes)
    }

    suspend fun seedDefaultsIfNeeded() {
        if (contentItemDao.count() > 0) return

        contentItemDao.insertAll(
            listOf(
                ContentItemEntity(
                    type = ContentType.QUOTE,
                    title = "오늘의 기준",
                    body = "행동은 감정이 따라올 때까지 기다리면 늘 늦다. 감정이 흔들려도 먼저 움직이는 쪽이 결국 이긴다.",
                    author = "AppGoodWords",
                    category = "동기부여",
                    tags = listOf("시작", "행동"),
                    isFavorite = true
                ),
                ContentItemEntity(
                    type = ContentType.QUOTE,
                    title = "집중",
                    body = "중요한 일을 자주 못 하는 이유는 시간이 없어서가 아니라 우선순위가 밀려 있기 때문이다.",
                    author = "AppGoodWords",
                    category = "집중",
                    tags = listOf("우선순위", "몰입")
                ),
                ContentItemEntity(
                    type = ContentType.LINK,
                    title = "Atomic Habits Summary",
                    body = "작은 습관을 시스템으로 만드는 방법을 다시 볼 수 있는 링크",
                    author = "James Clear",
                    sourceUrl = "https://jamesclear.com/atomic-habits",
                    category = "습관",
                    tags = listOf("습관", "시스템")
                ),
                ContentItemEntity(
                    type = ContentType.VIDEO,
                    title = "How to Focus Deeply",
                    body = "집중력을 회복하는 루틴 영상",
                    sourceUrl = "https://www.youtube.com/watch?v=4O2JK_94g3Y",
                    category = "집중",
                    tags = listOf("영상", "집중")
                ),
                ContentItemEntity(
                    type = ContentType.VIDEO,
                    title = "Motivation for Consistency",
                    body = "꾸준함에 대해 자극과 동기부여를 주는 영상",
                    sourceUrl = "https://www.youtube.com/watch?v=TQMbvJNRpLE",
                    category = "동기부여",
                    tags = listOf("영상", "꾸준함")
                )
            )
        )
    }

    private fun todayRange(): Pair<Long, Long> {
        val zoneId = ZoneId.systemDefault()
        val todayStart = LocalDate.now(zoneId).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val tomorrowStart = LocalDate.now(zoneId).plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return todayStart to (tomorrowStart - 1)
    }

    companion object {
        /** 가장 오래 안 나온 항목만 뽑으면 순서가 뻔해지므로 상위 후보 몇 개 중에서 무작위로 고른다. */
        const val SURFACE_POOL_SIZE = 5

        /** 책에서 뽑은 글귀에 붙는 카테고리. 보관함에서 한데 모아 보려는 것입니다. */
        const val BOOK_CATEGORY = "독서"

        /** 글귀에서 뽑아낸 실천에 붙는 카테고리. 어디서 비롯됐는지 나중에 알아보려는 것입니다. */
        const val PRACTICE_CATEGORY = "글귀에서"
    }
}
