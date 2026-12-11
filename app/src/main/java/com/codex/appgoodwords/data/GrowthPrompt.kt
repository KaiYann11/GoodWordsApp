package com.codex.appgoodwords.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * AI에게 건넬 내 기록 묶음.
 *
 * 원본을 그대로 보내지 않습니다. 스무 날치 일기와 수백 건의 체크를 다 실으면 값도 비싸고,
 * 무엇보다 필요 이상으로 많은 것이 밖으로 나갑니다. 여기서 한 번 줄이고 나갑니다.
 */
data class GrowthDigest(
    val period: ReportPeriod,
    val from: LocalDate,
    val to: LocalDate,
    val routineLines: List<String>,
    val todoLines: List<String>,
    val diaryLines: List<String>,
    val quoteLines: List<String>,
    val bookLines: List<String>,
    /**
     * 이 기간에 글귀·링크·영상에 적은 메모 — 글귀 이름과 메모 한 줄씩(사용자가 정함, 2026-12-11).
     * **적은 날이 기간 안인 것만 싣습니다.** 하루 돌아보기에는 그날 적은 메모만 갑니다("하루돌아보기시 그날 작성된 메모만").
     * 목표의 되새긴 기록·개념의 AI 설명처럼 내 기록에 붙은 메모는 싣지 않습니다([GrowthPrompt.memoLines]).
     */
    val memoLines: List<String> = emptyList(),
    /**
     * 날마다의 걸음 수와 기록한 걷기. **숫자만 담습니다**(사용자가 정함, 2026-11-07 — 위치·경로는 AI에 보내지 않음).
     * 지나온 길을 받지도 않으므로([Walking.factLine]) 실수로 실을 수도 없습니다.
     */
    val walkLines: List<String> = emptyList(),
    /**
     * 이미 담아 둔 글귀.
     *
     * 추천을 받으려고 보내는 것이 아니라 **빼 달라고** 보냅니다. 기록만 보여 주면 모델은
     * 거기 있던 글귀를 그대로 돌려줍니다. 내가 쓴 것을 내가 추천받는 셈이 됩니다.
     */
    val ownedQuoteLines: List<String> = emptyList(),
    /** DayMood가 정한 그날의 기분. 일기와 찍은 기분이 다를 때도 마지막 누름을 따릅니다. */
    val moodLines: List<String> = emptyList(),
    /**
     * 내가 가려는 방향 — 이상향·목표·롤모델([GrowthPrompt.directionLines]). 켜지 않았으면 빈 목록입니다.
     *
     * **[isEmpty]에는 세지 않습니다.** 방향만 있고 이 기간에 한 일이 없으면 돌아볼 것이 없습니다.
     */
    val directionLines: List<String> = emptyList(),
    /**
     * 지난번에 권해 받은 것.
     *
     * 없으면 빈 목록입니다. **[isEmpty]에는 세지 않습니다.** 이것만 있고 이 기간에 한 일이
     * 없으면 돌아볼 것이 없는 것입니다. 지난 조언만 들고 다시 물으면 같은 말이 돌아옵니다.
     */
    val previousAdviceLines: List<String> = emptyList(),
    /** 그 조언을 받은 날. 언제 한 말인지 알아야 "그 뒤로 어땠는지"를 셀 수 있습니다. */
    val previousAdviceOn: LocalDate? = null,
    val previousAdvicePeriod: ReportPeriod? = null,
    /**
     * 어제와 견준 것 — 하루 돌아보기에만 싣습니다(사용자가 정함, 2026-11-19). 어제 하루 전체와 오늘 지금까지의 한 일 수뿐이고,
     * 이름·글은 싣지 않습니다([DayComparisons.promptLines]).
     */
    val comparisonLines: List<String> = emptyList()
) {
    /** 아무것도 없으면 물어볼 것이 없습니다. 값만 나가고 빈 글이 돌아옵니다. */
    val isEmpty: Boolean
        get() = routineLines.isEmpty() &&
            todoLines.isEmpty() &&
            diaryLines.isEmpty() &&
            quoteLines.isEmpty() &&
            memoLines.isEmpty() &&
            bookLines.isEmpty() &&
            moodLines.isEmpty() &&
            walkLines.isEmpty()
}

/**
 * 복사해 둔 물음이 어느 구간의 것인지.
 *
 * 손으로 물어보는 길에서 씁니다. 앱에서 물음을 복사해 채팅창에 붙여넣고 답을 받아 오는 동안
 * 앱을 떠나 있게 되는데, 돌아와 답을 적을 때 "언제부터 언제까지를 보고 쓴 글인지"가 있어야
 * 합니다. 복사한 날짜와 기간만 남겨 두면 그때의 구간을 그대로 다시 셈할 수 있습니다.
 */
data class PendingGrowthPrompt(
    val period: ReportPeriod,
    val copiedOn: LocalDate
) {
    val from: LocalDate
        get() = copiedOn.minusDays((period.days - 1).toLong())

    val to: LocalDate
        get() = copiedOn
}

/**
 * 기록을 추려 물음을 씁니다.
 *
 * **일기 본문은 기본으로 나가지 않습니다.** 가장 사적인 글이라, 설정에서 따로 켠 사람에게만
 * 실립니다([includeDiaryBody]). 켜지 않으면 날짜·기분·날씨·글자 수만 나갑니다.
 *
 * 화면 없이 검증할 수 있도록 순수 함수로 둡니다. 무엇이 나가는지는 사용자가 보내기 전에
 * 눈으로 확인할 수 있어야 하는데, 그 미리 보기도 같은 함수를 씁니다.
 */
object GrowthPrompt {
    /** 한 갈래에서 실을 줄 수. 넘치면 값이 오르고 답도 두루뭉술해집니다. */
    private const val MAX_LINES = 30

    /** 글귀 메모 한 편의 글자 수. 생각 한 토막이면 충분하고, 길게 적은 날도 값이 불어나지 않게. */
    private const val MEMO_BODY_LIMIT = 200

    /** 메모 줄 앞에 붙이는 글귀 이름의 글자 수. 어느 글귀에 적은 것인지 알아볼 만큼만. */
    private const val MEMO_TITLE_LIMIT = 40

    /** 일기 본문을 실을 때의 한 편당 글자 수. */
    private const val DIARY_BODY_LIMIT = 400

    /** 방향은 몇 개만 있어도 충분합니다. 많이 실으면 어느 것을 향해 말할지 흐려집니다. */
    private const val MAX_DIRECTION_LINES = 12

    /** 이상향·목표·롤모델에 적어 둔 설명의 글자 수. 제목이 주인이고 설명은 뜻을 더하는 정도입니다. */
    private const val DIRECTION_BODY_LIMIT = 120

    private val WHITESPACE = Regex("\\s+")

    /**
     * 이보다 오래된 돌아보기는 "지난번"이라 부르지 않습니다.
     *
     * 석 달 전에 권한 것을 두고 "그 뒤로 어떠셨나요"라고 물으면, 이미 지나간 이야기에
     * 이번 기간의 답이 끌려갑니다.
     */
    private const val PREVIOUS_ADVICE_MAX_DAYS = 90L

    fun digest(
        period: ReportPeriod,
        today: LocalDate,
        routines: List<RoutineEntity>,
        routineChecks: List<RoutineCheckEntity>,
        todos: List<TodoEntity>,
        diaries: List<DiaryEntity>,
        items: List<ContentItemEntity>,
        events: List<ExposureEventEntity>,
        books: List<BookEntity>,
        moodLogs: List<MoodLogEntity> = emptyList(),
        includeDiaryBody: Boolean,
        /** 바로 앞에 받은 돌아보기. 없으면 null. */
        previousReport: GrowthReportEntity? = null,
        /** 이상향·목표·롤모델을 실을지([AiFeedbackSettings.includeGoals], 기본 꺼짐). */
        includeGoals: Boolean = false,
        /** 걸음 수와 걷기. 숫자만 실립니다. */
        walkRecords: WalkRecords = WalkRecords(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        /** 목표에 들인 시간. [includeGoals]일 때 시간 숫자만 실립니다([directionLines]). */
        goalTimeLogs: List<GoalTimeLogEntity> = emptyList(),
        /** 날짜별 독서. 하루 돌아보기의 [어제와 견준 것]에서 편 책의 수로만 쓰입니다. */
        readingLogs: List<BookReadingLogEntity> = emptyList(),
        /** 글귀에 적은 메모. 기간 안에 적은 것만 [memoLines]로 실립니다. */
        contentMemos: List<ContentMemoEntity> = emptyList()
    ): GrowthDigest {
        val from = today.minusDays((period.days - 1).toLong())
        val inRange = { millis: Long -> toDate(millis, zoneId).let { !it.isBefore(from) && !it.isAfter(today) } }

        val checksByRoutine = routineChecks.filter { inRange(it.checkedAt) }.groupingBy { it.routineId }.eachCount()
        val routineLines = RoutineOrder.sorted(routines).take(MAX_LINES).map { routine ->
            val count = checksByRoutine[routine.id] ?: 0
            "${routine.title}: ${count}회" + if (routine.category.isNotBlank()) " (${routine.category})" else ""
        }

        val todoLines = todos
            .filter { todo ->
                val due = runCatching { LocalDate.parse(todo.dueDate) }.getOrNull()
                due != null && !due.isBefore(from) && !due.isAfter(today)
            }
            .sortedBy { it.dueDate }
            .take(MAX_LINES)
            .map { todo -> "${todo.dueDate} ${todo.title}: ${if (todo.isDone) "완료" else "미완료"}" }

        val diaryLines = diaries
            .filter { diary ->
                val date = runCatching { LocalDate.parse(diary.entryDate) }.getOrNull()
                date != null && !date.isBefore(from) && !date.isAfter(today)
            }
            .sortedBy { it.entryDate }
            .take(MAX_LINES)
            .map { diary -> diaryLine(diary, includeDiaryBody) }

        // 읽은 글귀는 이력에서 봅니다. 담아 두기만 하고 안 읽은 것까지 세면 실제와 달라집니다.
        val itemById = items.associateBy { it.id }
        val quoteLines = events
            .filter { it.eventType == ExposureEventType.CONFIRMED && inRange(it.occurredAt) }
            .sortedByDescending { it.occurredAt }
            .distinctBy { it.contentItemSyncId.ifBlank { it.contentTitle } }
            .take(MAX_LINES)
            .map { event ->
                val category = itemById[event.contentItemId]?.category.orEmpty()
                event.contentTitle.ifBlank { "제목 없는 글귀" } + if (category.isNotBlank()) " ($category)" else ""
            }

        // 아직 정리하지 않은 글과 개인 메모는 AI 글귀 추천을 위한 제외 목록에도 보내지 않습니다.
        val ownedQuoteLines = items
            .filter { !it.type.isPersonalRecord }
            .sortedByDescending { it.updatedAt }
            .take(MAX_LINES)
            .mapNotNull { item ->
                val title = item.title.trim().ifBlank { item.body.trim().take(40) }
                title.takeIf { it.isNotBlank() }
                    ?.plus(if (item.author.isNotBlank()) " (${item.author.trim()})" else "")
            }

        val memoLines = memoLines(contentMemos, items, inRange)

        val bookLines = books
            .sortedByDescending { it.updatedAt }
            .take(MAX_LINES)
            .map { book ->
                val state = if (book.status == BookStatus.FINISHED.name) "완독" else "읽는 중 ${book.currentPage}쪽"
                "${book.title}: $state"
            }

        // 일기에 기분이 있어도 그 뒤에 찍은 것이 우선입니다. 일기 줄만 보내면 코치가 오래된
        // 기분을 그날의 기분으로 읽으므로 DayMood의 결과를 따로 명시합니다(사용자가 정함, 2026-10-29).
        val moodLines = DayMood.entriesByDate(logs = moodLogs, diaries = diaries)
            .filterKeys { !it.isBefore(from) && !it.isAfter(today) }
            .toSortedMap()
            .map { (date, entry) -> "$date ${entry.mood.label}" + if (entry.settled) "" else " (하루 안에 달라짐)" }
            .take(MAX_LINES)

        // 걸은 날은 표시해 둡니다. 걸음 수는 모자란 날을 세려는 것이 아니라 그 기간의 흐름입니다.
        val stepsByDate = Walking.stepsByDate(walkRecords)
        val walkedDays = Walking.walkedDays(walkRecords, zoneId)
        val walkLines = generateSequence(from) { it.plusDays(1) }
            .takeWhile { !it.isAfter(today) }
            .mapNotNull { date ->
                Walking.factLine(stepsByDate[date], Walking.walksOn(walkRecords, date, zoneId))
                    ?.let { "$date $it" + if (date in walkedDays) " (걸은 날)" else "" }
            }
            .toList()
            .takeLast(MAX_LINES)

        val previousOn = previousReport
            ?.let { toDate(it.createdAt, zoneId) }
            ?.takeIf { it.plusDays(PREVIOUS_ADVICE_MAX_DAYS) >= today }

        // 어제와 견준 것(사용자가 정함, 2026-11-19 — 하루 돌아보기에 싣기). 카드와 같은 셈이라 두 날 모두
        // [DayScoreCalculator.digest]에서 가져옵니다. 한 주·한 달 돌아보기에는 싣지 않습니다 — 기간이 하루가 아니면 "어제"가 없습니다.
        val comparisonLines = if (period != ReportPeriod.DAILY) emptyList() else {
            val dayOf = { date: LocalDate ->
                DayScoreCalculator.digest(
                    date = date,
                    events = events,
                    routineChecks = routineChecks,
                    todos = todos,
                    diaries = diaries,
                    moodLogs = moodLogs,
                    readingLogs = readingLogs,
                    walkRecords = walkRecords,
                    zoneId = zoneId
                )
            }
            DayComparisons.promptLines(DayComparisons.of(today = dayOf(today), yesterday = dayOf(today.minusDays(1))))
        }

        return GrowthDigest(
            period = period,
            from = from,
            to = today,
            routineLines = routineLines,
            todoLines = todoLines,
            diaryLines = diaryLines,
            quoteLines = quoteLines,
            bookLines = bookLines,
            memoLines = memoLines,
            walkLines = walkLines,
            ownedQuoteLines = ownedQuoteLines,
            moodLines = moodLines,
            directionLines = if (includeGoals) directionLines(items, routines, goalTimeLogs, today, zoneId) else emptyList(),
            previousAdviceLines = if (previousOn == null) emptyList() else previousAdvice(previousReport),
            previousAdviceOn = previousOn,
            previousAdvicePeriod = previousOn?.let { ReportPeriod.of(previousReport?.period) },
            comparisonLines = comparisonLines
        )
    }

    /**
     * 지난번 조언에서 다시 보낼 것.
     *
     * **다음 걸음과 추천 루틴만 보냅니다.** 잘한 점은 같은 칭찬을 되풀이하게 하고,
     * 가이드는 자유롭게 쓴 글이라 그때 읽은 일기가 묻어날 수 있습니다. 사용자가 그 뒤로
     * 일기 본문 보내기를 껐다면, 껐다는 뜻이 그 글을 통해 조용히 뒤집힙니다.
     * 지난번에 권한 것을 짚는 데는 이 둘이면 충분합니다.
     */
    private fun previousAdvice(report: GrowthReportEntity?): List<String> {
        if (report == null) return emptyList()
        return (report.improvements + report.suggestedRoutines)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(MAX_LINES)
    }

    /**
     * 글귀에 적은 메모 한 줄씩 — "글귀 이름: 메모".
     *
     * **기간 안에 적은 것만 갑니다**(사용자가 정함, 2026-12-11). 하루 돌아보기라면 그날 적은 메모뿐이고, 오래전 메모가
     * 오늘의 생각처럼 읽히지 않습니다. 고친 날이 아니라 **적은 날**로 셉니다 — 메모는 고치지 않고 쌓는 것입니다.
     *
     * **글귀·링크·영상([ContentType.isReadingContent])에 적은 것만 갑니다.** 같은 덧메모라도 목표의 되새긴 기록은
     * 일기만큼 사적이라 싣지 않고([directionLines]), 개념의 AI 설명은 AI가 쓴 글이라 내 생각이 아닙니다.
     * 글귀가 지워졌거나 아직 이 기기에 없으면 어느 쪽인지 알 수 없어 싣지 않습니다.
     */
    fun memoLines(
        memos: List<ContentMemoEntity>,
        items: List<ContentItemEntity>,
        inRange: (Long) -> Boolean
    ): List<String> {
        val itemById = items.associateBy { it.id }
        return memos
            .filter { inRange(it.createdAt) }
            .mapNotNull { memo ->
                val item = itemById[memo.contentItemId]?.takeIf { it.type.isReadingContent } ?: return@mapNotNull null
                val body = memo.body.trim().replace(WHITESPACE, " ").take(MEMO_BODY_LIMIT)
                if (body.isBlank()) return@mapNotNull null
                val title = item.title.trim().ifBlank { item.body.trim() }.replace(WHITESPACE, " ")
                    .ifBlank { memo.contentTitle.trim() }
                    .ifBlank { "제목 없는 글귀" }
                    .let { if (it.length > MEMO_TITLE_LIMIT) it.take(MEMO_TITLE_LIMIT) + "…" else it }
                memo.createdAt to "$title: $body"
            }
            .sortedBy { it.first }
            .takeLast(MAX_LINES)
            .map { it.second }
    }

    /**
     * 일기 한 줄.
     *
     * 본문을 싣지 않을 때도 글자 수는 남깁니다. 짧게 쓴 날과 길게 쓴 날의 차이는
     * 그 자체로 하나의 신호인데, 본문 없이도 전할 수 있습니다.
     * **제목도 본문으로 봅니다** — 한 줄 제목에 그날의 전부가 담기기도 합니다.
     *
     * 오늘의 코치([DailyCoachPrompt])도 이 함수를 씁니다. 일기가 어디까지 나가는지를
     * 정하는 자리는 하나여야 합니다. 두 곳에 적어 두면 한쪽만 고쳐졌을 때, 설정은 꺼 두었는데
     * 다른 길로 본문이 나갑니다.
     */
    fun diaryLine(diary: DiaryEntity, includeBody: Boolean): String {
        val tags = listOfNotNull(
            diary.weather.takeIf { it.isNotBlank() },
            diary.mood.takeIf { it.isNotBlank() },
            diary.kind.takeIf { it.isNotBlank() && it != DiaryKind.FREE.name }
        ).joinToString(", ")
        val head = diary.entryDate + if (tags.isNotBlank()) " [$tags]" else ""
        return if (includeBody) {
            val body = (diary.title + " " + diary.body).trim().take(DIARY_BODY_LIMIT)
            "$head $body".trim()
        } else {
            "$head 본문 ${diary.body.length}자"
        }
    }

    /**
     * 내가 가려는 방향 — 이상향·목표·롤모델 한 줄씩. **설정에서 켜야만 실립니다**([AiFeedbackSettings.includeGoals]).
     *
     * 오늘의 한마디([DailyCoachPrompt])도 이 함수를 씁니다. 무엇이 나가는지를 정하는 자리는 하나여야 합니다
     * ([diaryLine]과 같은 이유). 제목과 적어 둔 설명, 이어 둔 루틴의 이름까지만 나갑니다. **되새긴 기록(덧메모)은
     * 싣지 않습니다** — 그때그때 적은 속마음이라 일기만큼 사적입니다.
     *
     * 목표에 들인 시간은 **숫자만** 붙습니다(사용자가 정함, 2026-11-08 — "누적 시간 숫자만"). 그때 한 것(과정)의 글은
     * 되새긴 기록처럼 싣지 않습니다.
     */
    fun directionLines(
        items: List<ContentItemEntity>,
        routines: List<RoutineEntity>,
        goalTimeLogs: List<GoalTimeLogEntity> = emptyList(),
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<String> {
        val routineTitles = routines.associate { it.syncId to it.title.trim() }
        val timeByGoal = goalTimeLogs.groupBy { it.goalSyncId }
        return ContentType.goalTypes.flatMap { type ->
            val label = when (type) {
                ContentType.VISION -> "되고 싶은 나"
                ContentType.ROLE_MODEL -> "롤모델"
                else -> "목표"
            }
            items.filter { it.type == type && it.title.isNotBlank() }.sortedBy { it.createdAt }.map { item ->
                val body = item.body.trim().replace(WHITESPACE, " ").take(DIRECTION_BODY_LIMIT)
                val linked = item.linkedRoutineSyncIds.mapNotNull(routineTitles::get).filter { it.isNotBlank() }
                buildString {
                    append("$label: ${item.title.trim()}")
                    if (body.isNotBlank()) append(" — $body")
                    if (linked.isNotEmpty()) append(" (이어 둔 루틴: ${linked.joinToString(", ")})")
                    val logs = if (type == ContentType.GOAL) timeByGoal[item.syncId].orEmpty() else emptyList()
                    if (logs.isNotEmpty()) {
                        append(" · 들인 시간: 누적 ${GoalTime.format(GoalTime.total(logs))}, ")
                        append("최근 4주 ${GoalTime.format(GoalTime.recent(logs, today, zoneId))}")
                    }
                }
            }
        }.take(MAX_DIRECTION_LINES)
    }

    /** 모델에게 어떤 사람으로 답하라고 일러 주는 말. */
    fun systemPrompt(): String = buildString {
        appendLine("당신은 사용자의 습관 기록을 함께 돌아보는 한국어 코치입니다.")
        appendLine("규칙:")
        appendLine("- 기록에 있는 사실만 근거로 삼습니다. 없는 일을 지어내지 않습니다.")
        appendLine("- 다그치지 않습니다. 못 한 것을 세지 말고, 다음 한 걸음을 권합니다.")
        appendLine(
            "- [지난번에 권한 것]이 있으면 거기서부터 시작합니다. 그 뒤로 어떻게 되었는지를 " +
                "이번 기록에서 찾아 먼저 말합니다. 지켜졌으면 그렇다고 짚어 주고, 그러지 " +
                "못했으면 다그치는 대신 더 작게 쪼개어 다시 권합니다."
        )
        appendLine("- 지난번과 똑같은 말을 그대로 되풀이하지 않습니다.")
        appendLine(
            "- [글귀에 적은 메모]는 사용자가 글귀를 읽고 든 생각입니다. 있으면 그 생각을 받아 이어 줍니다. " +
                "메모를 그대로 옮겨 적거나 고쳐 주려 들지 않습니다."
        )
        appendLine(
            "- [내가 가려는 방향]이 있으면 기록을 그 방향과 이어 봅니다. 가까워진 것을 먼저 짚고, 다음 걸음도 " +
                "그쪽으로 권합니다. 방향을 숙제처럼 들이밀거나 멀다고 나무라지 않습니다."
        )
        appendLine(
            "- [어제와 견준 것]이 있으면 어제보다 늘었거나 이어 간 것을 먼저 짚습니다. 오늘 아직 적은 것을 나무라거나 " +
                "숫자 차이를 성적처럼 말하지 않습니다."
        )
        appendLine("- 존댓말로, 한 문장은 짧게 씁니다.")
        appendLine("- 반드시 아래 형식의 JSON만 출력합니다. 설명이나 코드펜스를 붙이지 않습니다.")
        appendLine("""{"strengths":["..."],"improvements":["..."],"suggestedQuote":{"text":"...","author":"..."},"suggestedRoutines":["..."],"guide":"..."}""")
        appendLine("- strengths와 improvements는 각각 1~3개, suggestedRoutines는 0~3개입니다.")
        appendLine(
            "- suggestedQuote는 오늘 곁에 둘 만한 짧은 글귀 하나입니다. **위 기록에 나온 글귀는 " +
                "권하지 않습니다.** 이미 가진 것을 되돌려 받으면 새로 만나는 것이 없습니다. " +
                "당신이 알고 있는 글귀 중에서, 이번 기간에 어울리는 것을 하나 고르세요. " +
                "인터넷을 찾아볼 필요는 없습니다."
        )
        appendLine("- 지어낸 인용이라면 author는 빈 문자열로 둡니다. 없는 사람 이름을 붙이지 않습니다.")
        append("- guide는 다음 기간을 어떻게 보내면 좋을지 두세 문장으로 적습니다.")
    }

    /** 실제로 보낼 내 기록. 설정 화면의 미리 보기도 이 글을 그대로 보여 줍니다. */
    fun userPrompt(digest: GrowthDigest): String = buildString {
        appendLine("기간: ${digest.from} ~ ${digest.to} (${digest.period.label})")
        appendLine()
        // 방향을 맨 앞에 둡니다. 무엇을 향해 가는지 알고 나서 기록을 읽어야 이어 볼 수 있습니다.
        section("내가 가려는 방향", digest.directionLines)
        // 지난 조언을 먼저 놓습니다. 기록보다 앞에 있어야 "그 뒤로 어땠는지"를 보며 읽습니다.
        if (digest.previousAdviceLines.isNotEmpty()) {
            // 손으로 부른 것은 단위가 없습니다. "직접 부름 돌아보기"는 말이 되지 않습니다.
            val label = digest.previousAdvicePeriod
                ?.takeIf { it != ReportPeriod.MANUAL }
                ?.let { " ${it.label} 돌아보기" }
                .orEmpty()
            appendLine("[지난번에 권한 것] ${digest.previousAdviceOn}$label")
            digest.previousAdviceLines.forEach { appendLine("- $it") }
            appendLine()
        }
        section("루틴 수행", digest.routineLines)
        section("할 일", digest.todoLines)
        section("일기", digest.diaryLines)
        section("그날의 기분 (찍은 것이 먼저, 마지막 기록 기준)", digest.moodLines)
        section("읽은 글귀", digest.quoteLines)
        section("글귀에 적은 메모 (이 기간에 적은 것, 글귀: 메모)", digest.memoLines)
        section("독서", digest.bookLines)
        section("걷기 (걸음 수·기록한 걷기, 숫자만)", digest.walkLines)
        section("어제와 견준 것 (어제 하루 전체 · 오늘 지금까지, 한 일의 수)", digest.comparisonLines)
        // 추천을 받으려는 것이 아니라 빼 달라는 목록입니다. 무엇에 쓰는지 제목에 적어 둡니다.
        section("이미 담아 둔 것 (추천에서 빼 주세요)", digest.ownedQuoteLines)
        if (digest.previousAdviceLines.isNotEmpty()) {
            append("지난번에 권한 것이 그 뒤로 어떻게 되었는지부터 짚고, ")
        }
        append("위 기록을 보고 형식에 맞는 JSON으로만 답해 주세요.")
    }

    /**
     * 채팅창에 그대로 붙여넣을 한 덩어리.
     *
     * 앱이 부를 때는 일러 주는 말([systemPrompt])과 내 기록([userPrompt])을 따로 실어 보냅니다.
     * 사람이 채팅창에 붙여넣을 때는 그 자리가 하나뿐이라 이어 붙입니다. **나가는 내용은 같습니다.**
     * 미리 보기도 이 글을 그대로 보여 줍니다. 보이는 것과 나가는 것이 달라지면,
     * 무엇이 밖으로 나가는지 확인할 방법이 없어집니다.
     */
    fun chatPrompt(digest: GrowthDigest): String =
        systemPrompt() + "\n\n" + userPrompt(digest)

    private fun StringBuilder.section(title: String, lines: List<String>) {
        if (lines.isEmpty()) return
        appendLine("[$title]")
        lines.forEach { appendLine("- $it") }
        appendLine()
    }

    private fun toDate(millis: Long, zoneId: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zoneId).toLocalDate()
}
