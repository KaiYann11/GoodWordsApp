package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentMemoEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.DailyCoachState
import com.codex.appgoodwords.data.DailyCoachTip
import com.codex.appgoodwords.data.DailyProgress
import com.codex.appgoodwords.data.DailyStep
import com.codex.appgoodwords.data.FeedbackKind
import com.codex.appgoodwords.data.FeedbackNote
import com.codex.appgoodwords.data.QuoteRotation
import com.codex.appgoodwords.data.StatsCalculator
import com.codex.appgoodwords.data.StatsSummary
import com.codex.appgoodwords.data.StudyCardEntity
import com.codex.appgoodwords.data.StudyCards
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 홈.
 *
 * 맨 위는 오늘의 글귀이고(위젯·알림과 같은 것), 그 아래는 오늘 · 한마디 · 돌아보기 세 칸을 좌우로 넘깁니다.
 * 한 장에 카드 열 개가 이어져 난잡했던 것을 나눴습니다(사용자가 고름, 2026-10-28).
 */
class HomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val emptySummary: StatsSummary = StatsCalculator.build(
        events = emptyList(),
        items = emptyList(),
        routineChecks = emptyList(),
        today = LocalDate.now()
    )

    private val quoteItem = ContentItemEntity(
        id = 7L,
        type = ContentType.QUOTE,
        title = "집중",
        body = "중요한 일을 자주 못 하는 이유는 시간이 없어서가 아니라 우선순위가 밀려 있기 때문이다.",
        author = "어느 책"
    )

    private val threeSteps = DailyProgress(
        steps = DailyStep.DEFAULTS,
        doneSteps = emptySet(),
        streakDays = 0,
        bestStreakDays = 0
    )

    private val coachState = DailyCoachState(
        date = LocalDate.now(),
        tip = DailyCoachTip(message = "물 한 컵으로 하루를 여셨네요.", createdAt = 1L)
    )

    @Test
    fun theQuoteIsTheFirstThingOnHome() {
        compose.setContent { homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true)) }

        compose.onNodeWithTag(homeQuoteCardTag).assertIsDisplayed()
        compose.onNodeWithText(quoteItem.body).assertIsDisplayed()
        compose.onNodeWithText("— 어느 책").assertIsDisplayed()
        // 제목이 본문의 앞머리가 아니면 작게 얹습니다.
        compose.onNodeWithText("집중").assertIsDisplayed()
    }

    @Test
    fun theLatestMemoRidesUnderTheQuoteOnOneLine() {
        // 사용자가 정함(2026-12-11): 홈 글귀 카드에 가장 최근 메모를 한 줄 보여 주기.
        val memo = ContentMemoEntity(
            id = 3L,
            contentItemId = quoteItem.id,
            contentTitle = quoteItem.title,
            body = "오늘은 이 말이 유난히 아팠다.\n미뤄 둔 일부터 하자.",
            createdAt = System.currentTimeMillis()
        )
        var opened: ContentItemEntity? = null
        compose.setContent {
            homeScreen(
                quote = HomeQuote(item = quoteItem, hasCandidates = true),
                latestQuoteMemos = mapOf(quoteItem.id to memo),
                onOpenQuote = { opened = it }
            )
        }

        compose.onNodeWithTag(homeQuoteMemoTag, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("내 메모 · 오늘", useUnmergedTree = true).assertIsDisplayed()
        // 줄바꿈은 한 칸으로 이어 한 줄에 둡니다.
        compose.onNodeWithText("오늘은 이 말이 유난히 아팠다. 미뤄 둔 일부터 하자.", useUnmergedTree = true).assertIsDisplayed()
        // 메모 줄을 눌러도 글귀를 누른 것과 같이 상세가 열립니다.
        compose.onNodeWithTag(homeQuoteMemoTag, useUnmergedTree = true).performClick()
        assertEquals(quoteItem, opened)
    }

    @Test
    fun aQuoteWithoutMemosHasNoMemoLine() {
        val other = ContentMemoEntity(id = 4L, contentItemId = 99L, contentTitle = "다른 글귀", body = "다른 글귀의 메모")
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), latestQuoteMemos = mapOf(99L to other))
        }

        compose.onNodeWithTag(homeQuoteMemoTag, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("다른 글귀의 메모", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theStudyCardAsksBeforeItAnswers() {
        // 사용자가 정함(2026-12-11): 앞면은 물음만, 답 보기를 눌러야 답과 헷갈렸다/알았다가 나옵니다.
        val note = ContentItemEntity(id = 40L, syncId = "note-1", type = ContentType.CONCEPT, title = "TCP 연결", body = "공부한 것")
        val card = StudyCardEntity(id = 5L, syncId = "card-1", noteSyncId = "note-1", question = "연결 수립 단계는?", answer = "SYN → SYN-ACK → ACK")
        val reviews = mutableListOf<Pair<StudyCardEntity, Boolean>>()
        var opened: ContentItemEntity? = null
        compose.setContent {
            homeScreen(
                studyToday = StudyCards.Today(queue = listOf(card, card.copy(id = 6L, syncId = "card-2")), reviewedToday = 0),
                studyNoteOf = { note },
                onOpenStudyNote = { opened = it },
                onReviewStudyCard = { c, knew -> reviews += c to knew }
            )
        }

        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(homeStudyCardTag))
        compose.onNodeWithText("오늘 2장 남음").assertIsDisplayed()
        compose.onNodeWithText("연결 수립 단계는?").assertIsDisplayed()
        compose.onNodeWithTag(homeStudyAnswerTag).assertDoesNotExist()
        compose.onNodeWithTag(homeStudyKnewTag).assertDoesNotExist()

        compose.onNodeWithTag(homeStudyRevealTag).performClick()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(homeStudyKnewTag))
        compose.onNodeWithText("SYN → SYN-ACK → ACK").assertIsDisplayed()
        compose.onNodeWithTag(homeStudyKnewTag).performClick()
        // 다음 카드가 오기 전에 한 번 더 눌러도 두 번 넘기지 않습니다.
        compose.onNodeWithTag(homeStudyKnewTag).performClick()
        assertEquals(listOf(card to true), reviews)

        compose.onNodeWithTag(homeStudyNoteTag).performClick()
        assertEquals(note, opened)
    }

    @Test
    fun noCardsToSeeMeansNoStudyCardAndAFinishedDayLeavesOneLine() {
        var today by mutableStateOf(StudyCards.Today(emptyList(), reviewedToday = 0))
        compose.setContent { homeScreen(studyToday = today) }

        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(todayMoodCardTag))
        compose.onNodeWithTag(homeStudyCardTag).assertDoesNotExist()
        compose.onNodeWithTag(homeStudyDoneTag).assertDoesNotExist()

        today = StudyCards.Today(emptyList(), reviewedToday = 3)
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(homeStudyDoneTag))
        compose.onNodeWithText("오늘 공부 카드 3장을 다 봤습니다.").assertIsDisplayed()
        compose.onNodeWithTag(homeStudyCardTag).assertDoesNotExist()
    }

    @Test
    fun readingNextAndOpeningAreOneTapAway() {
        var confirmed: ContentItemEntity? = null
        var nexts = 0
        var opened: ContentItemEntity? = null
        compose.setContent {
            homeScreen(
                quote = HomeQuote(item = quoteItem, hasCandidates = true),
                onConfirmQuote = { confirmed = it },
                onNextQuote = { nexts += 1 },
                onOpenQuote = { opened = it }
            )
        }

        compose.onNodeWithTag(homeQuoteConfirmTag).performClick()
        compose.onNodeWithTag(homeQuoteNextTag).performClick()
        compose.onNodeWithTag(homeQuoteTextTag).performClick()

        assertEquals(quoteItem, confirmed)
        assertEquals(1, nexts)
        assertEquals(quoteItem, opened)
    }

    @Test
    fun aQuoteReadTodaySaysSo() {
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), quoteConfirmedToday = true)
        }

        compose.onNodeWithText("오늘 읽음").assertIsDisplayed()
        compose.onNodeWithText("읽었어요").assertIsDisplayed()
    }

    // 글귀 카드를 왼쪽으로 밀면 읽음과 다음 글귀입니다(사용자가 고른 시안, 2026-11-18).
    @Test
    fun draggingTheQuoteLeftPassesItOn() {
        val swiped = mutableListOf<ContentItemEntity>()
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), onSwipeQuote = { swiped += it })
        }

        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertEquals(listOf(quoteItem), swiped)
    }

    @Test
    fun aShortDragSpringsBackWithoutPassingItOn() {
        var swipes = 0
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), onSwipeQuote = { swipes += 1 })
        }

        // 3분의 1에 못 미치게, 천천히 밀고 놓습니다.
        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - width * 0.15f, durationMillis = 600)
        }
        compose.waitForIdle()

        assertEquals(0, swipes)
        compose.onNodeWithTag(homeQuoteSwipeHintTag).assertDoesNotExist()
        compose.onNodeWithText(quoteItem.body).assertIsDisplayed()
    }

    @Test
    fun draggingRightDoesNothing() {
        var swipes = 0
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), onSwipeQuote = { swipes += 1 })
        }

        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { swipeRight() }
        compose.waitForIdle()

        assertEquals(0, swipes)
        compose.onNodeWithTag(homeQuoteSwipeHintTag).assertDoesNotExist()
    }

    @Test
    fun theStripBehindSaysItWillReadAndMoveOn() {
        compose.setContent { homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true)) }

        dragHalfwayLeft()

        compose.onNodeWithTag(homeQuoteSwipeHintTag).assertTextContains("읽음").assertTextContains("+ 다음 글귀")
        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { up() }
    }

    @Test
    fun aQuoteReadAlreadyIsOnlyMovedOn() {
        // 읽음 단추는 다시 누르면 거두지만, 미는 것은 넘기는 몸짓입니다. 띠에도 읽음이 없습니다.
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), quoteConfirmedToday = true)
        }

        dragHalfwayLeft()

        compose.onNodeWithTag(homeQuoteSwipeHintTag).assertTextEquals("다음 글귀")
        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { up() }
    }

    @Test
    fun theNextQuoteComesInAfterASwipe() {
        val next = ContentItemEntity(
            id = 8L,
            type = ContentType.QUOTE,
            title = "",
            body = "작은 일을 꾸준히 하는 사람이 결국 멀리 간다.",
            author = "다른 책"
        )
        var quote by mutableStateOf(HomeQuote(item = quoteItem, hasCandidates = true))
        compose.setContent {
            homeScreen(quote = quote, onSwipeQuote = { quote = HomeQuote(item = next, hasCandidates = true) })
        }

        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { swipeLeft() }
        waitUntilSettled()

        compose.onNodeWithText(next.body).assertIsDisplayed()
        compose.onNodeWithText(quoteItem.body).assertDoesNotExist()
    }

    @Test
    fun aSwipedCardComesBackWhenThereIsNoOtherQuote() {
        // 넘길 다른 글귀가 없으면 같은 글귀 그대로입니다. 카드가 화면 밖에 남아 있으면 안 됩니다.
        compose.setContent { homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true)) }
        val restLeft = compose.onNodeWithTag(homeQuoteCardTag).fetchSemanticsNode().boundsInRoot.left

        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { swipeLeft() }
        waitUntilSettled()

        assertEquals(restLeft, compose.onNodeWithTag(homeQuoteCardTag).fetchSemanticsNode().boundsInRoot.left, 1f)
        compose.onNodeWithText(quoteItem.body).assertIsDisplayed()
    }

    @Test
    fun aScreenReaderGetsTheSameAsAnAction() {
        // 밀기는 화면 읽기 프로그램으로 할 수 없습니다. 글귀에 같은 일을 하는 동작이 달려 있습니다.
        val swiped = mutableListOf<ContentItemEntity>()
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), onSwipeQuote = { swiped += it })
        }

        val actions = compose.onNodeWithTag(homeQuoteTextTag).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val readAndMoveOn = actions.single { it.label == "읽음으로 적고 다음 글귀로 넘기기" }
        compose.runOnUiThread { readAndMoveOn.action() }

        assertEquals(listOf(quoteItem), swiped)
    }

    // 읽으면 보관함처럼 카드 자리에 잔물결이 번집니다(사용자가 고름, 2026-11-18). 아래 콤보 알약은 앱이 띄웁니다(ComboSnackbarTest).
    @Test
    fun readingBySwipingRipplesOverTheCard() {
        compose.setContent { homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true)) }

        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { swipeLeft() }

        compose.onNodeWithTag(homeQuoteRippleTag).assertExists()
        // 보관함 알약과 같은 때에 거둡니다.
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithTag(homeQuoteRippleTag).assertDoesNotExist()
    }

    @Test
    fun movingOnAQuoteReadAlreadyMakesNoRipple() {
        // 이미 읽은 글귀는 넘기기만 해서 새로 읽은 것이 없습니다.
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), quoteConfirmedToday = true)
        }

        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput { swipeLeft() }

        compose.onNodeWithTag(homeQuoteRippleTag).assertDoesNotExist()
    }

    @Test
    fun readingByTheButtonRipplesToo() {
        val confirmed = mutableListOf<ContentItemEntity>()
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), onConfirmQuote = { confirmed += it })
        }

        compose.onNodeWithTag(homeQuoteConfirmTag).performClick()

        compose.onNodeWithTag(homeQuoteRippleTag).assertExists()
        assertEquals(listOf(quoteItem), confirmed)
    }

    @Test
    fun takingAReadBackMakesNoRipple() {
        val confirmed = mutableListOf<ContentItemEntity>()
        compose.setContent {
            homeScreen(
                quote = HomeQuote(item = quoteItem, hasCandidates = true),
                quoteConfirmedToday = true,
                onConfirmQuote = { confirmed += it }
            )
        }

        compose.onNodeWithTag(homeQuoteConfirmTag).performClick()

        compose.onNodeWithTag(homeQuoteRippleTag).assertDoesNotExist()
        assertEquals(listOf(quoteItem), confirmed)
    }

    @Test
    fun reachingAMilestoneRipplesWider() {
        // 넷을 읽은 날 다섯째는 첫 이정표입니다. 보관함처럼 고리가 크게 번집니다(CelebrationPulse 260dp, 여느 때 200dp).
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), quotesReadToday = 4)
        }

        compose.onNodeWithTag(homeQuoteConfirmTag).performClick()

        compose.onNodeWithTag(homeQuoteRippleTag).assertWidthIsEqualTo(260.dp)
    }

    @Test
    fun anOrdinaryReadRipplesSmaller() {
        compose.setContent {
            homeScreen(quote = HomeQuote(item = quoteItem, hasCandidates = true), quotesReadToday = 1)
        }

        compose.onNodeWithTag(homeQuoteConfirmTag).performClick()

        compose.onNodeWithTag(homeQuoteRippleTag).assertWidthIsEqualTo(200.dp)
    }

    @Test
    fun anEmptyLibraryInvitesToAddAQuote() {
        var added = false
        compose.setContent {
            homeScreen(quote = HomeQuote(item = null, hasCandidates = false), onAddQuote = { added = true })
        }

        compose.onNodeWithTag(homeQuoteAddTag).assertIsDisplayed().performClick()
        assertTrue(added)
        compose.onNodeWithTag(homeQuoteConfirmTag).assertDoesNotExist()
    }

    @Test
    fun quotesHiddenByTheCategoryAreNotMistakenForAnEmptyLibrary() {
        // 담아 둔 글귀가 있는데 "담아 보세요"라고 하면 틀린 말입니다. 알림에 보낼 카테고리를 짚습니다.
        compose.setContent {
            homeScreen(quote = HomeQuote(item = null, hasCandidates = false, filteredOut = true))
        }

        compose.onNodeWithTag(homeQuoteAddTag).assertDoesNotExist()
        compose.onNode(hasText("카테고리", substring = true)).assertIsDisplayed()
    }

    @Test
    fun whileReadingNothingIsClaimed() {
        // 아직 읽는 중에 "글귀를 담아 보세요"가 잠깐 비치면, 글귀가 있는 사람도 빈 보관함으로 압니다.
        compose.setContent { homeScreen(quote = null) }

        compose.onNodeWithTag(homeQuoteCardTag).assertExists()
        compose.onNodeWithTag(homeQuoteAddTag).assertDoesNotExist()
        compose.onNodeWithTag(homeQuoteTextTag).assertDoesNotExist()
    }

    @Test
    fun todayIsTheFirstTabAndTheCoachTabOnlyExistsWhenItIsOn() {
        compose.setContent { homeScreen(dailyLoop = threeSteps) }

        compose.onNodeWithTag(homeTabTag(HomeTab.TODAY)).assertIsSelected()
        compose.onNodeWithTag(dailyLoopCardTag).assertExists()
        compose.onNodeWithTag(todayMoodCardTag).assertExists()
        // 끈 사람에게 켜 보라는 칸을 매일 띄우지 않습니다.
        compose.onNodeWithTag(homeTabTag(HomeTab.COACH)).assertDoesNotExist()
        compose.onNodeWithTag(homeTabTag(HomeTab.LOOK_BACK)).assertExists()
    }

    @Test
    fun theTabsSlideSideways() {
        compose.setContent { homeScreen(dailyLoop = threeSteps, coach = coachState) }

        compose.onNodeWithTag(homePagerTag).performTouchInput { swipeLeft() }
        compose.waitForIdle()

        compose.onNodeWithTag(homeTabTag(HomeTab.COACH)).assertIsSelected()
        compose.onNodeWithTag(dailyCoachCardTag).assertExists()
        // 넘긴 칸만 둡니다. 오늘 칸의 카드는 화면에서 빠집니다.
        compose.onNodeWithTag(dailyLoopCardTag).assertDoesNotExist()
    }

    @Test
    fun tappingATabNameOpensIt() {
        compose.setContent { homeScreen(notes = emptyList()) }

        compose.onNodeWithTag(homeTabTag(HomeTab.LOOK_BACK)).performClick()
        compose.waitForIdle()

        compose.onNodeWithTag(homeTabTag(HomeTab.LOOK_BACK)).assertIsSelected()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(feedbackCardTag))
        compose.onNodeWithTag(feedbackCardTag).assertIsDisplayed()
    }

    @Test
    fun aNewWordPutsADotOnTheCoachTab() {
        compose.setContent { homeScreen(coach = coachState.copy(tipSeen = false)) }

        compose.onNodeWithTag(homeCoachDotTag, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aWordAlreadySeenLeavesNoDot() {
        compose.setContent { homeScreen(coach = coachState) }

        compose.onNodeWithTag(homeCoachDotTag, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun overallAndRoutineStatisticsAreOnTheLookBackTab() {
        compose.setContent { homeScreen() }

        compose.onNodeWithTag(homeTabTag(HomeTab.LOOK_BACK)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("통계").assertDoesNotExist()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(homeInsightsToggleTag))
        compose.onNodeWithTag(homeInsightsToggleTag).performClick()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasText("통계"))
        compose.onNodeWithText("통계").assertIsDisplayed()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasText("달성률 - (0/0)"))
        compose.onNodeWithText("달성률 - (0/0)").assertIsDisplayed()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(homeInsightsToggleTag))
        compose.onNodeWithTag(homeInsightsToggleTag).performClick()
        compose.onNodeWithText("통계").assertDoesNotExist()
    }

    @Test
    fun theFeedbackLinesAreShownAsWritten() {
        compose.setContent {
            homeScreen(
                notes = listOf(
                    FeedbackNote("5일째 이어 가고 있습니다.", FeedbackKind.STREAK),
                    FeedbackNote("'물 한 컵'은 이레 내내 지켰습니다.", FeedbackKind.PRAISE)
                )
            )
        }

        compose.onNodeWithTag(homeTabTag(HomeTab.LOOK_BACK)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(feedbackCardTag))
        compose.onNodeWithTag(feedbackCardTag).assertIsDisplayed()
        compose.onNodeWithText("5일째 이어 가고 있습니다.").assertIsDisplayed()
        compose.onNodeWithText("'물 한 컵'은 이레 내내 지켰습니다.").assertIsDisplayed()
    }

    @Test
    fun anEmptyFeedbackCardStillSaysSomething() {
        // 카드만 덩그러니 비어 있으면 고장인지 비어 있는 것인지 알 수 없습니다.
        compose.setContent { homeScreen(notes = emptyList()) }

        compose.onNodeWithTag(homeTabTag(HomeTab.LOOK_BACK)).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(feedbackCardTag))
        compose.onNodeWithText("기록이 쌓이면 여기에 짚어 드릴 말이 생깁니다.").assertIsDisplayed()
    }

    @Test
    fun theQuoteStepBringsTheQuoteIntoViewInsteadOfLeaving() {
        // 글귀 읽기는 홈 맨 위에 있습니다. 보관함으로 데려가면 바로 위에 있는 글귀를 두고 떠나게 됩니다.
        var opened: DailyStep? = null
        compose.setContent {
            Box(modifier = Modifier.height(360.dp)) {
                homeScreen(
                    quote = HomeQuote(item = quoteItem, hasCandidates = true),
                    dailyLoop = threeSteps,
                    onOpenStep = { opened = it }
                )
            }
        }
        val listTop = compose.onNodeWithTag(homeListTag).fetchSemanticsNode().boundsInRoot.top
        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(dailyLoopStepTag(DailyStep.QUOTE)))
        // 글귀 카드는 위로 굴러 나가 있습니다(목록에서 버려졌거나 위쪽 바깥).
        assertTrue((topOf(homeQuoteCardTag) ?: Float.NEGATIVE_INFINITY) < listTop - 1f)

        compose.onNodeWithTag(dailyLoopStepTag(DailyStep.QUOTE)).performClick()
        compose.waitForIdle()

        // 글귀 카드가 목록 맨 위로 올라왔습니다.
        val quoteTop = topOf(homeQuoteCardTag)
        assertTrue("글귀 카드가 올라오지 않았습니다: $quoteTop vs $listTop", quoteTop != null && kotlin.math.abs(quoteTop - listTop) < 4f)
        assertNull(opened)
    }

    @Test
    fun theOtherStepsStillTakeYouThere() {
        var opened: DailyStep? = null
        compose.setContent { homeScreen(dailyLoop = threeSteps, onOpenStep = { opened = it }) }

        compose.onNodeWithTag(homeListTag).performScrollToNode(hasTestTag(dailyLoopStepTag(DailyStep.ROUTINE)))
        compose.onNodeWithTag(dailyLoopStepTag(DailyStep.ROUTINE)).performClick()

        assertEquals(DailyStep.ROUTINE, opened)
    }

    @Test
    fun theCaptureButtonOpensTheCaptureField() {
        // 왼쪽으로 밀면 열리던 칸입니다. 밀기는 이제 칸 넘기기라 단추가 그 자리를 맡습니다.
        var opened = false
        compose.setContent { homeScreen(onOpenCapture = { opened = true }) }

        compose.onNodeWithTag(homeCaptureButtonTag).assertIsDisplayed().performClick()

        assertTrue(opened)
    }

    @Test
    fun comingForTheWordOpensTheCoachTab() {
        // 한마디는 글귀 아래 옆 칸이라 홈만 열면 보이지 않습니다. 알림이나 "새 한마디 · 보기"를 눌러 왔으면 그 칸을 엽니다.
        var focusRequested by mutableStateOf(false)
        var focused = 0
        compose.setContent {
            Box(modifier = Modifier.height(300.dp)) {
                homeScreen(
                    quote = HomeQuote(item = quoteItem, hasCandidates = true),
                    dailyLoop = threeSteps,
                    coach = coachState,
                    coachFocusRequested = focusRequested,
                    onCoachFocused = {
                        focusRequested = false
                        focused += 1
                    }
                )
            }
        }
        assertFalse(isOnScreen(dailyCoachCardTag))

        focusRequested = true
        compose.waitForIdle()

        assertTrue(isOnScreen(dailyCoachCardTag))
        compose.onNodeWithTag(homeTabTag(HomeTab.COACH)).assertIsSelected()
        // 한 번 열고 거둡니다. 남아 있으면 홈에 돌아올 때마다 한마디 칸으로 끌려갑니다.
        assertEquals(1, focused)
        assertFalse(focusRequested)
    }

    /** 손을 떼지 않고 카드 너비의 4할쯤 왼쪽으로 끕니다. 놓으면 넘어가는 자리(3분의 1)를 지났습니다. */
    private fun dragHalfwayLeft() {
        compose.onNodeWithTag(homeQuoteCardTag).performTouchInput {
            down(center)
            moveBy(Offset(-width * 0.2f, 0f))
            moveBy(Offset(-width * 0.2f, 0f))
        }
        compose.waitForIdle()
    }

    /** 민 카드가 떠났다 돌아올 때까지 기다립니다. 다음 글귀가 오지 않으면 카드는 1초를 기다렸다 돌아옵니다. */
    private fun waitUntilSettled() {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag(homeQuoteSwipeHintTag).fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
    }

    private fun topOf(tag: String): Float? =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top

    private fun isOnScreen(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() &&
            runCatching { compose.onNodeWithTag(tag).assertIsDisplayed() }.isSuccess

    @Test
    fun theQuoteMenuOffersTheFourPacesAndMarksTheCurrentOne() {
        // 홈 글귀 머리의 ⋯(사용자가 정함, 2026-12-09). 단추 줄(읽음·다음 글귀)은 그대로 두고 빈도는 메뉴에 접어 둡니다.
        val chosen = mutableListOf<QuoteRotation>()
        compose.setContent {
            homeScreen(
                quote = HomeQuote(item = quoteItem.copy(rotation = QuoteRotation.LESS), hasCandidates = true),
                onQuoteRotation = { item, rotation -> assertEquals(quoteItem.id, item.id); chosen += rotation }
            )
        }

        compose.onNodeWithTag(homeQuoteMenuTag).performClick()
        QuoteRotation.entries.forEach { rotation -> compose.onNodeWithTag(homeQuoteRotationTag(rotation)).assertIsDisplayed() }
        compose.onNodeWithContentDescription("지금 고른 것").assertIsDisplayed()
        // 지금 것을 다시 누르면 아무것도 바꾸지 않습니다.
        compose.onNodeWithTag(homeQuoteRotationTag(QuoteRotation.LESS)).performClick()
        compose.onNodeWithTag(homeQuoteMenuTag).performClick()
        compose.onNodeWithTag(homeQuoteRotationTag(QuoteRotation.OFF)).performClick()

        assertEquals(listOf(QuoteRotation.OFF), chosen)
        // 고르면 메뉴가 닫힙니다.
        compose.onNodeWithTag(homeQuoteRotationTag(QuoteRotation.MORE)).assertDoesNotExist()
        compose.onNodeWithTag(homeQuoteCardTag).assertIsDisplayed()
    }

    @androidx.compose.runtime.Composable
    private fun homeScreen(
        notes: List<FeedbackNote> = emptyList(),
        quote: HomeQuote? = HomeQuote(item = null, hasCandidates = false),
        quoteConfirmedToday: Boolean = false,
        quotesReadToday: Int = 0,
        latestQuoteMemos: Map<Long, ContentMemoEntity> = emptyMap(),
        studyToday: StudyCards.Today = StudyCards.Today(emptyList(), 0),
        studyNoteOf: (StudyCardEntity) -> ContentItemEntity? = { null },
        onOpenStudyNote: (ContentItemEntity) -> Unit = {},
        onReviewStudyCard: (StudyCardEntity, Boolean) -> Unit = { _, _ -> },
        onConfirmQuote: (ContentItemEntity) -> Unit = {},
        onNextQuote: () -> Unit = {},
        onSwipeQuote: (ContentItemEntity) -> Unit = {},
        onOpenQuote: (ContentItemEntity) -> Unit = {},
        onAddQuote: () -> Unit = {},
        onQuoteRotation: (ContentItemEntity, QuoteRotation) -> Unit = { _, _ -> },
        dailyLoop: DailyProgress? = null,
        onOpenStep: (DailyStep) -> Unit = {},
        onOpenCapture: () -> Unit = {},
        coach: DailyCoachState? = null,
        coachFocusRequested: Boolean = false,
        onCoachFocused: () -> Unit = {}
    ) {
        HomeScreen(
            summary = emptySummary,
            notes = notes,
            routines = emptyList(),
            checks = emptyList(),
            quote = quote,
            quoteConfirmedToday = quoteConfirmedToday,
            quotesReadToday = quotesReadToday,
            latestQuoteMemos = latestQuoteMemos,
            studyToday = studyToday,
            studyNoteOf = studyNoteOf,
            onOpenStudyNote = onOpenStudyNote,
            onReviewStudyCard = onReviewStudyCard,
            onConfirmQuote = onConfirmQuote,
            onNextQuote = onNextQuote,
            onSwipeQuote = onSwipeQuote,
            onOpenQuote = onOpenQuote,
            onAddQuote = onAddQuote,
            onQuoteRotation = onQuoteRotation,
            dailyLoop = dailyLoop,
            onOpenStep = onOpenStep,
            onOpenCapture = onOpenCapture,
            coach = coach,
            coachFocusRequested = coachFocusRequested,
            onCoachFocused = onCoachFocused
        )
    }
}
