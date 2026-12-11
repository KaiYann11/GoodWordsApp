package com.codex.appgoodwords.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.StudyCardDraft
import com.codex.appgoodwords.data.StudyCardEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 공부 노트 상세의 "핵심 카드" 칸(사용자가 정함, 2026-12-11 — 물음·답 두 칸, AI 후보는 골라 담기).
 */
class StudyCardSectionTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.of(2026, 12, 11)
    private val card = StudyCardEntity(
        id = 5L, syncId = "card-1", noteSyncId = "note-1", question = "연결 수립 단계는?", answer = "SYN → SYN-ACK → ACK",
        box = 2, dueDate = "2026-12-14"
    )

    @Test
    fun aNewCardIsWrittenAsQuestionAndAnswer() {
        val added = mutableListOf<StudyCardDraft>()
        compose.setContent { detailScreen(StudyCardsHost(cards = emptyList(), today = today, onAdd = { added += it })) }

        scrollTo(hasTestTag(studyCardAddTag))
        compose.onNodeWithText("핵심 카드 0").assertIsDisplayed()
        compose.onNodeWithTag(studyCardAddTag).performClick()
        // 물음과 답을 다 적어야 저장됩니다.
        compose.onNodeWithTag(studyCardSaveTag).assertIsNotEnabled()
        compose.onNodeWithTag(studyCardQuestionFieldTag).performTextInput("왜 세 번 주고받나?")
        compose.onNodeWithTag(studyCardSaveTag).assertIsNotEnabled()
        compose.onNodeWithTag(studyCardAnswerFieldTag).performTextInput("양쪽 순번을 서로 확인")
        compose.onNodeWithTag(studyCardSaveTag).performClick()

        assertEquals(listOf(StudyCardDraft("왜 세 번 주고받나?", "양쪽 순번을 서로 확인")), added)
        compose.onNodeWithTag(studyCardSaveTag).assertDoesNotExist()
    }

    @Test
    fun aCardShowsWhenItComesBackAndOpensForEditing() {
        val updates = mutableListOf<Pair<StudyCardEntity, StudyCardDraft>>()
        val deleted = mutableListOf<StudyCardEntity>()
        compose.setContent {
            detailScreen(
                StudyCardsHost(
                    cards = listOf(card),
                    today = today,
                    onUpdate = { c, d -> updates += c to d },
                    onDelete = { deleted += it }
                )
            )
        }

        scrollTo(hasTestTag(studyCardRowTag(card.id)))
        compose.onNodeWithText("Q  연결 수립 단계는?").assertIsDisplayed()
        compose.onNodeWithText("A  SYN → SYN-ACK → ACK").assertIsDisplayed()
        compose.onNodeWithText("12월 14일에 다시").assertIsDisplayed()

        compose.onNodeWithTag(studyCardRowTag(card.id)).performClick()
        compose.onNodeWithTag(studyCardAnswerFieldTag).performTextClearance()
        compose.onNodeWithTag(studyCardAnswerFieldTag).performTextInput("SYN, SYN-ACK, ACK")
        compose.onNodeWithTag(studyCardSaveTag).performClick()
        assertEquals(listOf(card to StudyCardDraft("연결 수립 단계는?", "SYN, SYN-ACK, ACK")), updates)

        compose.onNodeWithTag(studyCardRowTag(card.id)).performClick()
        compose.onNodeWithTag(studyCardDeleteTag).performClick()
        assertEquals(listOf(card), deleted)
    }

    @Test
    fun aiCandidatesArePickedBeforeTheyAreKept() {
        val drafts = listOf(StudyCardDraft("Q1", "A1"), StudyCardDraft("Q2", "A2"), StudyCardDraft("Q3", "A3"))
        var candidates by mutableStateOf<List<StudyCardDraft>?>(null)
        var extracts = 0
        val kept = mutableListOf<List<StudyCardDraft>>()
        compose.setContent {
            detailScreen(
                StudyCardsHost(
                    cards = emptyList(),
                    today = today,
                    candidates = candidates,
                    onExtract = { extracts++ },
                    onAddCandidates = {
                        kept += it
                        candidates = null
                    },
                    onDismissCandidates = { candidates = null }
                )
            )
        }

        scrollTo(hasTestTag(studyCardExtractTag))
        compose.onNodeWithTag(studyCardExtractTag).performClick()
        assertEquals(1, extracts)

        candidates = drafts
        compose.onNodeWithText("AI가 뽑은 핵심 3장").assertIsDisplayed()
        compose.onNodeWithText("3장 담기").assertIsDisplayed()
        // 처음엔 모두 골라져 있고, 하나를 빼면 나머지만 담깁니다.
        compose.onNodeWithTag(studyCandidateTag(1)).performClick()
        compose.onNodeWithTag(studyCandidatesAddTag).performClick()

        assertEquals(listOf(listOf(drafts[0], drafts[2])), kept)
        compose.onNodeWithTag(studyCandidatesAddTag).assertDoesNotExist()
    }

    @Test
    fun whileTheAiIsWorkingTheButtonWaits() {
        compose.setContent { detailScreen(StudyCardsHost(cards = emptyList(), today = today, extracting = true)) }

        scrollTo(hasTestTag(studyCardExtractTag))
        compose.onNodeWithText("AI가 뽑는 중…").assertIsDisplayed()
        compose.onNodeWithTag(studyCardExtractTag).assertIsNotEnabled()
    }

    @Test
    fun aNoteWithAnExplanationOffersItsGlanceAsACard() {
        val added = mutableListOf<StudyCardDraft>()
        val draft = StudyCardDraft("멱등성", "여러 번 해도 결과가 같은 성질")
        compose.setContent {
            detailScreen(StudyCardsHost(cards = emptyList(), today = today, explanationDraft = draft, onAdd = { added += it }))
        }

        scrollTo(hasTestTag(studyCardFromExplanationTag))
        compose.onNodeWithTag(studyCardFromExplanationTag).performClick()

        assertEquals(listOf(draft), added)
    }

    @Test
    fun otherKindsHaveNoCardSection() {
        compose.setContent { detailScreen(null, type = ContentType.QUOTE) }

        compose.onNodeWithTag(studyCardAddTag).assertDoesNotExist()
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNodeWithTag(detailListTag).performScrollToNode(matcher)
    }

    @Composable
    private fun detailScreen(host: StudyCardsHost?, type: ContentType = ContentType.CONCEPT) {
        DetailScreen(
            item = ContentItemEntity(id = 40, syncId = "note-1", type = type, title = "TCP 연결", body = "3-way handshake"),
            confirmedToday = false,
            onEdit = {},
            onDelete = {},
            onConfirm = {},
            onToggleFavorite = {},
            studyCards = host
        )
    }
}
