package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.*

/** 멘토 칸이 할 일. 화면은 그리기만 하고, 묻기·담기·미리 보기는 호출자(`AiTalkActivity`)가 맡습니다. */
class AiTalkMentorActions(
    val canAsk: Boolean,
    val sendsLine: String,
    val includeGoals: Boolean,
    val onAsk: (String) -> Unit,
    val onRetry: () -> Unit,
    val onPreview: (String) -> Unit,
    val onAddStep: (turnId: String, index: Int, proposal: AiSortProposal) -> Unit
)

/**
 * 'AI에게 말하기'의 멘토 칸(1.41.0). 분류 답 아래에 붙습니다.
 *
 * 처음에는 [멘토 답 받기]와 무엇이 나가는지만 보입니다 — 누르기 전에는 기록이 나가지 않습니다. AI가 고민이 담긴 말로 봤으면
 * 단추를 크게, 아니면 작게 둡니다(잘못 본 때에도 받을 수 있게).
 */
@Composable
fun AiTalkMentorSection(state: AiTalkState, busy: Boolean, actions: AiTalkMentorActions) {
    var adding by remember(state.id) { mutableStateOf<Triple<String, Int, MentorStep>?>(null) }
    var followUp by rememberSaveable(state.id) { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().testTag("ai_mentor"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.mentor.isEmpty()) {
            if (state.mentorOffer) {
                Text("고민이 담긴 말 같아요. 내 방향과 최근 기록을 보고 멘토 답을 받아 볼까요?")
                Button(onClick = { actions.onAsk(state.input) }, enabled = !busy && actions.canAsk,
                    modifier = Modifier.testTag("ai_mentor_ask")) { Text("멘토 답 받기") }
            } else {
                OutlinedButton(onClick = { actions.onAsk(state.input) }, enabled = !busy && actions.canAsk,
                    modifier = Modifier.testTag("ai_mentor_ask")) { Text("멘토 답도 받기") }
            }
            SendsNote(actions, state.input)
        }
        state.mentor.forEachIndexed { index, turn ->
            if (index > 0) Text("나: ${turn.question}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            when (turn.status) {
                MentorStatus.WAITING, MentorStatus.RUNNING -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("멘토가 기록을 보고 있어요. 닫아도 계속합니다.")
                }
                MentorStatus.FAILED -> {
                    Text(turn.error, color = MaterialTheme.colorScheme.error)
                    if (turn.raw.isNotBlank()) Text(turn.raw.take(1500), style = MaterialTheme.typography.bodySmall)
                    if (index == state.mentor.lastIndex) TextButton(onClick = actions.onRetry, enabled = !busy,
                        modifier = Modifier.testTag("ai_mentor_retry")) { Text("다시 받기") }
                }
                MentorStatus.READY -> MentorAnswer(turn, busy) { stepIndex, step -> adding = Triple(turn.id, stepIndex, step) }
            }
        }
        val last = state.mentor.lastOrNull()
        if (last != null && last.status == MentorStatus.READY) {
            if (actions.canAsk) {
                OutlinedTextField(followUp, { followUp = it.take(2000) }, modifier = Modifier.fillMaxWidth().testTag("ai_mentor_follow"),
                    minLines = 2, label = { Text("멘토에게 이어 묻기") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { actions.onAsk(followUp); followUp = "" }, enabled = !busy && followUp.isNotBlank(),
                        modifier = Modifier.testTag("ai_mentor_follow_send")) { Text("이어 묻기") }
                }
                SendsNote(actions, followUp)
            } else Text("이 대화에서는 더 이어 묻지 못해요. 새로 말해 주세요.", style = MaterialTheme.typography.bodySmall)
        }
    }
    adding?.let { (turnId, index, step) ->
        MentorStepDialog(step, onDismiss = { adding = null }, onSave = { proposal ->
            adding = null
            actions.onAddStep(turnId, index, proposal)
        })
    }
}

@Composable
private fun SendsNote(actions: AiTalkMentorActions, question: String) {
    Text(actions.sendsLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!actions.includeGoals) Text("이상향·목표·롤모델도 보내려면 설정 → AI 돌아보기에서 '목표·이상향·롤모델도 보내기'를 켜 주세요.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = { actions.onPreview(question) }, modifier = Modifier.testTag("ai_mentor_preview")) { Text("보낼 글 보기") }
}

@Composable
private fun MentorAnswer(turn: MentorTurn, busy: Boolean, onAdd: (Int, MentorStep) -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("ai_mentor_answer")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("멘토", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (turn.reply.isNotBlank()) Text(turn.reply)
            Bullets("잘하고 있는 것", turn.strengths)
            Bullets("보완할 것", turn.improvements)
            if (turn.direction.isNotBlank()) {
                Text("다음 방향", style = MaterialTheme.typography.titleSmall)
                Text(turn.direction)
            }
            if (turn.steps.isNotEmpty()) {
                Text("다음 한 걸음", style = MaterialTheme.typography.titleSmall)
                turn.steps.forEachIndexed { index, step ->
                    Row(Modifier.fillMaxWidth()) {
                        Text("${step.kind.label} · ${step.title}", Modifier.weight(1f).padding(top = 12.dp))
                        if (step.addedRequestId.isNotBlank()) Text("담음 ✓", Modifier.padding(12.dp).testTag("ai_mentor_step_added_$index"))
                        else TextButton(onClick = { onAdd(index, step) }, enabled = !busy, modifier = Modifier.testTag("ai_mentor_step_$index")) {
                            Text(if (step.kind == AiSortKind.ROUTINE) "루틴으로 담기" else "할 일로 담기")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Bullets(title: String, lines: List<String>) {
    if (lines.isEmpty()) return
    Text(title, style = MaterialTheme.typography.titleSmall)
    lines.forEach { Text("· $it") }
}

/** 담기 전에 확인·고치기. 할 일은 날짜를 적을 수 있고(비우면 날짜 없이), 루틴은 매일·시각 없이 담깁니다. */
@Composable
private fun MentorStepDialog(step: MentorStep, onDismiss: () -> Unit, onSave: (AiSortProposal) -> Unit) {
    var title by remember(step) { mutableStateOf(step.title) }
    var due by remember(step) { mutableStateOf("") }
    val dueOk = due.isBlank() || AiSort.date(due) != null
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (step.kind == AiSortKind.ROUTINE) "루틴으로 담기" else "할 일로 담기") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it.take(200) }, label = { Text("이름") }, modifier = Modifier.testTag("ai_mentor_step_title"))
            if (step.kind == AiSortKind.TODO) {
                OutlinedTextField(due, { due = it.take(10) }, label = { Text("날짜 YYYY-MM-DD (비우면 날짜 없이)") }, isError = !dueOk)
            } else Text("매일, 시각 없이 담깁니다. 요일·시각은 루틴 탭에서 고칠 수 있어요.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        TextButton(onClick = { onSave(AiSortProposal(kind = step.kind, title = title.trim(), dueDate = due.trim())) },
            enabled = title.isNotBlank() && dueOk, modifier = Modifier.testTag("ai_mentor_step_confirm")) { Text("담기") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } })
}

/** 보낼 글 그대로. 복사해 다른 채팅창에 붙여넣을 수도 있습니다. */
@Composable
fun MentorPreviewDialog(text: String, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("멘토에게 보낼 글") }, text = {
        SelectionContainer {
            Text(text, Modifier.verticalScroll(rememberScrollState()).testTag("ai_mentor_preview_text"), style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } })
}
