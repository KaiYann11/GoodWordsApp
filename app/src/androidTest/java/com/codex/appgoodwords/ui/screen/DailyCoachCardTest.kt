package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.codex.appgoodwords.data.DailyCoachLine
import com.codex.appgoodwords.data.DailyCoachState
import com.codex.appgoodwords.data.DailyCoachTip
import com.codex.appgoodwords.data.RoutineNudge
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 오늘의 한마디 카드.
 *
 * 홈에서 스치듯 보는 자리입니다. 그래서 두 가지를 봅니다 — **권할 것이 없으면 그 자리를
 * 비우는지**(없는 글귀·루틴 자리에 빈 칸이 생기면 카드가 늘 어수선합니다), 그리고
 * **한 번 담은 것은 다시 담지 못하게 버튼을 거두는지**(두 번 눌리면 두 벌이 생깁니다).
 */
class DailyCoachCardTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.now()

    private fun state(
        tip: DailyCoachTip? = null,
        lastError: String = "",
        quoteKept: Boolean = false,
        routineKept: Boolean = false,
        actionKept: Boolean = false
    ) = DailyCoachState(
        date = today,
        tip = tip,
        lastError = lastError,
        quoteKept = quoteKept,
        routineKept = routineKept,
        actionKept = actionKept
    )

    private fun tip(
        message: String = "물 한 컵으로 하루를 여셨네요.",
        quote: String = "",
        quoteAuthor: String = "",
        routine: String = "",
        action: String = ""
    ) = DailyCoachTip(
        message = message,
        quote = quote,
        quoteAuthor = quoteAuthor,
        routine = routine,
        action = action,
        model = "claude-opus-5",
        createdAt = System.currentTimeMillis()
    )

    @Test
    fun theWordIsWhatTheCardIsFor() {
        compose.setContent { DailyCoachCard(state = state(tip = tip())) }

        compose.onNodeWithText("물 한 컵으로 하루를 여셨네요.").assertIsDisplayed()
        compose.onNodeWithTag(dailyCoachCardTag).assertExists()
    }

    @Test
    fun nothingToRecommendLeavesNoEmptyRows() {
        compose.setContent { DailyCoachCard(state = state(tip = tip())) }

        compose.onNodeWithTag(dailyCoachQuoteTag).assertDoesNotExist()
        compose.onNodeWithTag(dailyCoachRoutineTag).assertDoesNotExist()
        compose.onNodeWithTag(dailyCoachActionTag).assertDoesNotExist()
    }

    @Test
    fun whatIsRecommendedCanBeKept() {
        var keptQuote = false
        var keptRoutine = false
        var keptAction = false
        compose.setContent {
            DailyCoachCard(
                state = state(tip = tip(quote = "작게 시작하라", quoteAuthor = "작자 미상", routine = "저녁 스트레칭", action = "자기 전 물 한 컵")),
                onKeepQuote = { keptQuote = true },
                onKeepRoutine = { keptRoutine = true },
                onKeepAction = { keptAction = true }
            )
        }

        compose.onNodeWithTag(dailyCoachQuoteTag).performClick()
        compose.onNodeWithTag(dailyCoachActionTag).performClick()
        compose.onNodeWithTag(dailyCoachRoutineTag).performClick()

        assertTrue(keptQuote)
        assertTrue(keptRoutine)
        assertTrue(keptAction)
    }

    @Test
    fun aQuoteAlreadyInTheLibraryShowsThatInsteadOfTheButton() {
        // 모델이 "이미 담은 것은 권하지 말라"를 어기고 같은 글귀를 줄 때(사용자가 정함, 2026-12-09). 단추 대신 있다고만 적습니다.
        var keptQuote = false
        compose.setContent {
            DailyCoachCard(
                state = state(tip = tip(quote = "작게 시작하라", routine = "저녁 스트레칭")),
                onKeepQuote = { keptQuote = true },
                isQuoteOwned = { quote -> quote == "작게 시작하라" }
            )
        }

        compose.onNodeWithTag(dailyCoachQuoteTag).assertDoesNotExist()
        compose.onNodeWithTag(ownedQuoteTag(dailyCoachQuoteTag)).assertIsDisplayed()
        compose.onNodeWithText(OWNED_QUOTE_LABEL).assertIsDisplayed()
        // 루틴 담기는 그대로입니다 — 글귀만 견줍니다.
        compose.onNodeWithTag(dailyCoachRoutineTag).assertIsDisplayed()
        assertTrue(!keptQuote)
    }

    @Test
    fun whatWasKeptIsNotKeptTwice() {
        // 스치듯 누르는 자리라, 버튼이 남아 있으면 같은 루틴이 두 개 생깁니다.
        compose.setContent {
            DailyCoachCard(
                state = state(
                    tip = tip(quote = "작게 시작하라", routine = "저녁 스트레칭", action = "자기 전 물 한 컵"),
                    quoteKept = true,
                    routineKept = true,
                    actionKept = true
                )
            )
        }

        compose.onNodeWithTag(dailyCoachQuoteTag).assertDoesNotExist()
        compose.onNodeWithTag(dailyCoachRoutineTag).assertDoesNotExist()
        compose.onNodeWithTag(dailyCoachActionTag).assertDoesNotExist()
        compose.onNodeWithText("보관함에 담았습니다").assertIsDisplayed()
        compose.onNodeWithText("루틴에 담았습니다").assertIsDisplayed()
    }

    @Test
    fun aMorningWithNothingInItIsNotScolded() {
        // 아직 아무것도 안 한 아침입니다. 못 했다고 말하지 않습니다.
        compose.setContent { DailyCoachCard(state = state(), hasRecordToday = false) }

        compose.onNodeWithText("오늘 한 걸음을 밟으면 그것을 보고 한마디 건네 드립니다.").assertIsDisplayed()
    }

    @Test
    fun whyItIsSilentIsSaidOnTheCard() {
        // 저절로 도는 일이라 받아 줄 화면이 없습니다. 사유가 여기 없으면 아무 데도 없습니다.
        compose.setContent { DailyCoachCard(state = state(lastError = "AI에 닿을 길이 없습니다.")) }

        compose.onNodeWithText("AI에 닿을 길이 없습니다.").assertIsDisplayed()
    }

    @Test
    fun theRoutineLineShowsWithoutAnyAiAnswer() {
        // AI에 닿지 않아도, 하루 물을 횟수를 다 썼어도 이 줄은 뜹니다. 값이 들지 않는 쪽입니다.
        compose.setContent {
            DailyCoachCard(
                state = state(),
                hasRecordToday = false,
                nudge = RoutineNudge(
                    kind = RoutineNudge.Kind.STREAK,
                    routineId = 7,
                    title = "저녁 산책",
                    streakDays = 5,
                    message = "저녁 산책이(가) 5일째 이어지고 있어요. 오늘 한 번이면 이어집니다."
                )
            )
        }

        compose.onNodeWithText("저녁 산책이(가) 5일째 이어지고 있어요. 오늘 한 번이면 이어집니다.").assertIsDisplayed()
        // 루틴 줄이 제 몫을 하므로 "한 걸음 밟으면" 같은 빈 자리 문구를 겹쳐 두지 않습니다.
        compose.onNodeWithText("오늘 한 걸음을 밟으면 그것을 보고 한마디 건네 드립니다.").assertDoesNotExist()
    }

    @Test
    fun theRoutineLineLeadsToTheRoutines() {
        var opened = false
        compose.setContent {
            DailyCoachCard(
                state = state(),
                nudge = RoutineNudge(RoutineNudge.Kind.NEXT, 7, "저녁 산책", 0, "다음 차례는 저녁 산책이에요."),
                onOpenRoutines = { opened = true }
            )
        }

        compose.onNodeWithTag(dailyCoachNudgeOpenTag).performClick()

        assertTrue(opened)
    }

    @Test
    fun aFinishedDayHasNowhereToGo() {
        compose.setContent {
            DailyCoachCard(
                state = state(),
                nudge = RoutineNudge(RoutineNudge.Kind.ALL_DONE, 0, "", 0, "오늘 루틴을 모두 밟았습니다.")
            )
        }

        compose.onNodeWithText("오늘 루틴을 모두 밟았습니다.").assertIsDisplayed()
        compose.onNodeWithTag(dailyCoachNudgeOpenTag).assertDoesNotExist()
    }

    @Test
    fun turningTheRoutineLineOffLeavesTheCardToTheAi() {
        compose.setContent { DailyCoachCard(state = state(tip = tip()), nudge = null) }

        compose.onNodeWithTag(dailyCoachNudgeTag).assertDoesNotExist()
        compose.onNodeWithText("물 한 컵으로 하루를 여셨네요.").assertIsDisplayed()
    }

    @Test
    fun askingAgainIsOneTap() {
        var asked = false
        compose.setContent { DailyCoachCard(state = state(tip = tip()), onRefresh = { asked = true }) }

        compose.onNodeWithTag(dailyCoachRefreshTag).performClick()

        assertTrue(asked)
    }

    @Test
    fun whileAskingTheButtonIsOutOfReach() {
        // 기다리는 동안 다시 눌리면 같은 물음이 두 번 나갑니다.
        compose.setContent { DailyCoachCard(state = state(tip = tip()), loading = true) }

        compose.onNodeWithTag(dailyCoachRefreshTag).assertDoesNotExist()
    }

    @Test
    fun aNewWordStandsOutAndIsMarkedSeenAfterItIsShown() {
        // 평범한 카드 하나로는 왔는지조차 몰랐습니다. 새 것은 눈에 띄게, 다 보여 준 뒤에는 거둡니다.
        var seen = 0
        compose.setContent {
            DailyCoachCard(state = state().withTip(tip(), "abc"), onSeen = { seen += 1 })
        }

        compose.onNodeWithTag(dailyCoachNewBadgeTag).assertIsDisplayed()
        // 글자가 다 써지고 잠시 보여 준 뒤에 본 것으로 적습니다.
        compose.mainClock.advanceTimeBy(6_000)
        compose.waitForIdle()
        compose.onNodeWithText("물 한 컵으로 하루를 여셨네요.").assertIsDisplayed()
        assertTrue("본 것으로 적지 않았습니다", seen == 1)
    }

    @Test
    fun aWordAlreadySeenDoesNotFlash() {
        compose.setContent { DailyCoachCard(state = state(tip = tip())) }

        compose.onNodeWithTag(dailyCoachNewBadgeTag).assertDoesNotExist()
    }

    @Test
    fun theCardSaysWhenTheNextWordComes() {
        // 정한 주기마다 온다는 것이 보여야 앱을 닫아 두고도 기다립니다. 남은 횟수는 세지 않고 다음 하나만 말합니다.
        val next = System.currentTimeMillis() + 90 * 60_000L
        compose.setContent { DailyCoachCard(state = state(tip = tip()), nextAskAt = next) }

        compose.onNodeWithTag(dailyCoachNextTag).assertIsDisplayed()
        val clock = java.time.Instant.ofEpochMilli(next).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        compose.onNodeWithText("다음 한마디 ${clock}쯤").assertIsDisplayed()
    }

    @Test
    fun aWordCanBeAnswered() {
        // 받은 한마디에 답하고 다시 답을 받습니다(사용자가 정함, 2026-10-29). 주고받는 것은 대화 화면에서 합니다.
        var opened = false
        compose.setContent { DailyCoachCard(state = state(tip = tip()), onReply = { opened = true }) }

        compose.onNodeWithText("답하기").assertIsDisplayed()
        // 주고받은 것이 없으면 마지막 한 쌍 자리를 두지 않습니다.
        compose.onNodeWithTag(dailyCoachExchangeTag).assertDoesNotExist()
        compose.onNodeWithTag(dailyCoachReplyTag).performClick()

        assertTrue(opened)
    }

    @Test
    fun withoutAWordThereIsNothingToAnswer() {
        compose.setContent { DailyCoachCard(state = state()) }

        compose.onNodeWithTag(dailyCoachReplyTag).assertDoesNotExist()
    }

    @Test
    fun theLastExchangeShowsOnTheCard() {
        val now = System.currentTimeMillis()
        val talked = state(tip = tip())
            .replied("오늘은 좀 피곤해요", now)
            .answered(
                DailyCoachLine(kind = DailyCoachLine.Kind.ANSWER, text = "그럼 5분만 쉬어 가세요.", at = now + 1),
                askedAt = now
            )
        compose.setContent { DailyCoachCard(state = talked) }

        compose.onNodeWithTag(dailyCoachExchangeTag).assertIsDisplayed()
        compose.onNodeWithText("나: 오늘은 좀 피곤해요").assertIsDisplayed()
        compose.onNodeWithText("코치: 그럼 5분만 쉬어 가세요.").assertIsDisplayed()
        compose.onNodeWithText("답하기 · 주고받은 말 2").assertIsDisplayed()
    }

    @Test
    fun theCardSaysWhileTheCoachIsWritingAndWhenItFailed() {
        val said = state(tip = tip()).replied("오늘은 좀 피곤해요", System.currentTimeMillis())
        var current by mutableStateOf(said)
        var replying by mutableStateOf(true)
        compose.setContent { DailyCoachCard(state = current, replying = replying) }

        compose.onNodeWithText("코치: 답을 쓰는 중…").assertIsDisplayed()

        current = said.withReplyError("AI 요청이 실패했습니다(502).")
        replying = false
        compose.onNodeWithText("코치: 답을 받지 못했습니다. 대화에서 다시 받을 수 있습니다.").assertIsDisplayed()
    }

    @Test
    fun aTimeAlreadyPastIsNotPromised() {
        // 인터넷이 없어 밀렸으면 지난 시각을 "다음"이라고 적지 않습니다.
        compose.setContent {
            DailyCoachCard(state = state(tip = tip()), nextAskAt = System.currentTimeMillis() - 60_000L)
        }

        compose.onNodeWithTag(dailyCoachNextTag).assertDoesNotExist()
    }
}
