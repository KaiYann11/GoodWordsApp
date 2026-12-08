package com.codex.appgoodwords.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 오늘의 한마디로 무엇이 나가는지.
 *
 * 돌아보기와 달리 하루에 여러 번 나가는 길이라, 두 가지를 못 박습니다.
 * **일기 본문은 켜지 않으면 나가지 않습니다**(돌아보기와 같은 설정, 같은 함수).
 * 그리고 **지문은 오늘 한 것으로만 만듭니다** — 시계가 섞이면 "같은 기록으로 두 번 묻지
 * 않는다"는 규칙이 통째로 무너져, 홈을 열 때마다 요금이 붙습니다.
 */
class DailyCoachPromptTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 10, 17)
    private val at = LocalTime.of(15, 12)
    private val steps = listOf(DailyStep.QUOTE, DailyStep.ROUTINE, DailyStep.DIARY)

    private val diary = DiaryEntity(
        id = 1,
        syncId = "diary-1",
        entryDate = today.toString(),
        title = "아무에게도 못 한 말",
        body = "오늘은 마음이 무거웠다. 그래도 산책은 다녀왔다.",
        weather = "RAIN",
        mood = "SAD"
    )

    @Test
    fun oldOrFutureReadingNeverBecomesTodaysReadingEvenWhenEditedToday() {
        val result = digest(
            checks = listOf(check("물 한 컵")),
            readingLogs = listOf(
                readingLog("어제 읽은 책").copy(readDate = today.minusDays(1).toString(), updatedAt = at(today)),
                readingLog("내일 기록").copy(readDate = today.plusDays(1).toString()),
                readingLog("오늘 읽은 책").copy(createdAt = at(today.minusDays(1)))
            )
        )
        assertTrue(result.doneLines.contains("독서: 「오늘 읽은 책」"))
        for (prompt in listOf(DailyCoachPrompt.userPrompt(result), DailyCoachPrompt.replyUserPrompt(result))) {
            assertFalse(prompt.contains("어제 읽은 책"))
            assertFalse(prompt.contains("내일 기록"))
            assertTrue(prompt.contains("오늘 날짜의 독서 기록이 있습니다"))
        }
    }

    @Test
    fun quotesAndEarlierCoachClaimsAreNotEvidenceOfReadingABookToday() {
        val result = digest(
            events = listOf(confirmed("책에서 가져온 글귀")),
            items = listOf(ContentItemEntity(type = ContentType.QUOTE, title = "보관한 글귀", body = "")),
            readingLogs = listOf(readingLog("어제 읽은 책").copy(readDate = today.minusDays(1).toString())),
            talk = listOf(tipLine("오늘 책을 읽으셨네요", "09:00"))
        )
        assertFalse(result.doneLines.any { it.startsWith("독서:") })
        for (prompt in listOf(DailyCoachPrompt.userPrompt(result), DailyCoachPrompt.replyUserPrompt(result))) {
            assertTrue(prompt.contains("오늘 날짜의 독서 기록이 없습니다"))
        }
        for (system in listOf(DailyCoachPrompt.systemPrompt(), DailyCoachPrompt.replySystemPrompt())) {
            assertTrue(system.contains("읽은 글귀는 책을 읽은 기록이 아닙니다"))
            assertTrue(system.contains("앞선 코치의 말도 독서 사실의 근거가 아닙니다"))
            assertTrue(system.contains("사용자가 오늘 읽었다고 직접 밝힌 말"))
        }
    }

    @Test
    fun missingReadingEvidenceDoesNotBecomeAnActivity() {
        val empty = digest(readingLogs = listOf(readingLog("어제 책").copy(readDate = today.minusDays(1).toString())))
        assertTrue(empty.isEmpty)
        assertEquals("", empty.fingerprint)
        assertTrue(empty.readingEvidenceLine.contains("독서 기록이 없습니다"))
    }

    @Test
    fun theDirectionGoesOutOnlyWhenTurnedOn() {
        // 되고 싶은 모습은 사적인 글이라 켜지 않으면 나가지 않습니다(기본 꺼짐).
        val vision = ContentItemEntity(
            id = 50, syncId = "v-1", type = ContentType.VISION, title = "아침을 지배하는 사람",
            body = "일어나자마자 물 한 컵", linkedRoutineSyncIds = listOf("r1")
        )
        val routine = RoutineEntity(id = 1, syncId = "r1", title = "물 한 컵")
        val off = DailyCoachPrompt.userPrompt(digest(routines = listOf(routine), checks = listOf(check("물 한 컵")), items = listOf(vision)))
        val on = DailyCoachPrompt.userPrompt(
            digest(routines = listOf(routine), checks = listOf(check("물 한 컵")), items = listOf(vision), includeGoals = true)
        )

        assertFalse(off.contains("내가 가려는 방향"))
        assertFalse(off.contains("아침을 지배하는 사람"))
        assertTrue(on.contains("[내가 가려는 방향]"))
        assertTrue(on.contains("되고 싶은 나: 아침을 지배하는 사람 — 일어나자마자 물 한 컵 (이어 둔 루틴: 물 한 컵)"))
    }

    @Test
    fun aChangedGoalIsNotANewRecordForToday() {
        // 목표를 고친 것은 오늘 한 일이 아닙니다. 지문이 바뀌면 같은 하루로 또 묻습니다.
        val goal = ContentItemEntity(id = 51, syncId = "g-1", type = ContentType.GOAL, title = "마라톤", body = "")
        val before = digest(checks = listOf(check("물 한 컵")), items = listOf(goal), includeGoals = true)
        val after = digest(checks = listOf(check("물 한 컵")), items = listOf(goal.copy(title = "하프 마라톤")), includeGoals = true)

        assertEquals(before.fingerprint, after.fingerprint)
    }

    @Test
    fun theDiaryStaysOnThisDeviceUnlessAsked() {
        val prompt = DailyCoachPrompt.userPrompt(digest(diaries = listOf(diary), includeDiaryBody = false))

        assertFalse(prompt, prompt.contains("마음이 무거웠다"))
        // 제목도 본문입니다. 한 줄 제목에 그날의 전부가 담기기도 합니다.
        assertFalse(prompt, prompt.contains("아무에게도 못 한 말"))
        // 날짜·기분·날씨·글자 수는 갑니다. 짧게 쓴 날과 길게 쓴 날의 차이도 신호입니다.
        assertTrue(prompt, prompt.contains("SAD"))
        assertTrue(prompt, prompt.contains("본문 ${diary.body.length}자"))
    }

    @Test
    fun turningItOnSendsTheBody() {
        val prompt = DailyCoachPrompt.userPrompt(digest(diaries = listOf(diary), includeDiaryBody = true))

        assertTrue(prompt, prompt.contains("마음이 무거웠다"))
    }

    @Test
    fun onlyTodayGoesOut() {
        val yesterday = diary.copy(id = 2, syncId = "diary-2", entryDate = today.minusDays(1).toString(), body = "어제의 글")
        val digest = digest(
            checks = listOf(check("물 한 컵")),
            diaries = listOf(diary, yesterday),
            includeDiaryBody = true
        )
        val prompt = DailyCoachPrompt.userPrompt(digest)

        assertTrue(prompt, prompt.contains("물 한 컵"))
        assertFalse(prompt, prompt.contains("어제의 글"))
    }

    @Test
    fun whatWasDoneTodayComesFromTheDayCard() {
        // 그날 카드와 같은 셈을 봅니다. 여기서 따로 세면 화면과 코치가 다른 하루를 말합니다.
        val digest = digest(
            checks = listOf(check("물 한 컵"), check("산책")),
            events = listOf(confirmed("오늘의 글귀")),
            todos = listOf(todoDone("장보기"))
        )

        assertEquals(
            listOf("루틴: 「물 한 컵」, 「산책」", "할 일: 「장보기」", "읽은 글귀: 「오늘의 글귀」"),
            digest.doneLines
        )
        assertFalse(digest.isEmpty)
    }

    @Test
    fun eachNameIsWrappedSoATitleWithCommasStaysOneBook() {
        // 쉼표로만 이으면 책 둘이 한 제목으로, 쉼표가 든 제목 하나가 여러 권으로 읽힙니다(1.16.0 검증에서 본 것).
        val digest = digest(
            checks = listOf(check("물 한 컵")),
            readingLogs = listOf(readingLog("총, 균, 쇠"), readingLog("No Pages"), readingLog("총, 균, 쇠"))
        )

        assertTrue(digest.doneLines.toString(), digest.doneLines.contains("독서: 「총, 균, 쇠」, 「No Pages」"))
        assertTrue(DailyCoachPrompt.userPrompt(digest).contains("- 독서: 「총, 균, 쇠」, 「No Pages」\n"))
    }

    @Test
    fun routinesLeftAreForPickingOneNotForScolding() {
        val digest = digest(
            routines = listOf(routine(1, "r1", "물 한 컵"), routine(2, "r2", "산책"), routine(3, "r3", "스트레칭")),
            checks = listOf(check("물 한 컵", routineId = 1, routineSyncId = "r1"))
        )

        // 밟은 것은 빠집니다. 체크는 syncId로 루틴을 찾습니다.
        assertEquals(listOf("산책", "스트레칭"), digest.restRoutines)
        // 다그치지 말라는 말이 물음에 함께 나갑니다.
        assertTrue(DailyCoachPrompt.systemPrompt().contains("못 한 것을 세지 않습니다"))
    }

    @Test
    fun theClockDoesNotChangeTheFingerprint() {
        val logs = listOf(moodLog("07:00", DiaryMood.GOOD))
        val morning = digest(checks = listOf(check("물 한 컵")), at = LocalTime.of(7, 30), moodLogs = logs)
        val evening = digest(checks = listOf(check("물 한 컵")), at = LocalTime.of(22, 10), moodLogs = logs)

        assertEquals(morning.fingerprint, evening.fingerprint)
        // 그래도 지금 몇 시인지는 나갑니다. 아침에 남은 것을 재촉하지 않으려면 알아야 합니다.
        assertTrue(DailyCoachPrompt.userPrompt(morning).contains("07:30"))
    }

    @Test
    fun doingOneMoreThingChangesTheFingerprint() {
        val before = digest(checks = listOf(check("물 한 컵")))
        val after = digest(checks = listOf(check("물 한 컵"), check("산책")))

        assertNotEquals(before.fingerprint, after.fingerprint)
    }

    @Test
    fun aDayWithNothingInItHasNoFingerprint() {
        // 빈 기록으로 물으면 누구에게나 같은 말이 돌아옵니다. 묻지 않는 쪽을 지문이 정합니다.
        val empty = digest()

        assertTrue(empty.isEmpty)
        assertEquals("", empty.fingerprint)
    }

    @Test
    fun theShortFingerprintPathMatchesTheRealOne() {
        // 화면은 짧은 길로 세고 실제로 물을 때는 긴 길로 셉니다. 둘이 다르면 다시 물을 때를
        // 놓치거나, 같은 기록을 두고 또 묻습니다.
        val checks = listOf(check("물 한 컵", routineId = 1, routineSyncId = "r1"))
        val diaries = listOf(diary)
        val moodLogs = listOf(moodLog("08:00", DiaryMood.TIRED), moodLog("12:30", DiaryMood.GOOD))
        // 긴 길에만 있는 것들(루틴 목록·보관함)은 지문에 들어가지 않습니다.
        val full = digest(
            routines = listOf(routine(1, "r1", "물 한 컵"), routine(2, "r2", "산책")),
            checks = checks,
            items = listOf(ContentItemEntity(id = 1, syncId = "i1", type = ContentType.QUOTE, title = "담아 둔 글귀", body = "")),
            diaries = diaries,
            moodLogs = moodLogs
        )

        assertEquals(
            full.fingerprint,
            DailyCoachPrompt.fingerprint(
                today = today,
                dayDigest = dayDigest(checks = checks, diaries = diaries, moodLogs = moodLogs),
                progress = progress(checks = checks, diaries = diaries),
                diaries = diaries,
                includeDiaryBody = false,
                zoneId = zone
            )
        )
    }

    @Test
    fun whatIAlreadyKeepIsSentToBeLeftOut() {
        val digest = digest(
            checks = listOf(check("물 한 컵")),
            items = listOf(ContentItemEntity(id = 1, syncId = "i1", type = ContentType.QUOTE, title = "이미 가진 글귀", body = "", author = "나"))
        )
        val prompt = DailyCoachPrompt.userPrompt(digest)

        assertTrue(prompt, prompt.contains("이미 가진 글귀 (나)"))
        assertTrue(prompt, prompt.contains("추천에서 빼 주세요"))
    }

    @Test
    fun myOwnNotesAreNotSentAsQuotesToExclude() {
        // 임시저장 글과 메모는 추천할 글귀가 아니라 제외 목록에도 보내지 않습니다.
        val digest = digest(
            checks = listOf(check("물 한 컵")),
            items = listOf(
                ContentItemEntity(id = 1, syncId = "i1", type = ContentType.MEMO, title = "내가 적어 둔 것", body = ""),
                ContentItemEntity(id = 2, syncId = "i2", type = ContentType.INBOX, title = "임시로 담은 것", body = "")
            )
        )

        assertEquals(emptyList<String>(), digest.ownedQuoteLines)
    }

    @Test
    fun thePreviewIsExactlyWhatGoesOut() {
        val digest = digest(
            checks = listOf(check("물 한 컵")),
            moodLogs = listOf(moodLog("09:00", DiaryMood.GOOD), moodLog("12:00", DiaryMood.TIRED)),
            talk = listOf(tipLine("오전 한마디", "10:00").copy(quote = "앞서 건넨 글귀"))
        )

        assertEquals(
            DailyCoachPrompt.systemPrompt() + "\n\n" + DailyCoachPrompt.userPrompt(digest),
            DailyCoachPrompt.chatPrompt(digest)
        )
    }

    @Test
    fun whatWeSaidGoesOutOnlyOnceISpoke() {
        // 코치 혼자 건넨 한마디들은 대화가 아닙니다. 앞선 짚음은 별도 목록으로 갑니다.
        val silent = digest(checks = listOf(check("물 한 컵")), talk = listOf(tipLine("물 한 컵으로 여셨네요.", "09:12")))
        assertEquals(emptyList<String>(), silent.talkLines)
        assertFalse(DailyCoachPrompt.userPrompt(silent).contains("오늘 나눈 말"))

        // 내가 한 말이 있으면 다음 한마디도 압니다(사용자가 정함, 2026-10-29).
        val talked = digest(
            checks = listOf(check("물 한 컵")),
            talk = listOf(
                tipLine("물 한 컵으로 여셨네요. 저녁엔 걸어 보세요.", "09:12", action = "저녁 산책 10분"),
                line(DailyCoachLine.Kind.REPLY, "다리가 아파서 걷기는 어려워요", "09:20"),
                line(DailyCoachLine.Kind.ANSWER, "그럼 앉아서 발목을 돌려 보세요.", "09:21")
            )
        )
        val prompt = DailyCoachPrompt.userPrompt(talked)
        assertTrue(prompt, prompt.contains("[오늘 나눈 말]"))
        assertTrue(prompt, prompt.contains("- 09:12 코치(한마디): 물 한 컵으로 여셨네요. 저녁엔 걸어 보세요. / 해 볼 일: 저녁 산책 10분"))
        assertTrue(prompt, prompt.contains("- 09:20 나: 다리가 아파서 걷기는 어려워요"))
        assertTrue(prompt, prompt.contains("- 09:21 코치: 그럼 앉아서 발목을 돌려 보세요."))
        // 마다한 것을 다시 권하지 말라는 말이 함께 나갑니다.
        assertTrue(DailyCoachPrompt.systemPrompt().contains("[오늘 나눈 말]이 있으면 그 흐름을 잇습니다"))
    }

    @Test
    fun talkingIsNotANewRecordForToday() {
        // 말을 주고받은 것은 오늘 한 일이 아닙니다. 지문이 바뀌면 답할 때마다 "기록이 바뀌었다"가 됩니다.
        val quiet = digest(checks = listOf(check("물 한 컵")))
        val talked = digest(
            checks = listOf(check("물 한 컵")),
            talk = listOf(tipLine("한마디", "09:12"), line(DailyCoachLine.Kind.REPLY, "피곤해요", "09:20"))
        )

        assertEquals(quiet.fingerprint, talked.fingerprint)
    }

    @Test
    fun theReplyPromptEndsWithWhatIJustSaid() {
        val digest = digest(
            checks = listOf(check("물 한 컵")),
            items = listOf(ContentItemEntity(id = 1, syncId = "i1", type = ContentType.QUOTE, title = "이미 가진 글귀", body = "")),
            talk = listOf(tipLine("한마디", "09:12"), line(DailyCoachLine.Kind.REPLY, "오늘은 좀 피곤해요", "09:20"))
        )
        val prompt = DailyCoachPrompt.replyUserPrompt(digest)

        assertTrue(prompt, prompt.contains("[오늘 한 것]"))
        assertEquals("- 09:20 나: 오늘은 좀 피곤해요", digest.talkLines.last().let { "- $it" })
        assertTrue(prompt, prompt.trimEnd().endsWith("방금 들은 말에 이어 형식에 맞는 JSON으로만 답해 주세요."))
        // 답할 때는 글귀를 권하지 않습니다. 빼 달라는 목록을 보낼 일이 없습니다.
        assertFalse(prompt, prompt.contains("이미 가진 글귀"))
    }

    @Test
    fun theReplyKeepsTheSameDiaryRule() {
        // 무엇이 나가는지는 한마디와 같은 설정이 정합니다. 답할 때라고 일기 본문이 따라가지 않습니다.
        val digest = digest(
            diaries = listOf(diary),
            includeDiaryBody = false,
            talk = listOf(tipLine("한마디", "09:12"), line(DailyCoachLine.Kind.REPLY, "피곤해요", "09:20"))
        )
        val prompt = DailyCoachPrompt.replyUserPrompt(digest)

        assertFalse(prompt, prompt.contains("마음이 무거웠다"))
        assertFalse(prompt, prompt.contains("아무에게도 못 한 말"))
    }

    @Test
    fun theReplyAsksForAShortAnswerAndOneThingToTry() {
        val system = DailyCoachPrompt.replySystemPrompt()

        assertTrue(system, system.contains("""{"message":"...","action":"..."}"""))
        assertTrue(system, system.contains("방금 들은 말에 먼저 답합니다"))
        assertTrue(system, system.contains("세 문장을 넘기지 않습니다"))
        // 힘든 말을 들었을 때 할 일보다 마음을 먼저 받고, 위험하면 기댈 곳을 알려 줍니다.
        assertTrue(system, system.contains("109"))
    }

    @Test
    fun aLongDayOfTalkSendsOnlyTheEnd() {
        // 하루 내내 이어진 대화를 다 보내면 물을 때마다 값이 커집니다. 지금 무슨 이야기인지는 끝쪽에 있습니다.
        val talk = (0 until 30).map { index ->
            line(if (index % 2 == 0) DailyCoachLine.Kind.REPLY else DailyCoachLine.Kind.ANSWER, "말 $index", "10:%02d".format(index))
        }
        val lines = DailyCoachPrompt.talkLines(talk, zone)

        assertEquals(16, lines.size)
        assertEquals("10:29 코치: 말 29", lines.last())
        assertEquals("10:14 나: 말 14", lines.first())
    }

    @Test
    fun myLineBreaksDoNotSplitALine() {
        // 줄이 갈리면 어디까지가 한 사람의 말인지 흐려집니다.
        val lines = DailyCoachPrompt.talkLines(
            listOf(line(DailyCoachLine.Kind.REPLY, "피곤해요\n\n그래도 걷고 싶어요  \n", "09:20")),
            zone
        )

        assertEquals(listOf("09:20 나: 피곤해요 그래도 걷고 싶어요"), lines)
    }

    @Test
    fun theMoodFlowGoesOutWithTimesAndChangesTheFingerprint() {
        val morning = moodLog("08:10", DiaryMood.TIRED)
        val evening = moodLog("17:00", DiaryMood.GOOD)
        val before = digest(moodLogs = listOf(morning))
        val after = digest(moodLogs = listOf(evening, morning))
        val withYesterday = digest(moodLogs = listOf(evening, morning, morning.copy(entryDate = today.minusDays(1).toString())))
        val prompt = DailyCoachPrompt.userPrompt(after)

        assertTrue(prompt, prompt.contains("기분 흐름: 08:10 지침 → 17:00 좋음"))
        assertTrue(prompt, prompt.contains("기분: 좋음 (하루 안에 달라짐)"))
        assertNotEquals(before.fingerprint, after.fingerprint)
        assertEquals(after.fingerprint, withYesterday.fingerprint)
        assertEquals(before.fingerprint, digest(moodLogs = listOf(morning)).fingerprint)
        // 같은 기분을 나중에 다시 찍어도 새 기록입니다. 현재 기분만 지문에 넣으면 놓칩니다.
        assertNotEquals(before.fingerprint, digest(moodLogs = listOf(morning, moodLog("09:00", DiaryMood.TIRED))).fingerprint)
    }

    @Test
    fun everyTipRequestsOneQuoteEvenAtNightButActionsAreOptional() {
        val system = DailyCoachPrompt.systemPrompt()
        assertTrue(system, system.contains("quote는 늘 하나"))
        assertTrue(system, system.contains("밤에도 지금 곁에 둘 짧은 글귀"))
        assertTrue(system, system.contains("이른 아침이면 재촉하지 않고, 밤이면 새 일을 벌이게 하지 않습니다"))
        assertTrue(system, system.contains("routine·action은 권할 것이 있을 때만"))
        assertFalse(system, system.contains("quote·routine·action은"))
    }

    @Test
    fun earlierQuotesAreExcludedWithoutAnyConversationAndWithoutChangingTheFingerprint() {
        val early = tipLine("오전 조언", "08:00").copy(quote = "이미 건넨 글귀", quoteAuthor = "저자")
        val blank = tipLine("빈 글귀", "08:30")
        val old = early.copy(at = at(today.minusDays(1)), quote = "어제 글귀")
        val answer = line(DailyCoachLine.Kind.ANSWER, "답", "09:00").copy(quote = "답 속 글귀")
        // 16줄 대화 제한 바깥의 글귀도 빠지지 않습니다.
        val talk = listOf(old, early, blank, answer) + (1..20).map { tipLine("한마디 $it", "10:00").copy(quote = "글귀 $it") }
        val quiet = digest(checks = listOf(check("물 한 컵")))
        val withQuotes = digest(checks = listOf(check("물 한 컵")), talk = talk + early)
        val prompt = DailyCoachPrompt.userPrompt(withQuotes)

        assertTrue(withQuotes.talkLines.isEmpty())
        assertEquals(21, withQuotes.givenQuoteLines.size)
        assertTrue(prompt, prompt.contains("[오늘 앞서 건넨 글귀 (추천에서 빼 주세요)]"))
        assertTrue(prompt, prompt.contains("이미 건넨 글귀 (저자)"))
        assertFalse(prompt, prompt.contains("오전 조언"))
        assertFalse(prompt, prompt.contains("어제 글귀"))
        assertFalse(prompt, prompt.contains("답 속 글귀"))
        assertEquals(quiet.fingerprint, withQuotes.fingerprint)
        assertEquals("", digest(talk = talk).fingerprint)
    }

    @Test
    fun earlierTipsGoOutEvenOnASilentDayWithoutBecomingDeeds() {
        val tip = tipLine("작은 선택을 짚었던 말", "09:00", action = "창문 열기")
            .copy(routine = "아침 숨 고르기", quote = "곁에 둔 문장")
        val before = digest(checks = listOf(check("물 한 컵")))
        val after = digest(checks = listOf(check("물 한 컵")), talk = listOf(tip), askCount = 1)
        val prompt = DailyCoachPrompt.userPrompt(after)

        assertTrue(after.talkLines.isEmpty())
        assertEquals(listOf("09:00 작은 선택을 짚었던 말 / 해 볼 일: 창문 열기 / 새 루틴: 아침 숨 고르기"), after.givenTipLines)
        assertTrue(prompt.contains("[오늘 앞서 건넨 한마디]"))
        assertEquals(before.fingerprint, after.fingerprint)
        assertEquals("", digest(talk = listOf(tip)).fingerprint)
        assertNotEquals(before.angleLine, after.angleLine)
        val system = DailyCoachPrompt.systemPrompt()
        assertTrue(system.contains("다른 각도와 다른 말로"))
        assertTrue(system.contains("기록에 있는 사실만"))
        assertTrue(system.contains("두 문장을 넘기지 않습니다"))
    }

    @Test
    fun onlySixRecentTipsFromTodayGoOut() {
        val tips = (0..9).map { tipLine("앞선 말 $it", "09:%02d".format(it)) }
        val old = tipLine("어제의 짚음", "09:00").copy(at = at(today.minusDays(1)))
        val future = old.copy(at = at(today.plusDays(1)))
        val after = digest(talk = listOf(old) + tips + future + tips.last())

        assertEquals(6, after.givenTipLines.size)
        assertEquals("09:04 앞선 말 4", after.givenTipLines.first())
        assertEquals("09:09 앞선 말 9", after.givenTipLines.last())
        assertFalse(after.givenTipLines.any { it.contains("어제의 짚음") })
    }

    @Test
    fun tipsAlreadyInTheConversationAreNotSentTwice() {
        val early = tipLine("대화 바깥의 오전 짚음", "08:00")
        val latest = tipLine("대화 안의 오후 짚음", "15:00", action = "오후 해 볼 일").copy(routine = "새 루틴 이름")
        val talk = listOf(early) + (0..19).map { line(DailyCoachLine.Kind.REPLY, "내 말 $it", "10:%02d".format(it)) } + latest
        val result = digest(talk = talk)
        val prompt = DailyCoachPrompt.userPrompt(result)

        assertEquals(listOf("08:00 대화 바깥의 오전 짚음"), result.givenTipLines)
        for (text in listOf(early.text, latest.text, latest.action, latest.routine)) {
            assertEquals(text, 1, Regex(Regex.escape(text)).findAll(prompt).count())
        }
        assertEquals(16, result.talkLines.size)
    }

    @Test
    fun switchingOffEitherScopeFiltersAllPlacesThatCouldRepeatIt() {
        val safe = tipLine("안전한 말", "08:00").copy(quote = "안전한 글귀")
        val diaryTip = tipLine("일기 비밀", "09:00", action = "일기 행동").copy(
            routine = "일기 루틴", quote = "일기 인용", quoteAuthor = "일기 저자", sharing = DailyCoachSharing(true, false)
        )
        val goalTip = tipLine("목표 비밀", "10:00").copy(quote = "목표 인용", sharing = DailyCoachSharing(false, true))
        val unknown = tipLine("옛 비밀", "10:10").copy(quote = "옛 인용", sharing = DailyCoachSharing())
        val answer = line(DailyCoachLine.Kind.ANSWER, "답 속 비밀", "10:20", action = "답 속 행동")
            .copy(sharing = DailyCoachSharing(true, true))
        for (diaryOn in listOf(false, true)) for (goalsOn in listOf(false, true)) {
            for (hasReply in listOf(false, true)) {
                val talk = listOf(safe, diaryTip, goalTip, unknown, answer) +
                    if (hasReply) listOf(line(DailyCoachLine.Kind.REPLY, "내가 직접 보낸 말", "10:30")) else emptyList()
                val result = digest(talk = talk, includeDiaryBody = diaryOn, includeGoals = goalsOn)
                val prompt = DailyCoachPrompt.userPrompt(result)
                for (text in listOf("일기 비밀", "일기 행동", "일기 루틴", "일기 인용", "일기 저자")) {
                    assertEquals(text, diaryOn, prompt.contains(text))
                }
                assertEquals(goalsOn, prompt.contains("목표 비밀"))
                assertEquals(goalsOn, prompt.contains("목표 인용"))
                assertEquals(diaryOn && goalsOn, prompt.contains("옛 비밀"))
                assertEquals(diaryOn && goalsOn, prompt.contains("옛 인용"))
                val replyPrompt = DailyCoachPrompt.replyUserPrompt(result)
                assertEquals(hasReply && diaryOn && goalsOn, replyPrompt.contains("답 속 비밀"))
                assertEquals(hasReply && diaryOn, replyPrompt.contains("일기 비밀"))
                assertEquals(hasReply && goalsOn, replyPrompt.contains("목표 비밀"))
                assertTrue(prompt.contains("안전한 말"))
                assertEquals(hasReply, replyPrompt.contains("내가 직접 보낸 말"))
            }
        }
    }

    @Test
    fun theFirstAngleChangesAfterMidnightWithoutKeepingYesterdaysWords() {
        val first = DailyCoachPrompt.angleFor(today, 0)
        assertNotEquals(first, DailyCoachPrompt.angleFor(today.plusDays(1), 0))
        assertEquals(4, (0..3).map { DailyCoachPrompt.angleFor(today, it) }.distinct().size)
        assertEquals(first, DailyCoachPrompt.angleFor(today, 4))
        val stored = DailyCoachState(date = today).withTip(DailyCoachTip(message = "어제 한마디"), "same")
        val nextDay = DailyCoachJson.decode(DailyCoachJson.encode(stored)).forDate(today.plusDays(1))
        assertTrue(nextDay.conversation.isEmpty())
        assertEquals(0, nextDay.askCount)
    }

    private fun moodLog(time: String, mood: DiaryMood): MoodLogEntity {
        val timestamp = at(today, LocalTime.parse(time))
        return MoodLogEntity(syncId = "m-$time", entryDate = today.toString(), mood = mood.name, createdAt = timestamp, updatedAt = timestamp)
    }

    private fun digest(
        routines: List<RoutineEntity> = emptyList(),
        checks: List<RoutineCheckEntity> = emptyList(),
        todos: List<TodoEntity> = emptyList(),
        diaries: List<DiaryEntity> = emptyList(),
        events: List<ExposureEventEntity> = emptyList(),
        items: List<ContentItemEntity> = emptyList(),
        includeDiaryBody: Boolean = false,
        at: LocalTime = this.at,
        includeGoals: Boolean = false,
        talk: List<DailyCoachLine> = emptyList(),
        moodLogs: List<MoodLogEntity> = emptyList(),
        askCount: Int = 0,
        readingLogs: List<BookReadingLogEntity> = emptyList()
    ): DailyCoachDigest = DailyCoachPrompt.digest(
        today = today,
        at = at,
        dayDigest = dayDigest(checks, todos, diaries, events, moodLogs, readingLogs),
        progress = progress(checks, todos, diaries, events),
        routines = routines,
        todayChecks = checks,
        diaries = diaries,
        items = items,
        includeDiaryBody = includeDiaryBody,
        includeGoals = includeGoals,
        talk = talk,
        zoneId = zone,
        askCount = askCount
    )

    private fun line(kind: DailyCoachLine.Kind, text: String, time: String, action: String = "") = DailyCoachLine(
        kind = kind,
        text = text,
        action = action,
        at = at(today, LocalTime.parse(time)),
        sharing = DailyCoachSharing(false, false)
    )

    private fun tipLine(text: String, time: String, action: String = "") = line(DailyCoachLine.Kind.TIP, text, time, action)

    private fun dayDigest(
        checks: List<RoutineCheckEntity> = emptyList(),
        todos: List<TodoEntity> = emptyList(),
        diaries: List<DiaryEntity> = emptyList(),
        events: List<ExposureEventEntity> = emptyList(),
        moodLogs: List<MoodLogEntity> = emptyList(),
        readingLogs: List<BookReadingLogEntity> = emptyList()
    ): DayDigest = DayScoreCalculator.digest(
        date = today,
        events = events,
        routineChecks = checks,
        todos = todos,
        diaries = diaries,
        moodLogs = moodLogs,
        readingLogs = readingLogs,
        steps = steps,
        zoneId = zone
    )

    private fun readingLog(title: String) =
        BookReadingLogEntity(bookSyncId = "b-$title", bookTitle = title, readDate = today.toString())

    private fun progress(
        checks: List<RoutineCheckEntity> = emptyList(),
        todos: List<TodoEntity> = emptyList(),
        diaries: List<DiaryEntity> = emptyList(),
        events: List<ExposureEventEntity> = emptyList()
    ): DailyProgress = DailyLoopCalculator.build(
        events = events,
        routineChecks = checks,
        todos = todos,
        diaries = diaries,
        today = today,
        steps = steps,
        zoneId = zone
    )

    private fun at(date: LocalDate, time: LocalTime = LocalTime.NOON): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    private fun routine(id: Long, syncId: String, title: String) =
        RoutineEntity(id = id, syncId = syncId, title = title)

    private fun check(
        title: String,
        routineId: Long = 1,
        routineSyncId: String = "r1",
        checkedAt: Long = at(today)
    ) = RoutineCheckEntity(
        syncId = "c-$title",
        routineId = routineId,
        routineSyncId = routineSyncId,
        routineTitle = title,
        checkedAt = checkedAt
    )

    private fun todoDone(title: String) = TodoEntity(
        syncId = "t-$title",
        title = title,
        dueDate = today.toString(),
        doneAt = at(today)
    )

    private fun confirmed(title: String) = ExposureEventEntity(
        syncId = "e-$title",
        contentItemId = 1,
        contentItemSyncId = "i1",
        contentTitle = title,
        contentType = ContentType.QUOTE,
        eventType = ExposureEventType.CONFIRMED,
        trigger = ExposureTrigger.MANUAL_REFRESH,
        occurredAt = at(today)
    )
}
