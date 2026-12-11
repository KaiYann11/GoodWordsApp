package com.codex.appgoodwords.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI에게 보낼 글을 만드는 규칙입니다.
 *
 * 여기서 지키려는 것은 하나입니다. **일기 본문은 켜지 않으면 나가지 않습니다.**
 * 한번 나가면 되돌릴 수 없는 것이라, 기본값이 무심코 바뀌지 않도록 시험으로 못 박습니다.
 */
class GrowthPromptTest {
    private val today = LocalDate.of(2026, 8, 23)
    private val zone = ZoneId.of("Asia/Seoul")

    private val diary = DiaryEntity(
        id = 1,
        syncId = "diary-1",
        updatedAt = 0L,
        entryDate = "2026-08-22",
        title = "제목",
        body = "오늘은 마음이 무거웠다. 아무에게도 하지 못한 말이 있다.",
        weather = "RAIN",
        mood = "SAD",
        createdAt = 0L
    )

    @Test
    fun theDirectionIsSentOnlyWhenTurnedOnAndNeverTheReflections() {
        val model = ContentItemEntity(id = 60, syncId = "m-1", type = ContentType.ROLE_MODEL, title = "James Clear", body = "작은 습관을 쌓는 꾸준함")
        val goal = ContentItemEntity(id = 61, syncId = "g-1", type = ContentType.GOAL, title = "하프 마라톤 완주", body = "")
        val routines = listOf(RoutineEntity(id = 1, syncId = "r1", title = "아침 달리기"))
        val checks = listOf(check(1, today))

        val off = GrowthPrompt.userPrompt(digest(routines = routines, checks = checks, items = listOf(model, goal), includeDiaryBody = false))
        val on = digest(routines = routines, checks = checks, items = listOf(model, goal), includeDiaryBody = false, includeGoals = true)

        assertFalse(off.contains("내가 가려는 방향"))
        // 이상향·목표·롤모델 차례이고, 설명이 없으면 제목만입니다.
        assertEquals(listOf("목표: 하프 마라톤 완주", "롤모델: James Clear — 작은 습관을 쌓는 꾸준함"), on.directionLines)
        assertTrue(GrowthPrompt.userPrompt(on).contains("[내가 가려는 방향]"))
        // 방향만 있고 이 기간에 한 일이 없으면 돌아볼 것이 없습니다.
        assertTrue(digest(items = listOf(goal), includeDiaryBody = false, includeGoals = true).isEmpty)
    }

    @Test
    fun theDailyLookBackComparesWithYesterdayAsNumbersOnly() {
        // 사용자가 정함(2026-11-19 — 하루 돌아보기에 싣기): 어제 하루 전체와 오늘 지금까지의 한 일 수만 갑니다.
        val routines = listOf(RoutineEntity(id = 1, syncId = "r1", title = "아침 달리기"))
        val checks = listOf(
            check(1, today),
            check(1, today.minusDays(1)),
            check(1, today.minusDays(1)).copy(id = 900, syncId = "check-again")
        )

        val daily = digest(period = ReportPeriod.DAILY, routines = routines, checks = checks, diaries = listOf(diary), includeDiaryBody = false)

        assertEquals(listOf("루틴: 어제 2번 · 오늘 1번", "일기: 어제 1편 · 오늘 0편"), daily.comparisonLines)
        val prompt = GrowthPrompt.userPrompt(daily)
        assertTrue(prompt, prompt.contains("[어제와 견준 것 (어제 하루 전체 · 오늘 지금까지, 한 일의 수)]"))
        // 어제 일기는 수로만 갑니다 — 제목(본문 첫머리일 수 있음)·본문은 나가지 않습니다.
        assertFalse(prompt.contains("마음이 무거웠다"))
        assertFalse(prompt.substringAfter("[어제와 견준 것").contains(diary.title))
        // 한 주·한 달 돌아보기에는 "어제"가 없습니다.
        assertTrue(digest(period = ReportPeriod.WEEKLY, routines = routines, checks = checks, includeDiaryBody = false).comparisonLines.isEmpty())
        // 적은 것을 나무라지 말라는 규칙이 함께 갑니다.
        assertTrue(GrowthPrompt.systemPrompt().contains("[어제와 견준 것]이 있으면"))
    }

    @Test
    fun goalTimeGoesAsNumbersOnlyAndOnlyWhenGoalsAreShared() {
        // 사용자가 정함(2026-11-08): 목표를 보내기로 했을 때만 누적·최근 4주 시간이 붙고, 그때 한 것의 글은 나가지 않습니다.
        val goal = ContentItemEntity(id = 61, syncId = "g-1", type = ContentType.GOAL, title = "하프 마라톤 완주", body = "")
        val vision = ContentItemEntity(id = 62, syncId = "v-1", type = ContentType.VISION, title = "아침을 지배하는 사람", body = "")
        val logs = listOf(
            GoalTimeLogEntity(goalSyncId = "g-1", minutes = 90, note = "무릎이 아파 걷다 뛰다 했다", loggedAt = millis(today)),
            GoalTimeLogEntity(goalSyncId = "g-1", minutes = 60, note = "", loggedAt = millis(today.minusDays(40))),
            // 이상향에는 시간이 붙지 않습니다.
            GoalTimeLogEntity(goalSyncId = "v-1", minutes = 30, note = "", loggedAt = millis(today))
        )
        val checks = listOf(check(1, today))
        val routines = listOf(RoutineEntity(id = 1, syncId = "r1", title = "아침 달리기"))

        val on = digest(routines = routines, checks = checks, items = listOf(goal, vision), includeDiaryBody = false, includeGoals = true, goalTimeLogs = logs)
        val off = digest(routines = routines, checks = checks, items = listOf(goal, vision), includeDiaryBody = false, goalTimeLogs = logs)

        assertEquals(
            listOf("되고 싶은 나: 아침을 지배하는 사람", "목표: 하프 마라톤 완주 · 들인 시간: 누적 2시간 30분, 최근 4주 1시간 30분"),
            on.directionLines
        )
        assertFalse("시간 기록의 글이 나갔습니다.", GrowthPrompt.userPrompt(on).contains("무릎이 아파"))
        assertFalse(GrowthPrompt.userPrompt(off).contains("들인 시간"))
    }

    @Test
    fun theDiaryBodyStaysOnThisDeviceUnlessAsked() {
        val digest = digest(diaries = listOf(diary), includeDiaryBody = false)
        val prompt = GrowthPrompt.userPrompt(digest)

        assertFalse("일기 본문이 나갔습니다.", prompt.contains("아무에게도 하지 못한 말"))
        // 날짜와 기분은 갑니다. 짧게 쓴 날과 길게 쓴 날의 차이도 신호라 글자 수만 보냅니다.
        assertTrue(prompt, prompt.contains("2026-08-22"))
        assertTrue(prompt, prompt.contains("SAD"))
        assertTrue(prompt, prompt.contains("본문 ${diary.body.length}자"))
    }

    @Test
    fun turningItOnSendsTheBody() {
        val prompt = GrowthPrompt.userPrompt(digest(diaries = listOf(diary), includeDiaryBody = true))

        assertTrue(prompt, prompt.contains("아무에게도 하지 못한 말"))
    }

    @Test
    fun onlyRecordsInsideThePeriodAreSent() {
        val old = diary.copy(id = 2, syncId = "diary-2", entryDate = "2026-01-01", body = "지난겨울")
        val prompt = GrowthPrompt.userPrompt(
            digest(diaries = listOf(diary, old), includeDiaryBody = true)
        )

        assertTrue(prompt.contains("2026-08-22"))
        assertFalse("기간 밖 일기가 나갔습니다.", prompt.contains("지난겨울"))
    }

    @Test
    fun routineLinesCountWhatWasSteppedInThePeriod() {
        val routine = RoutineEntity(id = 1, syncId = "r1", updatedAt = 0L, title = "물 한 컵", createdAt = 0L)
        val checks = listOf(
            check(1, LocalDate.of(2026, 8, 22)),
            check(1, LocalDate.of(2026, 8, 21)),
            // 기간 밖입니다.
            check(1, LocalDate.of(2026, 7, 1))
        )

        val prompt = GrowthPrompt.userPrompt(
            digest(routines = listOf(routine), checks = checks, includeDiaryBody = false)
        )

        assertTrue(prompt, prompt.contains("물 한 컵: 2회"))
    }

    @Test
    fun anEmptyPeriodIsRecognised() {
        assertTrue(digest(includeDiaryBody = false).isEmpty)
        assertFalse(digest(diaries = listOf(diary), includeDiaryBody = false).isEmpty)
    }

    @Test
    fun theSystemPromptAsksForJsonOnly() {
        val system = GrowthPrompt.systemPrompt()

        assertTrue(system, system.contains("JSON"))
        // 다그치지 않는 것이 이 앱의 규칙입니다. 물음에도 그렇게 적어 둡니다.
        assertTrue(system, system.contains("다그치지"))
    }

    @Test
    fun lastTimesAdviceComesBackWithTheRecords() {
        // 이것이 없으면 매번 처음 만난 사람처럼 말합니다. 같은 조언을 몇 번이고 다시 받습니다.
        val prompt = GrowthPrompt.userPrompt(
            digest(previous = report(on = LocalDate.of(2026, 8, 16)), includeDiaryBody = false)
        )

        assertTrue(prompt, prompt.contains("지난번에 권한 것"))
        assertTrue(prompt, prompt.contains("자기 전 30분 폰 내려놓기"))
        assertTrue(prompt, prompt.contains("저녁 산책"))
        // 언제 한 말인지 알아야 "그 뒤로 어땠는지"를 셀 수 있습니다.
        assertTrue(prompt, prompt.contains("2026-08-16"))
    }

    @Test
    fun whatTheAiWroteFreelyDoesNotGoOutAgain() {
        // 가이드는 자유롭게 쓴 글이라 그때 읽은 일기가 묻어날 수 있습니다. 그 뒤로 일기 본문
        // 보내기를 껐다면, 껐다는 뜻이 지난 글을 통해 조용히 뒤집힙니다.
        val prompt = GrowthPrompt.userPrompt(
            digest(previous = report(on = LocalDate.of(2026, 8, 16)), includeDiaryBody = false)
        )

        assertFalse("지난 가이드가 다시 나갔습니다.", prompt.contains("마음이 무거웠다고"))
        // 잘한 점은 같은 칭찬을 되풀이하게 할 뿐입니다.
        assertFalse(prompt, prompt.contains("일기를 다섯 번 썼습니다"))
    }

    @Test
    fun adviceFromLongAgoIsNotLastTime() {
        // 석 달 전에 권한 것을 두고 "그 뒤로 어떠셨나요"라고 물으면 이번 기간의 답이 끌려갑니다.
        assertTrue(digest(previous = report(on = today.minusDays(90)), includeDiaryBody = false).previousAdviceLines.isNotEmpty())
        assertTrue(digest(previous = report(on = today.minusDays(91)), includeDiaryBody = false).previousAdviceLines.isEmpty())
    }

    @Test
    fun lastTimesAdviceAloneIsNothingToLookBackOn() {
        // 이 기간에 한 일이 없는데 지난 조언만 들고 다시 물으면 같은 말이 돌아옵니다.
        assertTrue(digest(previous = report(on = LocalDate.of(2026, 8, 16)), includeDiaryBody = false).isEmpty)
    }

    @Test
    fun theRulesTellItToPickUpWhereItLeftOff() {
        val system = GrowthPrompt.systemPrompt()

        assertTrue(system, system.contains("지난번에 권한 것"))
        // 되풀이를 막지 않으면 매주 같은 글이 옵니다.
        assertTrue(system, system.contains("되풀이"))
    }

    @Test
    fun whatIsAlreadyKeptGoesOutSoItIsNotRecommendedBack() {
        // 기록만 보여 주면 모델은 거기 있던 글귀를 그대로 돌려줍니다. 내가 쓴 것을 내가
        // 추천받는 셈이 됩니다. 무엇에 쓰는 목록인지 제목에 적어 보냅니다.
        val prompt = GrowthPrompt.userPrompt(
            digest(
                items = listOf(
                    ContentItemEntity(
                        id = 1,
                        syncId = "i1",
                        type = ContentType.QUOTE,
                        title = "오늘 할 수 있는 것부터",
                        body = "본문",
                        author = "내가"
                    )
                ),
                includeDiaryBody = false
            )
        )

        assertTrue(prompt, prompt.contains("이미 담아 둔 것 (추천에서 빼 주세요)"))
        assertTrue(prompt, prompt.contains("오늘 할 수 있는 것부터 (내가)"))
    }

    @Test
    fun theRulesSayNotToHandBackWhatIsAlreadyThere() {
        val system = GrowthPrompt.systemPrompt()

        assertTrue(system, system.contains("권하지 않습니다"))
        // 검색해 오라고 시키지 않습니다. 알고 있는 것 중에서 고르면 됩니다.
        assertTrue(system, system.contains("인터넷을 찾아볼 필요는 없습니다"))
    }

    @Test
    fun whatIsKeptAloneIsNotSomethingToLookBackOn() {
        // 담아 둔 것만 있고 이 기간에 한 일이 없으면 값만 나가고 빈 글이 돌아옵니다.
        val digest = digest(
            items = listOf(ContentItemEntity(id = 1, syncId = "i1", type = ContentType.QUOTE, title = "글귀", body = "본문")),
            includeDiaryBody = false
        )

        assertTrue(digest.ownedQuoteLines.isNotEmpty())
        assertTrue(digest.isEmpty)
    }

    @Test
    fun aWeekWithoutDiariesIsNoLongerBlank() {
        // 기분을 일기에서 뗀 이유입니다. 바빠서 일기를 못 쓴 주는 AI에게 "아무것도 안 한 주"로
        // 보였습니다. 정작 그런 주가 가장 알고 싶은 주입니다.
        val prompt = GrowthPrompt.userPrompt(
            digest(
                moodLogs = listOf(moodLog("2026-08-21", DiaryMood.TIRED)),
                includeDiaryBody = false
            )
        )

        assertTrue(prompt, prompt.contains("그날의 기분"))
        assertTrue(prompt, prompt.contains("2026-08-21 지침"))
    }

    @Test
    fun theLastTapIsSentEvenOnADiaryDay() {
        val first = moodLog("2026-08-21", DiaryMood.GOOD).copy(updatedAt = 1_000L)
        val digest = digest(
                diaries = listOf(diary.copy(entryDate = "2026-08-21", mood = "SAD")),
                moodLogs = listOf(first, first.copy(syncId = "last", mood = "TIRED", updatedAt = 2_000L)),
                includeDiaryBody = false
            )

        assertEquals(listOf("2026-08-21 지침 (하루 안에 달라짐)"), digest.moodLines)
        assertTrue(GrowthPrompt.userPrompt(digest).contains("그날의 기분 (찍은 것이 먼저, 마지막 기록 기준)"))
    }

    @Test
    fun aMoodAloneIsSomethingToLookBackOn() {
        // 기분만 찍어 둔 주도 돌아볼 것이 있습니다. 값만 나가고 빈 글이 오는 것과 다릅니다.
        assertFalse(digest(moodLogs = listOf(moodLog("2026-08-21", DiaryMood.GOOD)), includeDiaryBody = false).isEmpty)
    }

    private fun moodLog(date: String, mood: DiaryMood) = MoodLogEntity(
        syncId = "mood-$date",
        entryDate = date,
        mood = mood.name
    )

    @Test
    fun theBlockToPasteCarriesTheRulesAsWellAsTheRecords() {
        // 채팅창에는 붙여넣을 자리가 하나뿐입니다. 규칙을 빠뜨리면 읽어 낼 수 없는 답이 옵니다.
        val digest = digest(includeDiaryBody = false)
        val chat = GrowthPrompt.chatPrompt(digest)

        assertTrue(chat, chat.contains(GrowthPrompt.systemPrompt()))
        assertTrue(chat, chat.contains(GrowthPrompt.userPrompt(digest)))
    }

    @Test
    fun theCopiedPromptRemembersWhichStretchItCovered() {
        // 채팅 앱에 다녀오는 사이 앱이 꺼져도, 날짜와 기간만 있으면 구간을 그대로 다시 셉니다.
        val pending = PendingGrowthPrompt(ReportPeriod.WEEKLY, LocalDate.of(2026, 8, 23))

        assertEquals(LocalDate.of(2026, 8, 17), pending.from)
        assertEquals(LocalDate.of(2026, 8, 23), pending.to)
        assertEquals(
            digest(period = ReportPeriod.WEEKLY, includeDiaryBody = false).from,
            pending.from
        )
    }

    @Test
    fun aOneDayPromptCoversOneDay() {
        val pending = PendingGrowthPrompt(ReportPeriod.DAILY, LocalDate.of(2026, 8, 23))

        assertEquals(pending.to, pending.from)
    }

    @Test
    fun thePeriodDecidesHowFarBackToLook() {
        assertEquals(LocalDate.of(2026, 8, 23), digest(period = ReportPeriod.DAILY, includeDiaryBody = false).from)
        assertEquals(LocalDate.of(2026, 8, 17), digest(period = ReportPeriod.WEEKLY, includeDiaryBody = false).from)
        assertEquals(LocalDate.of(2026, 7, 25), digest(period = ReportPeriod.MONTHLY, includeDiaryBody = false).from)
    }

    @Test
    fun theDailyLookBackCarriesOnlyTheMemosWrittenThatDay() {
        // 사용자가 정함(2026-12-11): "하루돌아보기시 그날 작성된 메모만 보게".
        val quote = ContentItemEntity(id = 70, syncId = "q-70", type = ContentType.QUOTE, title = "", body = "천천히 가도 멈추지만 않으면 된다")
        val memos = listOf(
            memo(1, quote, "어제 적은 생각", today.minusDays(1)),
            memo(2, quote, "오늘 아침\n출근길에 다시 읽었다", today),
            memo(3, quote, "   ", today)
        )

        val daily = digest(period = ReportPeriod.DAILY, items = listOf(quote), memos = memos, includeDiaryBody = false)

        // 줄바꿈은 한 칸으로, 앞에 어느 글귀인지 붙습니다.
        assertEquals(listOf("천천히 가도 멈추지만 않으면 된다: 오늘 아침 출근길에 다시 읽었다"), daily.memoLines)
        val prompt = GrowthPrompt.userPrompt(daily)
        assertTrue(prompt, prompt.contains("[글귀에 적은 메모 (이 기간에 적은 것, 글귀: 메모)]"))
        assertFalse(prompt.contains("어제 적은 생각"))
        // 한 주 돌아보기는 그 주에 적은 것을 적은 차례로 싣습니다.
        assertEquals(
            listOf("천천히 가도 멈추지만 않으면 된다: 어제 적은 생각", "천천히 가도 멈추지만 않으면 된다: 오늘 아침 출근길에 다시 읽었다"),
            digest(period = ReportPeriod.WEEKLY, items = listOf(quote), memos = memos.reversed(), includeDiaryBody = false).memoLines
        )
        // 그날 적은 메모 하나만 있어도 돌아볼 것이 있습니다.
        assertFalse(daily.isEmpty)
        assertTrue(digest(period = ReportPeriod.DAILY, items = listOf(quote), memos = memos.take(1), includeDiaryBody = false).isEmpty)
        assertTrue(GrowthPrompt.systemPrompt().contains("[글귀에 적은 메모]는"))
    }

    @Test
    fun memosOnMyOwnRecordsStayHome() {
        // 목표의 되새긴 기록은 일기만큼 사적이고, 개념의 AI 설명은 내 생각이 아닙니다. 글귀·링크·영상에 적은 것만 갑니다.
        val link = ContentItemEntity(id = 71, syncId = "l-71", type = ContentType.LINK, title = "꾸준함에 대한 글", body = "https://example.com")
        val goal = ContentItemEntity(id = 72, syncId = "g-72", type = ContentType.GOAL, title = "하프 마라톤 완주", body = "")
        val concept = ContentItemEntity(id = 73, syncId = "c-73", type = ContentType.CONCEPT, title = "복리", body = "")
        val memos = listOf(
            memo(1, link, "나도 매일 10분부터", today),
            memo(2, goal, "무릎이 아파 속상했다", today),
            memo(3, concept, "AI 설명: 이자에 이자가 붙는 것", today),
            // 글귀가 지워졌으면 어느 쪽인지 알 수 없어 싣지 않습니다.
            ContentMemoEntity(id = 4, contentItemId = 999, contentTitle = "지운 글귀", body = "남은 메모", createdAt = millis(today))
        )

        val daily = digest(period = ReportPeriod.DAILY, items = listOf(link, goal, concept), memos = memos, includeDiaryBody = false, includeGoals = true)

        assertEquals(listOf("꾸준함에 대한 글: 나도 매일 10분부터"), daily.memoLines)
        val prompt = GrowthPrompt.userPrompt(daily)
        assertFalse(prompt.contains("무릎이 아파"))
        assertFalse(prompt.contains("이자에 이자가"))
        assertFalse(prompt.contains("남은 메모"))
    }

    @Test
    fun aLongMemoIsCutAndTheNewestThirtyAreKept() {
        val quote = ContentItemEntity(id = 74, syncId = "q-74", type = ContentType.QUOTE, title = "가".repeat(60), body = "본문")
        val long = memo(1, quote, "나".repeat(500), today)
        val line = digest(period = ReportPeriod.DAILY, items = listOf(quote), memos = listOf(long), includeDiaryBody = false).memoLines.single()
        assertEquals("가".repeat(40) + "…: " + "나".repeat(200), line)

        val many = (1..35).map { memo(it.toLong(), quote, "생각 $it", today).copy(createdAt = millis(today) + it) }
        val lines = digest(period = ReportPeriod.DAILY, items = listOf(quote), memos = many, includeDiaryBody = false).memoLines
        assertEquals(30, lines.size)
        assertTrue(lines.last().endsWith("생각 35"))
        assertTrue(lines.first().endsWith("생각 6"))
    }

    private fun memo(id: Long, item: ContentItemEntity, body: String, on: LocalDate) = ContentMemoEntity(
        id = id,
        syncId = "memo-$id",
        contentItemId = item.id,
        contentItemSyncId = item.syncId,
        contentTitle = item.title,
        body = body,
        createdAt = millis(on)
    )

    private fun digest(
        period: ReportPeriod = ReportPeriod.WEEKLY,
        routines: List<RoutineEntity> = emptyList(),
        checks: List<RoutineCheckEntity> = emptyList(),
        diaries: List<DiaryEntity> = emptyList(),
        moodLogs: List<MoodLogEntity> = emptyList(),
        items: List<ContentItemEntity> = emptyList(),
        previous: GrowthReportEntity? = null,
        includeDiaryBody: Boolean,
        includeGoals: Boolean = false,
        goalTimeLogs: List<GoalTimeLogEntity> = emptyList(),
        memos: List<ContentMemoEntity> = emptyList()
    ) = GrowthPrompt.digest(
        period = period,
        today = today,
        routines = routines,
        routineChecks = checks,
        todos = emptyList(),
        diaries = diaries,
        items = items,
        events = emptyList(),
        books = emptyList(),
        moodLogs = moodLogs,
        includeDiaryBody = includeDiaryBody,
        previousReport = previous,
        includeGoals = includeGoals,
        zoneId = zone,
        goalTimeLogs = goalTimeLogs,
        contentMemos = memos
    )

    private fun millis(date: LocalDate): Long =
        date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun report(
        on: LocalDate,
        strengths: List<String> = listOf("일기를 다섯 번 썼습니다"),
        improvements: List<String> = listOf("자기 전 30분 폰 내려놓기"),
        routines: List<String> = listOf("저녁 산책"),
        guide: String = "비가 온 날 마음이 무거웠다고 쓰셨습니다. 그런 날은 짧게 걸어 보세요."
    ) = GrowthReportEntity(
        period = ReportPeriod.WEEKLY.name,
        periodStart = on.minusDays(6).toString(),
        periodEnd = on.toString(),
        strengths = strengths,
        improvements = improvements,
        suggestedRoutines = routines,
        guide = guide,
        createdAt = millis(on)
    )

    private fun check(routineId: Long, date: LocalDate) = RoutineCheckEntity(
        id = date.dayOfYear.toLong(),
        syncId = "check-${date.dayOfYear}",
        routineId = routineId,
        routineSyncId = "r$routineId",
        routineTitle = "루틴",
        checkedAt = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    )
}
