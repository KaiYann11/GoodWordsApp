package com.codex.appgoodwords.data

/**
 * 같은 내용인데 `syncId`만 다른 레코드를 하나로 합칩니다.
 *
 * 앱과 서버는 각자 기본 글귀를 심습니다. 그 둘은 내용이 같아도 `syncId`가 달라서,
 * 처음 서버를 붙이면 같은 글귀가 두 벌이 됩니다. 기기를 새로 깔고 붙여도 마찬가지입니다.
 *
 * 그래서 병합이 끝난 뒤 내용이 같은 것끼리 묶어 하나만 남기고, 사라진 쪽을 가리키던
 * 이력·체크·메모는 남은 쪽으로 옮겨 붙입니다. 옮기지 않으면 이력이 부모를 잃습니다.
 *
 * **이력과 체크는 합치지 않습니다.** 같은 글귀를 두 번 본 것은 진짜로 두 번 본 것입니다.
 *
 * 서버의 `deduplicate()`와 규칙이 같아야 합니다. 한쪽만 바꾸면 병합할 때마다 결과가 달라집니다.
 * 순수 함수라 기기 없이 검증할 수 있습니다.
 */
object SyncDeduplicator {
    fun deduplicate(snapshot: AppDataSnapshot): AppDataSnapshot {
        val items = resolve(snapshot.items, { it.syncId }, { it.updatedAt }, ::itemFingerprint)
        val routines = resolve(snapshot.routines, { it.syncId }, { it.updatedAt }, ::routineFingerprint)
        val diaries = resolve(snapshot.diaries, { it.syncId }, { it.updatedAt }, ::diaryFingerprint)
        val todos = resolve(snapshot.todos, { it.syncId }, { it.updatedAt }, ::todoFingerprint)
        val books = resolve(snapshot.books, { it.syncId }, { it.updatedAt }, ::bookFingerprint)
        val reports = resolve(snapshot.growthReports, { it.syncId }, { it.updatedAt }, ::reportFingerprint)
        val moodLogs = resolve(snapshot.moodLogs, { it.syncId }, { it.updatedAt }, ::moodLogFingerprint)
        val readingLogs = resolve(snapshot.bookReadingLogs, { it.syncId }, { it.updatedAt }, ::readingLogFingerprint)
        // 같은 날을 두 기기가 각각 읽었으면 걸음이 많은 쪽입니다. 나중에 읽은 쪽을 남기면, 걸음을 덜 본 기기가
        // 걸은 날을 지웁니다. 서버 `deduplicate()`와 같은 차례여야 합니다.
        val stepCounts = resolve(
            snapshot.stepCounts,
            { it.syncId },
            { it.updatedAt },
            ::stepCountFingerprint,
            winner = compareBy<StepCountEntity>({ it.steps }, { it.updatedAt }, { it.syncId })
        )
        val walks = resolve(snapshot.walks, { it.syncId }, { it.updatedAt }, ::walkFingerprint)
        val goalTimeLogs = resolve(snapshot.goalTimeLogs, { it.syncId }, { it.updatedAt }, ::goalTimeLogFingerprint)
        // 이은 줄은 두 끝을 먼저 남은 기록으로 옮긴 뒤에 견줍니다. 두 기록이 하나로 합쳐졌으면 같은 두 기록을 잇는 줄이
        // 둘이 될 수 있고, 제 자신을 잇게 된 줄은 보여 줄 것이 없어 버립니다. 서버 `deduplicate()`와 같은 차례여야 합니다.
        val survivors: Map<String, Resolution<*>> = mapOf(
            RecordKind.CONTENT_ITEM.name to items,
            RecordKind.DIARY.name to diaries,
            RecordKind.BOOK.name to books,
            RecordKind.ROUTINE.name to routines,
            RecordKind.TODO.name to todos,
            RecordKind.WALK.name to walks
        )
        val repointedLinks = snapshot.recordLinks
            .map { link ->
                link.copy(
                    fromSyncId = survivors[link.fromKind]?.survivorOf(link.fromSyncId) ?: link.fromSyncId,
                    toSyncId = survivors[link.toKind]?.survivorOf(link.toSyncId) ?: link.toSyncId
                )
            }
            .filterNot { it.fromKind == it.toKind && it.fromSyncId == it.toSyncId }
        val recordLinks = resolve(repointedLinks, { it.syncId }, { it.updatedAt }, RecordLinks::fingerprint)
        // 카드는 노트를 먼저 남은 노트로 옮긴 뒤에 견줍니다. 두 노트가 하나로 합쳐졌으면 같은 물음이 둘이 될 수 있습니다.
        // 서버 `deduplicate()`와 같은 차례여야 합니다.
        val studyCards = resolve(
            snapshot.studyCards.map { card -> card.copy(noteSyncId = items.survivorOf(card.noteSyncId)) },
            { it.syncId },
            { it.updatedAt },
            ::studyCardFingerprint
        )

        return snapshot.copy(
            items = items.kept.map { item ->
                // 사라진 책을 가리키던 글귀는 남은 책으로 옮겨 붙입니다. 안 옮기면 출처를 잃습니다.
                val withBook = if (item.bookSyncId.isBlank()) item
                else item.copy(bookSyncId = books.survivorOf(item.bookSyncId))
                // 목표에 이어 둔 루틴도 남은 루틴으로 옮깁니다. 두 루틴이 하나로 합쳐졌으면 한 번만 남깁니다.
                if (withBook.linkedRoutineSyncIds.isEmpty()) withBook
                else withBook.copy(linkedRoutineSyncIds = withBook.linkedRoutineSyncIds.map(routines::survivorOf).distinct())
            },
            // 사라진 글귀를 가리키던 루틴은 남은 글귀로 옮겨 붙입니다. 안 옮기면 출처를 잃습니다.
            routines = routines.kept.map { routine ->
                if (routine.sourceContentSyncId.isBlank()) routine
                else routine.copy(sourceContentSyncId = items.survivorOf(routine.sourceContentSyncId))
            },
            diaries = diaries.kept,
            todos = todos.kept,
            books = books.kept,
            growthReports = reports.kept,
            moodLogs = moodLogs.kept,
            stepCounts = stepCounts.kept,
            walks = walks.kept,
            // 사라진 목표를 가리키던 시간은 남은 목표로 옮겨 붙입니다. 안 옮기면 쌓은 시간이 목표를 잃습니다.
            goalTimeLogs = goalTimeLogs.kept.map { log -> log.copy(goalSyncId = items.survivorOf(log.goalSyncId)) },
            recordLinks = recordLinks.kept,
            studyCards = studyCards.kept,
            // 사라진 책을 가리키던 독서 기록은 남은 책으로 옮겨 붙입니다.
            bookReadingLogs = readingLogs.kept.map { log ->
                if (log.bookSyncId.isBlank()) log
                else log.copy(bookSyncId = books.survivorOf(log.bookSyncId))
            },
            events = snapshot.events.map { event ->
                event.copy(contentItemSyncId = items.survivorOf(event.contentItemSyncId))
            },
            routineChecks = snapshot.routineChecks.map { check ->
                check.copy(routineSyncId = routines.survivorOf(check.routineSyncId))
            },
            routineMemos = snapshot.routineMemos.map { memo ->
                memo.copy(routineSyncId = routines.survivorOf(memo.routineSyncId))
            },
            contentMemos = snapshot.contentMemos.map { memo ->
                memo.copy(contentItemSyncId = items.survivorOf(memo.contentItemSyncId))
            }
        )
    }

    /**
     * 살아남은 레코드와, 사라진 `syncId`가 어디로 갔는지를 함께 들고 있습니다.
     * 자식이 부모를 다시 찾으려면 이 표가 필요합니다.
     */
    private class Resolution<T>(
        val kept: List<T>,
        private val movedTo: Map<String, String>
    ) {
        fun survivorOf(syncId: String): String = movedTo[syncId] ?: syncId
    }

    /**
     * 내용이 같은 것끼리 묶어 최근에 손댄 쪽을 남깁니다.
     * 같은 시각이면 `syncId` 순으로 정해, 어느 기기에서 돌려도 결과가 같게 합니다.
     */
    private fun <T> resolve(
        records: List<T>,
        syncId: (T) -> String,
        updatedAt: (T) -> Long,
        fingerprint: (T) -> String,
        /** 묶음에서 남길 쪽. 대개 최근에 손댄 쪽이고, 같으면 `syncId` 순입니다. */
        winner: Comparator<T> = compareBy({ updatedAt(it) }, { syncId(it) })
    ): Resolution<T> {
        // 내용이 비어 있으면 무엇과도 같아 보이므로 묶지 않는다.
        val winnerByFingerprint = records
            .filter { fingerprint(it).isNotBlank() }
            .groupBy(fingerprint)
            .mapValues { (_, group) -> group.maxWith(winner) }

        val movedTo = mutableMapOf<String, String>()
        val kept = records.filter { record ->
            val winner = winnerByFingerprint[fingerprint(record)] ?: return@filter true
            if (syncId(record) == syncId(winner)) return@filter true
            movedTo[syncId(record)] = syncId(winner)
            false
        }

        return Resolution(kept = kept, movedTo = movedTo)
    }

    // 글만 같고 첨부가 다르면 다른 기록이다. 첨부까지 넣지 않으면
    // 글 없이 사진만 올린 두 기록이 하나로 합쳐지면서 한쪽 사진이 사라진다.
    // 행복한 순간은 그때까지 본다. 다른 날 같은 글로 적은 두 순간("가족과 저녁")은 다른 기록이다(서버와 같게).
    private fun itemFingerprint(item: ContentItemEntity): String = listOfNotNull(
        item.type.name,
        normalize(item.title),
        normalize(item.body),
        normalize(item.author),
        normalize(item.sourceUrl),
        item.imageUris.joinToString(","),
        item.videoUris.joinToString(","),
        item.createdAt.toString().takeIf { item.type == ContentType.HAPPY_MOMENT }
    ).joinToString("|")

    // 요일과 시각도 봅니다(사용자가 정함, 2026-11-17). 평일 06:30과 주말 08:00에 따로 둔 두 "기상"을 이름만 보고 합치면
    // 한쪽이 지워집니다. 서버 routineFingerprint와 같은 꼴이어야 합니다(요일은 ISO 번호, 시각은 HH:mm).
    private fun routineFingerprint(routine: RoutineEntity): String = listOf(
        normalize(routine.title),
        RoutineSchedule.isoDaysOf(routine.weekdays).joinToString(","),
        RoutineSchedule.clockText(routine.timeOfDay)
    ).joinToString("|")

    // 날씨와 기분도 함께 봅니다. 글 없이 기분만 남긴 날이 있을 수 있어서,
    // 빼면 같은 날 남긴 두 기분 중 하나가 조용히 사라집니다.
    // 종류와 답도 같은 이유로 봅니다. 같은 날 쓴 감사 일기와 반성 일기는 서로 다른 기록입니다.
    private fun diaryFingerprint(diary: DiaryEntity): String = listOf(
        diary.entryDate.trim(),
        normalize(diary.title),
        normalize(diary.body),
        diary.weather.trim(),
        diary.mood.trim(),
        // 이 앱이 모르는 종류여도 적힌 그대로 봅니다. FREE로 바꿔 보면 다른 종류끼리 합쳐집니다.
        diary.kind.trim().ifBlank { DiaryKind.FREE.name },
        // 답에도 쉼표가 들어갈 수 있어 다른 자리 표시를 씁니다. 서버 diaryFingerprint와 같아야 합니다.
        DiaryAnswers.normalize(diary.answers).joinToString(ANSWER_SEPARATOR) { normalize(it) },
        diary.imageUris.joinToString(","),
        diary.videoUris.joinToString(","),
        diary.audioUris.joinToString(",")
    ).joinToString("|")

    /**
     * 같은 책은 제목과 저자로 봅니다.
     *
     * 읽은 쪽수는 넣지 않습니다. 두 기기에서 같은 책을 각자 담으면 진도가 다른 것이 당연한데,
     * 쪽수까지 보면 서로 다른 책이 되어 목록에 같은 책이 두 벌 남습니다.
     * 진도는 최신 `updatedAt`이 이깁니다.
     */
    private fun bookFingerprint(book: BookEntity): String = listOf(
        normalize(book.title),
        normalize(book.author)
    ).joinToString("|")

    // 사진도 봅니다(보관함·일기와 같게). 같은 날 "반품하기" 둘에 영수증이 하나씩 붙어 있으면 서로 다른 할 일입니다 —
    // 빼면 하나로 합쳐지면서 한쪽 사진이 사라집니다. 반복도 봅니다(2026-11-19) — 같은 날 한 번뿐인 "월세"와 매달 "월세"는
    // 다른 할 일입니다. 휴대폰과 웹이 같은 회차를 끝내 다음 회차를 둘 다 만들면 반복까지 같아 하나로 합쳐집니다.
    // 서버 todoFingerprint와 같아야 합니다.
    private fun todoFingerprint(todo: TodoEntity): String = listOf(
        todo.dueDate.trim(),
        normalize(todo.title),
        normalize(todo.note),
        todo.imageUris.joinToString(","),
        todo.repeatRule.trim()
    ).joinToString("|")

    /**
     * 같은 기간을 두고 받은 피드백은 한 편만 남깁니다.
     *
     * 두 기기에서 같은 주를 각각 돌리면 글은 조금씩 달라도 말하는 바는 같습니다.
     * 본문까지 견주면 늘 다른 것이 되어 쌓이기만 하므로 기간과 단위로만 봅니다.
     * 서버 `reportFingerprint`와 같아야 합니다.
     */
    private fun reportFingerprint(report: GrowthReportEntity): String = listOf(
        report.period.trim(),
        report.periodStart.trim(),
        report.periodEnd.trim()
    ).joinToString("|")

    /**
     * 하루 안의 흐름을 남깁니다(사용자가 정함, 2026-10-29). 날짜·기분·생성·수정 시각까지
     * 같은 사본만 합칩니다. 생성 시각만 보면 예전에 고쳐 찍은 기록을 잃고, 분 단위로 뭉개면
     * 실제로 연달아 바뀐 기분을 잃습니다. 서버 `moodLogFingerprint`와 판정·승자가 같아야 합니다.
     */
    private fun moodLogFingerprint(log: MoodLogEntity): String = listOf(
        log.entryDate.trim(), log.mood.trim(), log.createdAt, log.updatedAt
    ).joinToString("|")

    /**
     * 하루에 책 하나당 하나입니다. 읽은 쪽수는 견주지 않습니다.
     *
     * 두 기기에서 같은 날 같은 책을 적으면 쪽수가 서로 다르기 마련인데, 그것까지 견주면
     * 둘 다 남아 그날 읽은 쪽수가 겹쳐 세집니다. 서버 `readingLogFingerprint`와 같아야 합니다.
     */
    private fun readingLogFingerprint(log: BookReadingLogEntity): String =
        log.bookSyncId.trim() + "|" + log.readDate.trim()

    /** 하루에 하나입니다. 서버 `stepCountFingerprint`와 같아야 합니다. */
    private fun stepCountFingerprint(count: StepCountEntity): String = count.date.trim()

    /**
     * 시작한 순간(밀리초)이 같으면 같은 걷기입니다. 두 걷기가 같은 밀리초에 시작할 일은 없고, 같은 걷기를
     * 다른 `syncId`로 다시 올려도(예전 설치의 백업 등) 한 번만 남습니다. 서버 `walkFingerprint`와 같아야 합니다.
     */
    private fun walkFingerprint(walk: WalkEntity): String =
        if (walk.startedAt > 0L) walk.startedAt.toString() else ""

    /**
     * 같은 목표에 같은 순간(밀리초) 남긴 시간이면 같은 기록입니다. 같은 기록을 다른 `syncId`로 다시 올려도(예전 설치의
     * 백업 등) 한 번만 셉니다 — 두 번 세면 들인 시간이 부풀어 보입니다. 서버 `goalTimeLogFingerprint`와 같아야 합니다.
     */
    private fun goalTimeLogFingerprint(log: GoalTimeLogEntity): String =
        if (log.goalSyncId.isBlank() || log.loggedAt <= 0L) "" else log.goalSyncId.trim() + "|" + log.loggedAt

    /**
     * 같은 노트에 같은 물음이면 같은 카드입니다(띄어쓰기·대소문자만 다른 것도). 같은 카드를 다른 `syncId`로 다시 올려도
     * (예전 설치의 백업 등) 한 장만 남습니다. 서버 `studyCardFingerprint`와 같아야 합니다.
     */
    private fun studyCardFingerprint(card: StudyCardEntity): String =
        if (card.noteSyncId.isBlank() || card.question.isBlank()) "" else card.noteSyncId.trim() + "|" + normalize(card.question)

    /** 띄어쓰기와 대소문자만 다른 것도 같은 내용으로 봅니다. */
    private fun normalize(value: String): String = value.trim().lowercase().replace(WHITESPACE, " ")

    private val WHITESPACE = Regex("\\s+")

    /**
     * 답과 답 사이를 잇는 표시. 답에는 쉼표도 줄바꿈도 들어가므로 글자가 아닌 것을 씁니다.
     * 서버 `answerSeparator`와 같은 값이어야 지문이 어긋나지 않습니다.
     */
    private const val ANSWER_SEPARATOR = "\u001F"
}
