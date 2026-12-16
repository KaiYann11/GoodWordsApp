package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.*
import java.time.LocalDate

/** 화면은 제안만 고칩니다. 저장·잠금 확인은 호출자가 맡아 계측에서 가짜 잠금을 넣을 수 있습니다. */
@Composable
fun AiTalkReview(state: AiTalkState, snapshot: AppDataSnapshot?, answers: List<String>, busy: Boolean,
    onChange: (List<AiTalkAction>) -> Unit, onApply: () -> Unit, onLater: () -> Unit, onCancel: () -> Unit,
    onRetry: () -> Unit, onMemo: () -> Unit, onUndo: () -> Unit, mentor: AiTalkMentorActions? = null) {
    var editing by rememberSaveable(state.id) { mutableStateOf<Int?>(null) }
    val today = LocalDate.now()
    Column(Modifier.fillMaxWidth()) {
        Text("AI에게 말하기", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(state.input)
            when (state.status) {
                AiTalkStatus.WAITING, AiTalkStatus.RUNNING -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("뜻을 살펴보고 있어요. 나중에 닫아도 계속합니다.")
                }
                AiTalkStatus.FAILED -> {
                    Text(state.error)
                    if (state.raw.isNotBlank()) Text(state.raw)
                    if (state.undoAfter.isBlank()) Row {
                        TextButton(onClick = onRetry, enabled = !busy) { Text("다시 묻기") }
                        TextButton(onClick = onMemo, enabled = !busy) { Text("메모로 남기기") }
                    }
                }
                AiTalkStatus.READY -> {
                    if (state.summary.isNotBlank()) Text(state.summary)
                    Text("입력 문장과 날짜만 AI에 보냈어요. 아래 답은 폰이 기록에서 셉니다.", style = MaterialTheme.typography.bodySmall)
                    answers.forEach { Text(it, Modifier.testTag("ai_talk_answer")) }
                    state.actions.forEachIndexed { index, action ->
                        val issue = AiTalk.issue(action, today)
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Row {
                                    Checkbox(action.selected, modifier = Modifier.testTag("ai_talk_selected_$index"), enabled = !busy && issue == null, onCheckedChange = { checked ->
                                        onChange(state.actions.mapIndexed { at, old -> if (at == index) old.copy(selected = checked) else old })
                                    })
                                    Column(Modifier.weight(1f)) {
                                        Text(action.kind.label + if (action.kind == AiTalkKind.ADD) " · ${action.proposal.kind.label}" else "")
                                        val target = snapshot?.let { AiTalk.pool(action, it).firstOrNull { p -> p.syncId == action.target } }
                                        // 대상을 찾았으면 '대상:' 줄이 이름을 대신합니다(같은 이름을 두 번 쓰지 않음).
                                        if (target == null) Text(action.name.ifBlank { action.proposal.title.ifBlank { action.proposal.body.take(160) } })
                                        if (action.date.isNotBlank()) Text(AiSort.date(action.date)?.let { "${it.monthValue}월 ${it.dayOfMonth}일" } ?: action.date)
                                        if (action.amount > 0) Text("${action.amount}" + if (action.kind == AiTalkKind.GOAL_TIME) "분" else "쪽")
                                        if (action.text.isNotBlank()) Text(action.text)
                                        if (action.kind == AiTalkKind.MOOD) Text(DiaryMood.fromCode(action.mood)?.label.orEmpty())
                                        target?.let { Text("대상: ${it.title}") }
                                        if (action.create) Text("새로 만들기: ${action.name}")
                                        issue?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                    }
                                    TextButton(onClick = { editing = index }, enabled = !busy, modifier = Modifier.testTag("ai_talk_edit_$index")) { Text("고치기") }
                                }
                            }
                        }
                    }
                }
                AiTalkStatus.APPLYING -> Text("실행 결과를 확인하고 있어요…")
                AiTalkStatus.APPLIED -> {
                    Text("${state.actions.count { it.selected }}개 실행했습니다.")
                    TextButton(onClick = onUndo, enabled = !busy) { Text("묶음 되돌리기") }
                }
                AiTalkStatus.UNDONE -> Text("묶음을 되돌렸습니다.")
            }
            // 멘토 칸은 분류 답을 받은 뒤에만(실행·되돌린 뒤에도 이어 볼 수 있게). 분류는 여전히 문장과 날짜만 보냅니다.
            if (mentor != null && state.status in listOf(AiTalkStatus.READY, AiTalkStatus.FAILED, AiTalkStatus.APPLIED, AiTalkStatus.UNDONE)) {
                HorizontalDivider()
                AiTalkMentorSection(state, busy, mentor)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCancel, enabled = !busy && state.status != AiTalkStatus.APPLYING) { Text("취소") }
            TextButton(onClick = onLater, enabled = !busy) { Text("나중에") }
            // 질문만 했으면 실행할 것이 없으니 답을 읽고 닫습니다(닫으면 그 요청을 지움).
            if (state.status == AiTalkStatus.READY && state.actions.isEmpty()) Button(onClick = onCancel, enabled = !busy) { Text("닫기") }
            else if (state.status == AiTalkStatus.READY) {
                val count = state.actions.count { it.selected }
                Button(onClick = onApply, enabled = !busy && count > 0 && state.actions.filter { it.selected }.all { AiTalk.issue(it, today) == null },
                    modifier = Modifier.testTag("ai_talk_apply")) { Text("${count}개 실행") }
            }
        }
    }
    editing?.let { index -> state.actions.getOrNull(index)?.let { action ->
        AiTalkActionEditor(action, snapshot, onDismiss = { editing = null }, onSave = { edited ->
            onChange(state.actions.mapIndexed { at, old -> if (at == index) edited else old }); editing = null
        })
    } }
}

@Composable
private fun AiTalkActionEditor(action: AiTalkAction, snapshot: AppDataSnapshot?, onDismiss: () -> Unit, onSave: (AiTalkAction) -> Unit) {
    var draft by remember(action) { mutableStateOf(action) }
    var amount by remember(action) { mutableStateOf(action.amount.toString()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("제안 고치기") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (AiTalk.needsTarget(draft) || draft.kind == AiTalkKind.BOOK) {
                OutlinedTextField(draft.name, { draft = draft.copy(name = it, target = "", create = false) }, label = { Text("이름") })
                val pool = snapshot?.let { AiTalk.pool(draft, it) }.orEmpty()
                val candidates = AiTalk.candidates(draft.name, pool)
                if (AiTalk.needsTarget(draft)) {
                    if (candidates.isEmpty()) Text("찾지 못함")
                    candidates.forEach { candidate ->
                        TextButton(onClick = { draft = draft.copy(target = candidate.syncId, name = candidate.title, create = false) }) {
                            Text((if (draft.target == candidate.syncId) "✓ " else "") + candidate.title)
                        }
                    }
                    if (AiTalk.canCreate(draft)) TextButton(onClick = { draft = draft.copy(target = "", create = true) }) {
                        Text(if (draft.create) "✓ 새로 만들기" else "새로 만들기")
                    }
                }
            }
            if (draft.kind != AiTalkKind.ADD) {
                OutlinedTextField(draft.date, { draft = draft.copy(date = it) }, label = { Text("날짜 YYYY-MM-DD") })
                OutlinedTextField(draft.text, { draft = draft.copy(text = it.take(3000)) }, label = { Text("글") }, minLines = 2)
            }
            if (draft.kind in listOf(AiTalkKind.GOAL_TIME, AiTalkKind.BOOK_PROGRESS))
                OutlinedTextField(amount, { amount = it }, label = { Text(if (draft.kind == AiTalkKind.GOAL_TIME) "분" else "쪽") })
            if (draft.kind == AiTalkKind.MOOD) DiaryMood.values().forEach { mood ->
                TextButton(onClick = { draft = draft.copy(mood = mood.name) }) { Text((if (draft.mood == mood.name) "✓ " else "") + mood.label) }
            }
            if (draft.kind == AiTalkKind.ADD) {
                OutlinedTextField(draft.proposal.title, { draft = draft.copy(proposal = draft.proposal.copy(title = it)) }, label = { Text("제목") })
                OutlinedTextField(draft.proposal.body, { draft = draft.copy(proposal = draft.proposal.copy(body = it.take(3000))) }, label = { Text("글") }, minLines = 3, modifier = Modifier.longTextBox())
                OutlinedTextField(draft.proposal.dueDate, { draft = draft.copy(proposal = draft.proposal.copy(dueDate = it)) }, label = { Text("할 일 날짜 YYYY-MM-DD") })
                if (draft.proposal.kind == AiSortKind.BOOK_QUOTE) OutlinedTextField(draft.proposal.page.toString(), {
                    draft = draft.copy(proposal = draft.proposal.copy(page = it.toIntOrNull() ?: 0))
                }, label = { Text("쪽") })
            }
        }
    }, confirmButton = { TextButton(onClick = {
        val result = draft.copy(amount = amount.toIntOrNull() ?: -1)
        onSave(result.copy(selected = AiTalk.issue(result, LocalDate.now()) == null))
    }) { Text("확인") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } })
}
