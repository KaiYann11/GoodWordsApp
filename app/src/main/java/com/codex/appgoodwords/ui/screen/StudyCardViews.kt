package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.StudyCardDraft
import com.codex.appgoodwords.data.StudyCardEntity
import com.codex.appgoodwords.data.StudyCards
import java.time.LocalDate

const val homeStudyCardTag = "home_study_card"
const val homeStudyRevealTag = "home_study_reveal"
const val homeStudyAnswerTag = "home_study_answer"
const val homeStudyKnewTag = "home_study_knew"
const val homeStudyUnsureTag = "home_study_unsure"
const val homeStudyNoteTag = "home_study_note"
const val homeStudyDoneTag = "home_study_done"
const val studyCardAddTag = "study_card_add"
const val studyCardExtractTag = "study_card_extract"
const val studyCardFromExplanationTag = "study_card_from_explanation"
const val studyCardQuestionFieldTag = "study_card_question_field"
const val studyCardAnswerFieldTag = "study_card_answer_field"
const val studyCardSaveTag = "study_card_save"
const val studyCardDeleteTag = "study_card_delete"
const val studyCandidatesAddTag = "study_candidates_add"
fun studyCardRowTag(id: Long) = "study_card_$id"
fun studyCandidateTag(index: Int) = "study_candidate_$index"

/**
 * 공부 노트 상세의 "핵심 카드" 칸이 쓰는 것 한 묶음(사용자가 정함, 2026-12-11).
 *
 * [candidates]가 null이 아니면 AI가 뽑은 후보를 고르는 창이 열려 있습니다. [explanationDraft]는 받아 둔 AI 설명의
 * "한눈에 보기"로 만들 수 있는 카드입니다(없으면 null).
 */
class StudyCardsHost(
    val cards: List<StudyCardEntity>,
    val today: LocalDate,
    val explanationDraft: StudyCardDraft? = null,
    val extracting: Boolean = false,
    val candidates: List<StudyCardDraft>? = null,
    val onAdd: (StudyCardDraft) -> Unit = {},
    val onUpdate: (StudyCardEntity, StudyCardDraft) -> Unit = { _, _ -> },
    val onDelete: (StudyCardEntity) -> Unit = {},
    val onExtract: () -> Unit = {},
    val onAddCandidates: (List<StudyCardDraft>) -> Unit = {},
    val onDismissCandidates: () -> Unit = {}
)

/**
 * 홈 "오늘" 칸의 공부 카드(사용자가 고름, 2026-12-11 — 목표 카드 아래, 걸음 카드 위).
 *
 * 앞면은 물음만 보입니다. "답 보기"를 눌러야 답과 "헷갈렸다/알았다"가 나옵니다 — 답이 처음부터 보이면 떠올려 볼 틈 없이
 * 읽게 됩니다. 누르고 나면 다음 카드가 그 자리에 옵니다.
 */
@Composable
fun HomeStudyCard(
    card: StudyCardEntity,
    remaining: Int,
    noteTitle: String,
    onOpenNote: () -> Unit,
    onReview: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    // 카드가 바뀌면(다음 카드) 다시 물음만 보입니다.
    var revealed by remember(card.id, card.updatedAt) { mutableStateOf(false) }
    // 저장되어 다음 카드가 올 때까지 두 번 눌리지 않게 합니다. 두 번 눌리면 한 번에 상자 두 칸을 오릅니다.
    var sent by remember(card.id, card.updatedAt) { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth().testTag(homeStudyCardTag),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Outlined.School,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text("공부 카드", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    text = "오늘 ${remaining}장 남음",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = noteTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(role = Role.Button, onClick = onOpenNote).testTag(homeStudyNoteTag)
            )
            Text(text = card.question, style = MaterialTheme.typography.titleMedium)
            if (!revealed) {
                OutlinedButton(
                    onClick = { revealed = true },
                    modifier = Modifier.fillMaxWidth().testTag(homeStudyRevealTag)
                ) { Text("답 보기") }
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = card.answer,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag(homeStudyAnswerTag)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (!sent) {
                                sent = true
                                onReview(false)
                            }
                        },
                        enabled = !sent,
                        modifier = Modifier.weight(1f).testTag(homeStudyUnsureTag)
                    ) { Text("헷갈렸다") }
                    // 가득 칠한 단추는 홈 맨 위의 "읽음" 하나입니다. 여기는 한 단계 옅게 둡니다.
                    FilledTonalButton(
                        onClick = {
                            if (!sent) {
                                sent = true
                                onReview(true)
                            }
                        },
                        enabled = !sent,
                        modifier = Modifier.weight(1f).testTag(homeStudyKnewTag)
                    ) { Text("알았다") }
                }
            }
        }
    }
}

/** 오늘 볼 카드를 다 본 날, 그 자리에 남는 한 줄. 카드를 하나도 안 본 날에는 자리를 내지 않습니다. */
@Composable
fun HomeStudyDone(reviewedToday: Int, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth().testTag(homeStudyDoneTag),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "오늘 공부 카드 ${reviewedToday}장을 다 봤습니다.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** 공부 노트 상세의 "핵심 카드" 칸 안쪽. 칸의 겉(제목·카드 모양)은 상세 화면이 그립니다. */
@Composable
fun ColumnScope.StudyCardSectionBody(host: StudyCardsHost) {
    // null이면 닫힘, 카드가 null인 편집기는 새 카드입니다.
    var editor by remember { mutableStateOf<StudyCardEditor?>(null) }

    if (host.cards.isEmpty()) {
        Text(
            text = "공부한 것에서 떠올려 볼 핵심을 물음과 답으로 적어 두면, 볼 날이 된 카드가 홈 '오늘' 칸에 나옵니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    host.cards.forEachIndexed { index, card ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { editor = StudyCardEditor(card) }
                .testTag(studyCardRowTag(card.id))
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(text = "Q  ${card.question}", style = MaterialTheme.typography.bodyLarge)
            Text(
                text = "A  ${card.answer}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = StudyCards.scheduleLine(card, host.today),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = { editor = StudyCardEditor(null) },
            modifier = Modifier.weight(1f).testTag(studyCardAddTag)
        ) { Text("+ 카드 추가") }
        OutlinedButton(
            onClick = host.onExtract,
            enabled = !host.extracting,
            modifier = Modifier.weight(1f).testTag(studyCardExtractTag)
        ) { Text(if (host.extracting) "AI가 뽑는 중…" else "AI로 핵심 뽑기") }
    }
    // 용어 하나를 적고 뜻을 물은 노트는 받은 "한눈에 보기"가 곧 핵심입니다. 저절로 만들지 않고 한 번 누르게 합니다.
    if (host.cards.isEmpty() && host.explanationDraft != null) {
        TextButton(
            onClick = { host.onAdd(host.explanationDraft) },
            modifier = Modifier.testTag(studyCardFromExplanationTag)
        ) { Text("AI 설명으로 카드 한 장 만들기") }
    }

    editor?.let { current ->
        StudyCardEditDialog(
            card = current.card,
            onDismiss = { editor = null },
            onSave = { draft ->
                editor = null
                val card = current.card
                if (card == null) host.onAdd(draft) else host.onUpdate(card, draft)
            },
            onDelete = current.card?.let { card ->
                {
                    editor = null
                    host.onDelete(card)
                }
            }
        )
    }
    host.candidates?.let { candidates ->
        StudyCandidatesDialog(
            candidates = candidates,
            onDismiss = host.onDismissCandidates,
            onAdd = host.onAddCandidates
        )
    }
}

private data class StudyCardEditor(val card: StudyCardEntity?)

@Composable
private fun StudyCardEditDialog(
    card: StudyCardEntity?,
    onDismiss: () -> Unit,
    onSave: (StudyCardDraft) -> Unit,
    onDelete: (() -> Unit)?
) {
    var question by remember(card?.id) { mutableStateOf(card?.question.orEmpty()) }
    var answer by remember(card?.id) { mutableStateOf(card?.answer.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (card == null) "카드 추가" else "카드 고치기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it.take(StudyCards.QUESTION_LIMIT) },
                    label = { Text("물음") },
                    placeholder = { Text("예: TCP 연결 수립 단계는?") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag(studyCardQuestionFieldTag)
                )
                OutlinedTextField(
                    value = answer,
                    onValueChange = { answer = it.take(StudyCards.ANSWER_LIMIT) },
                    label = { Text("답") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag(studyCardAnswerFieldTag)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(StudyCardDraft(question.trim(), answer.trim())) },
                enabled = question.isNotBlank() && answer.isNotBlank(),
                modifier = Modifier.testTag(studyCardSaveTag)
            ) { Text("저장") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.testTag(studyCardDeleteTag)) { Text("삭제") }
                }
                TextButton(onClick = onDismiss) { Text("취소") }
            }
        }
    )
}

/** AI가 뽑은 후보에서 담을 것을 고르는 창. 처음에는 모두 골라져 있습니다. */
@Composable
private fun StudyCandidatesDialog(
    candidates: List<StudyCardDraft>,
    onDismiss: () -> Unit,
    onAdd: (List<StudyCardDraft>) -> Unit
) {
    var picked by remember(candidates) { mutableStateOf(candidates.indices.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI가 뽑은 핵심 ${candidates.size}장") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "담을 카드를 고르세요. 담은 뒤에 눌러서 고칠 수 있습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                candidates.forEachIndexed { index, draft ->
                    val checked = index in picked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = checked, role = Role.Checkbox) {
                                picked = if (checked) picked - index else picked + index
                            }
                            .testTag(studyCandidateTag(index)),
                        verticalAlignment = Alignment.Top
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Column(modifier = Modifier.padding(start = 8.dp, top = 12.dp)) {
                            Text(text = "Q  ${draft.question}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "A  ${draft.answer}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(candidates.filterIndexed { index, _ -> index in picked }) },
                enabled = picked.isNotEmpty(),
                modifier = Modifier.testTag(studyCandidatesAddTag)
            ) { Text("${picked.size}장 담기") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("그만두기") } }
    )
}
