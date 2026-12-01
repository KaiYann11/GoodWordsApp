package com.codex.appgoodwords.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 답은 그때그때 기기 기록에서 셉니다. 답 문장과 기록을 AI에 다시 보내지 않습니다. */
object AiTalkQuestions {
    /**
     * 답 위에 붙일 머리말("아침 운동 · 횟수 · 이번 주"). 답 문장("이 기간에 1번 기록했어요.")만으로는 질문이 여럿일 때 어느 답인지
     * 알 수 없습니다. 기간이 뜻에 들어 있는 질문(오늘 읽은 글귀·다음 루틴·지금 쪽)에는 기간을 붙이지 않습니다.
     */
    fun title(q: AiTalkQuestion): String {
        val kind = when (q.kind) {
            AiTalkQuestionKind.ROUTINE_COUNT -> "횟수"; AiTalkQuestionKind.ROUTINE_STREAK -> "연속"
            AiTalkQuestionKind.ROUTINE_LAST -> "마지막으로 한 날"; AiTalkQuestionKind.ROUTINE_NEXT -> "다음 루틴"
            AiTalkQuestionKind.TODO_LIST -> "할 일"; AiTalkQuestionKind.TODO_DONE_COUNT -> "끝낸 할 일"
            AiTalkQuestionKind.BOOK_PAGE -> "지금 쪽"; AiTalkQuestionKind.BOOK_READING -> "읽은 날·쪽"
            AiTalkQuestionKind.BOOK_FINISHED -> "다 읽은 책"; AiTalkQuestionKind.MOOD_DAY -> "기분"
            AiTalkQuestionKind.MOOD_TREND -> "기분 흐름"; AiTalkQuestionKind.WALK_DAYS -> "걸은 날"
            AiTalkQuestionKind.STEPS -> "걸음 수"; AiTalkQuestionKind.QUOTE_READ_TODAY -> "오늘 읽은 글귀"
            AiTalkQuestionKind.QUOTE_ADDED -> "담은 글귀"; AiTalkQuestionKind.GOAL_TIME -> "들인 시간"
            AiTalkQuestionKind.DIARY_DAYS -> "일기 쓴 날"; AiTalkQuestionKind.UNSUPPORTED -> "질문"
        }
        val timeless = q.kind in listOf(AiTalkQuestionKind.QUOTE_READ_TODAY, AiTalkQuestionKind.ROUTINE_NEXT,
            AiTalkQuestionKind.BOOK_PAGE, AiTalkQuestionKind.UNSUPPORTED)
        val period = if (timeless) "" else when (q.period) {
            "YESTERDAY" -> "어제"; "TOMORROW" -> "내일"; "THIS_WEEK" -> "이번 주"; "LAST_WEEK" -> "지난주"
            "THIS_MONTH" -> "이번 달"; "LAST_MONTH" -> "지난달"; "RECENT" -> "최근 ${q.days}일"; else -> "오늘"
        }
        return listOf(q.name, kind, period).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun range(q: AiTalkQuestion, today: LocalDate): ClosedRange<LocalDate> {
        val monday = today.with(TemporalAdjusters.previousOrSame(RoutineStatsCalculator.WEEK_ORDER.first()))
        return when (q.period) {
            "YESTERDAY" -> today.minusDays(1)..today.minusDays(1)
            "TOMORROW" -> today.plusDays(1)..today.plusDays(1)
            "THIS_WEEK" -> monday..monday.plusDays(6)
            "LAST_WEEK" -> monday.minusWeeks(1)..monday.minusDays(1)
            "THIS_MONTH" -> today.withDayOfMonth(1)..today.withDayOfMonth(today.lengthOfMonth())
            "LAST_MONTH" -> today.minusMonths(1).withDayOfMonth(1)..today.withDayOfMonth(1).minusDays(1)
            "RECENT" -> today.minusDays(q.days.coerceIn(1, 366) - 1L)..today
            else -> today..today
        }
    }
    fun answer(q: AiTalkQuestion, s: AppDataSnapshot, today: LocalDate, confirmedTodayIds: Set<Long>,
        walking: WalkRecords = WalkRecords(), zone: ZoneId = ZoneId.systemDefault()): String {
        val range = range(q, today)
        fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        fun inRange(raw: String) = AiSort.date(raw)?.let { it in range } == true
        fun count(n: Int, unit: String) = if (n == 0) "이 기간에는 아직 기록이 없어요." else "이 기간에 $n$unit 기록했어요."
        fun names(pool: List<AiTalkCandidate>): Set<String>? {
            if (q.name.isBlank()) return pool.map { it.syncId }.toSet()
            return AiTalk.candidates(q.name, pool).singleOrNull()?.let { setOf(it.syncId) }
        }
        val missing = "대상을 하나로 찾지 못했어요. 정확한 이름으로 다시 물어봐 주세요."
        return when (q.kind) {
            AiTalkQuestionKind.ROUTINE_COUNT, AiTalkQuestionKind.ROUTINE_STREAK, AiTalkQuestionKind.ROUTINE_LAST -> {
                val ids = names(s.routines.map { AiTalkCandidate(it.syncId, it.title) }) ?: return missing
                val routines = s.routines.filter { it.syncId in ids }
                val checks = if (q.kind == AiTalkQuestionKind.ROUTINE_COUNT) s.routineChecks.filter { date(it.checkedAt) in range } else s.routineChecks
                val stats = RoutineStatsCalculator.buildAll(routines, checks, today, zone)
                if (q.kind == AiTalkQuestionKind.ROUTINE_COUNT) count(stats.values.sumOf { it.totalChecks }, "번")
                else routines.joinToString("\n") { routine ->
                    val report = stats.getValue(routine.id)
                    routine.title + ": " + if (q.kind == AiTalkQuestionKind.ROUTINE_LAST)
                        (report.lastDoneDate?.let { "$it 에 기록했어요." } ?: "아직 기록이 없어요.")
                    else if (report.currentStreakDays > 0) "${report.currentStreakDays}일째 이어 왔어요." else "다음 한 번을 기록해 보세요."
                }.ifBlank { "아직 기록이 없어요." }
            }
            AiTalkQuestionKind.ROUTINE_NEXT -> RoutineNudgeCalculator.restOfToday(s.routines,
                s.routineChecks.filter { date(it.checkedAt) == today }, today).firstOrNull()?.let { "다음 하나는 ${it.title}이에요." }
                ?: "오늘의 다음 루틴이 없어요."
            AiTalkQuestionKind.TODO_LIST -> s.todos.filter { !it.isDone && inRange(it.dueDate) }.joinToString("\n") { "${it.dueDate} · ${it.title}" }
                .ifBlank { "이 기간에 적어 둔 할 일이 없어요." }
            AiTalkQuestionKind.TODO_DONE_COUNT -> count(s.todos.count { it.doneAt?.let { at -> date(at) in range } == true }, "개를 마친 것으로")
            AiTalkQuestionKind.BOOK_PAGE, AiTalkQuestionKind.BOOK_READING, AiTalkQuestionKind.BOOK_FINISHED -> {
                val ids = names(s.books.map { AiTalkCandidate(it.syncId, it.title) }) ?: return missing
                val books = s.books.filter { it.syncId in ids }
                when (q.kind) {
                    AiTalkQuestionKind.BOOK_PAGE -> books.joinToString("\n") { "${it.title} · ${it.currentPage}쪽" }.ifBlank { "아직 책 기록이 없어요." }
                    AiTalkQuestionKind.BOOK_FINISHED -> books.filter { it.status == BookStatus.FINISHED.name && it.finishedAt?.let { at -> date(at) in range } == true }
                        .joinToString("\n") { it.title }.ifBlank { "이 기간에는 아직 완독 기록이 없어요." }
                    else -> {
                        val days = books.flatMap { BookProgressCalculator.build(it, s.bookReadingLogs).days }.filter { it.date in range }
                        if (days.isEmpty()) "이 기간에는 아직 독서 기록이 없어요." else "${days.map { it.date }.distinct().size}일 읽고 ${days.sumOf { it.pagesRead }}쪽을 기록했어요."
                    }
                }
            }
            AiTalkQuestionKind.MOOD_DAY -> DayMood.byDate(s.moodLogs, s.diaries)[range.start]?.let { "${range.start} · ${it.label}" } ?: "그날은 아직 기분 기록이 없어요."
            AiTalkQuestionKind.MOOD_TREND -> {
                val counts = DayMood.byDate(s.moodLogs, s.diaries).filterKeys { it in range }.values.groupingBy { it }.eachCount()
                val max = counts.values.maxOrNull()
                if (max == null) "이 기간에는 아직 기분 기록이 없어요." else "가장 자주 남긴 기분은 ${counts.filterValues { it == max }.keys.joinToString { it.label }} (${max}일)이에요."
            }
            AiTalkQuestionKind.WALK_DAYS -> count(Walking.walkedDays(walking, zone).count { it in range }, "일 걸은 것으로")
            AiTalkQuestionKind.STEPS -> Walking.stepsByDate(walking)[range.start]?.let { "${range.start} · ${Walking.formatSteps(it)}" } ?: "그날은 아직 걸음 기록이 없어요."
            AiTalkQuestionKind.QUOTE_READ_TODAY -> count(confirmedTodayIds.size, "개의 글귀를 읽은 것으로")
            AiTalkQuestionKind.QUOTE_ADDED -> count(s.items.count { it.type == ContentType.QUOTE && date(it.createdAt) in range }, "개의 글귀를 담은 것으로")
            AiTalkQuestionKind.GOAL_TIME -> {
                val ids = names(s.items.filter { it.type == ContentType.GOAL }.map { AiTalkCandidate(it.syncId, it.title) }) ?: return missing
                val minutes = GoalTime.total(s.goalTimeLogs.filter { it.goalSyncId in ids && date(it.loggedAt) in range })
                if (minutes == 0) "이 기간에는 아직 시간 기록이 없어요." else "이 기간에 ${GoalTime.format(minutes)}을 쌓았어요."
            }
            AiTalkQuestionKind.DIARY_DAYS -> count(s.diaries.filter { inRange(it.entryDate) }.map { it.entryDate }.distinct().size, "일 일기를 쓴 것으로")
            AiTalkQuestionKind.UNSUPPORTED -> "아직 답할 수 없는 질문이에요. ‘이번 주 운동 몇 번 했어?’, ‘오늘 읽은 글귀 몇 개?’처럼 물어봐 주세요."
        }
    }
}
