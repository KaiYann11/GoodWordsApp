package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.*

internal const val aiSortApplyTag = "ai_sort_apply"
internal const val aiSortLaterTag = "ai_sort_later"
internal const val aiSortDiscardTag = "ai_sort_discard"
internal const val aiSortRetryTag = "ai_sort_retry"
internal const val aiSortKindTag = "ai_sort_kind"
internal fun aiSortSelectedTag(index: Int) = "ai_sort_selected_$index"
internal fun aiSortEditTag(index: Int) = "ai_sort_edit_$index"
internal fun aiSortProgressTag(index: Int) = "ai_sort_progress_$index"
internal fun aiSortReviewTag(index: Int) = "ai_sort_review_$index"

/** 시트 내용은 액티비티·AI 호출과 분리해서 같은 상태를 목록 표시와 함께 봅니다. */
@Composable
fun AiSortReview(
    state: AiSortState,
    preview: String,
    books: List<BookEntity> = emptyList(),
    /** 종류마다 고를 수 있는 갈래([AiSort.categoryChoices]). 비면 갈래 칸을 두지 않습니다. */
    categoriesFor: (AiSortKind) -> List<String> = { emptyList() },
    busy: Boolean = false,
    onChange: (Int, AiSortProposal) -> Unit,
    onKeepOriginal: (Boolean) -> Unit,
    onApply: (AiSortPlan) -> Unit,
    onLater: () -> Unit,
    onDiscard: () -> Unit,
    onRetry: () -> Unit,
    onClassify: (ContentType) -> Unit,
    onBookReview: ((String) -> Unit)? = null
) {
    var editing by rememberSaveable(state.requestId) { mutableStateOf<Int?>(null) }
    var classifying by rememberSaveable { mutableStateOf(false) }
    var choosingReviewBook by rememberSaveable { mutableStateOf(false) }
    val plan = AiSort.plan(state.proposals, state.keepOriginal)
    val saving = busy || state.status == AiSortStatus.APPLYING
    // 제안이 길어도 담기·나중에가 늘 보이도록 아래 단추는 굴리는 칸 밖에 둡니다. 휴대폰에서 끝까지 굴려야 담을 수 있으면
    // 이 기능을 둔 뜻(쉽게 담기)이 없어집니다. 굴리는 칸은 남는 높이만 쓰고(fill = false), 짧으면 시트도 짧습니다.
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("AI로 정리 · " + when (state.status) {
                AiSortStatus.READY -> "분석 끝"
                AiSortStatus.FAILED -> "다시 확인"
                AiSortStatus.APPLYING -> "담는 중"
                else -> "분석 중"
            }, style = MaterialTheme.typography.titleLarge)
            Text(preview.take(200), style = MaterialTheme.typography.bodyMedium)
            when (state.status) {
                AiSortStatus.WAITING, AiSortStatus.RUNNING -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("몇 초에서 몇십 초 걸릴 수 있습니다")
                    if (state.status == AiSortStatus.WAITING) Text("인터넷 연결과 분석 시작을 기다리고 있습니다.")
                }
                AiSortStatus.READY, AiSortStatus.APPLYING -> {
                    if (state.summary.isNotBlank()) Text(state.summary)
                    state.proposals.forEachIndexed { index, p ->
                        OutlinedCard(Modifier.fillMaxWidth().testTag(aiSortEditTag(index))
                            .clickable(enabled = !saving) { editing = index }) {
                            Row(Modifier.padding(10.dp)) {
                                Checkbox(p.selected, { onChange(index, p.copy(selected = it)) }, enabled = !saving,
                                    modifier = Modifier.testTag(aiSortSelectedTag(index)))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(p.kind.label, style = MaterialTheme.typography.labelLarge)
                                    if (p.title.isNotBlank()) Text(p.title, style = MaterialTheme.typography.titleSmall)
                                    if (p.body.isNotBlank()) Text(p.body, style = MaterialTheme.typography.bodyMedium)
                                    if (p.author.isNotBlank()) Text("저자: ${p.author}")
                                    if (p.category.isNotBlank()) Text("갈래: ${p.category}")
                                    if (p.kind == AiSortKind.TODO) Text(listOf(
                                        AiSort.date(p.dueDate)?.let { "${it.monthValue}월 ${it.dayOfMonth}일" } ?: "언젠가", p.time
                                    ).filter { it.isNotBlank() }.joinToString(" · "))
                                    if (p.kind == AiSortKind.ROUTINE) Text(RoutineSchedule.daysLabel(RoutineSchedule.maskOf(p.weekdays)) + " · " + p.time.ifBlank { "상시" })
                                    if (p.kind == AiSortKind.BOOK_QUOTE) {
                                        Text(p.bookTitle + if (p.page > 0) " · ${p.page}쪽" else "")
                                        BookLinks(p, books.firstOrNull { it.syncId == p.bookSyncId }, index, enabled = !saving) {
                                            onChange(index, it)
                                        }
                                    }
                                    if (p.reason.isNotBlank()) Text(p.reason, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Text("제안을 누르면 종류와 내용을 고칠 수 있습니다.", style = MaterialTheme.typography.bodySmall)
                }
                AiSortStatus.FAILED -> {
                    Text(state.error)
                    if (state.rawAnswer.isNotBlank()) {
                        Text("받은 답", style = MaterialTheme.typography.titleSmall)
                        Text(state.rawAnswer, style = MaterialTheme.typography.bodySmall)
                    }
                    Row {
                        TextButton(onRetry, enabled = !busy, modifier = Modifier.testTag(aiSortRetryTag)) { Text("다시 묻기") }
                        TextButton({ classifying = true }, enabled = !busy) { Text("직접 분류") }
                    }
                }
            }
            if (state.model.isNotBlank()) Text("답한 모델: ${state.model}", style = MaterialTheme.typography.labelSmall)
        }
        if (state.status == AiSortStatus.READY || state.status == AiSortStatus.APPLYING) {
            Spacer(Modifier.height(8.dp))
            // 원문이 어떻게 되는지는 담기 단추 바로 위, 늘 보이는 자리에 둡니다. 굴리는 칸 끝에 두면 원문이 지워진다는 말이
            // 화면 밖에 있는 채로 담게 됩니다(1.29.0 눌러 보기).
            if (plan.proposals.isNotEmpty()) {
                if (plan.inheritIndex == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(state.keepOriginal, onKeepOriginal, enabled = !saving)
                        Text("원문도 임시저장소에 남기기")
                    }
                    if (plan.deleteOriginal) Text("담으면 원문은 임시저장소에서 지워집니다. 붙인 사진과 덧메모도 함께 지워집니다.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else Text("첫 보관함 제안이 원문 자리를 이어받습니다. 붙인 사진과 덧메모는 그대로 남습니다.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
            Button({ onApply(plan) }, enabled = !saving && plan.proposals.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag(aiSortApplyTag)) { Text("${plan.proposals.size}개 담기") }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onLater, enabled = !saving, modifier = Modifier.testTag(aiSortLaterTag)) { Text("나중에") }
            if (state.status == AiSortStatus.READY || state.status == AiSortStatus.FAILED) {
                TextButton(onDiscard, enabled = !saving, modifier = Modifier.testTag(aiSortDiscardTag)) { Text("원문만 두기") }
            }
        }
    }
    editing?.let { index ->
        state.proposals.getOrNull(index)?.let { proposal ->
            AiSortEditDialog(proposal, books, categoriesFor, onDismiss = { editing = null }, onSave = {
                onChange(index, it); editing = null
            })
        }
    }
    if (classifying) AlertDialog(onDismissRequest = { classifying = false }, title = { Text("직접 분류") },
        text = { Column { listOf(ContentType.MEMO, ContentType.QUOTE, ContentType.IDEA).forEach { kind ->
            TextButton({ classifying = false; onClassify(kind) }) { Text(kind.label) }
        }
            if (onBookReview != null) TextButton({ classifying = false; choosingReviewBook = true }, enabled = !saving) {
                Text("독후감에 추가")
            }
        } }, confirmButton = { TextButton({ classifying = false }) { Text("닫기") } })
    if (choosingReviewBook && onBookReview != null) {
        InboxBookReviewDialog(books, saving, onBookReview, { choosingReviewBook = false })
    }
}

/**
 * 책 글귀 카드의 두 줄: 진도 옮기기와 독후감에도 붙이기(2026-12-03). 쪽이 지금 진도보다 뒤일 때만 진도 줄을 둡니다.
 */
@Composable
private fun BookLinks(p: AiSortProposal, book: BookEntity?, index: Int, enabled: Boolean, onChange: (AiSortProposal) -> Unit) {
    val current = book?.currentPage ?: 0
    val target = if ((book?.totalPages ?: 0) > 0) p.page.coerceAtMost(book!!.totalPages) else p.page
    if (target > current) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(p.linkProgress, { onChange(p.copy(linkProgress = it)) }, enabled = enabled,
                modifier = Modifier.testTag(aiSortProgressTag(index)))
            Text("진도도 ${target}쪽으로 (지금 ${current}쪽)", style = MaterialTheme.typography.bodySmall)
        }
    } else if (book != null) {
        Text(if (p.page > 0) "진도는 그대로 (지금 ${current}쪽)" else "쪽을 모르면 진도는 그대로 (지금 ${current}쪽) · 눌러서 쪽을 적을 수 있습니다",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(p.addToReview, { onChange(p.copy(addToReview = it)) }, enabled = enabled,
            modifier = Modifier.testTag(aiSortReviewTag(index)))
        Text("독후감에도 붙이기", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AiSortEditDialog(p: AiSortProposal, books: List<BookEntity>, categoriesFor: (AiSortKind) -> List<String>,
                             onDismiss: () -> Unit, onSave: (AiSortProposal) -> Unit) {
    var kindName by rememberSaveable { mutableStateOf(p.kind.name) }
    val kind = AiSortKind.valueOf(kindName)
    var title by rememberSaveable { mutableStateOf(p.title) }
    var body by rememberSaveable { mutableStateOf(p.body) }
    var author by rememberSaveable { mutableStateOf(p.author) }
    var date by rememberSaveable { mutableStateOf(p.dueDate) }
    var time by rememberSaveable { mutableStateOf(p.time) }
    var days by rememberSaveable { mutableIntStateOf(RoutineSchedule.normalized(RoutineSchedule.maskOf(p.weekdays))) }
    var bookId by rememberSaveable { mutableStateOf(p.bookSyncId) }
    var page by rememberSaveable { mutableStateOf(p.page.takeIf { it > 0 }?.toString().orEmpty()) }
    var category by rememberSaveable { mutableStateOf(p.category) }
    // 종류를 바꾸면 고를 수 있는 갈래도 바뀝니다(좋아하는 것은 좋아하는 것의 갈래, 할 일·루틴 등은 없음).
    val categoryPool = categoriesFor(kind)
    val validDate = date.isBlank() || AiSort.date(date) != null
    val validTime = time.isBlank() || RoutineSchedule.parseClock(time) != null
    val valid = (title.isNotBlank() || body.isNotBlank()) &&
        (kind != AiSortKind.TODO || (validDate && validTime && (time.isBlank() || date.isNotBlank()))) &&
        (kind != AiSortKind.ROUTINE || (validTime && days != 0)) &&
        (kind != AiSortKind.BOOK_QUOTE || (books.any { it.syncId == bookId } &&
            (page.isBlank() || page.toIntOrNull()?.let { it in 0..100_000 } == true)))
    AlertDialog(onDismissRequest = onDismiss, title = { Text("제안 고치기") },
        modifier = Modifier.imePadding(),
        text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AiSortChoice("종류", kindName, AiSortKind.values().map { it.name to it.label }, { kindName = it }, Modifier.testTag(aiSortKindTag))
            OutlinedTextField(title, { title = it.take(160) }, label = { Text("제목") })
            OutlinedTextField(body, { body = it.take(3_000) }, label = { Text("내용") }, minLines = 3, modifier = Modifier.longTextBox())
            if (kind == AiSortKind.QUOTE || kind == AiSortKind.BOOK_QUOTE) OutlinedTextField(author, { author = it.take(160) }, label = { Text("저자") })
            if (categoryPool.isNotEmpty()) AiSortChoice("갈래", category,
                listOf("" to "없음") + categoryPool.map { it to it }, { category = it })
            if (kind == AiSortKind.TODO) {
                OutlinedTextField(date, { date = it }, label = { Text("날짜 · YYYY-MM-DD (없음 허용)") }, isError = !validDate)
                Text("날짜와 시각을 함께 적으면 그때 알려드립니다.", style = MaterialTheme.typography.bodySmall)
            }
            if (kind == AiSortKind.TODO || kind == AiSortKind.ROUTINE) OutlinedTextField(time, { time = it },
                label = { Text("시각 · HH:mm (없음 허용)") }, isError = !validTime)
            if (kind == AiSortKind.ROUTINE) {
                Text("하는 요일")
                Row { RoutineStatsCalculator.WEEK_ORDER.forEach { day ->
                    FilterChip(selected = days and RoutineSchedule.bit(day) != 0,
                        onClick = { days = RoutineSchedule.toggled(days, day) },
                        label = { Text(RoutineSchedule.shortLabel(day)) }, modifier = Modifier.weight(1f))
                } }
            }
            if (kind == AiSortKind.BOOK_QUOTE) {
                AiSortChoice("내 책", bookId, books.map { it.syncId to it.title }, { bookId = it })
                OutlinedTextField(page, { page = it }, label = { Text("쪽 (없음 허용)") })
            }
        } },
        confirmButton = { TextButton({
            val book = books.firstOrNull { it.syncId == bookId }
            onSave(AiSort.clean(p.copy(kind = kind, title = title, body = body, author = author,
                category = category.takeIf { it in categoryPool }.orEmpty(),
                dueDate = date, time = time, weekdays = RoutineSchedule.isoDaysOf(days),
                bookSyncId = bookId, bookTitle = book?.title.orEmpty(), page = page.toIntOrNull() ?: 0)))
        }, enabled = valid) { Text("고치기") } },
        dismissButton = { TextButton(onDismiss) { Text("취소") } })
}

@Composable
private fun AiSortChoice(label: String, value: String, choices: List<Pair<String, String>>,
                         onChoose: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, modifier) { Text("$label: ${choices.firstOrNull { it.first == value }?.second ?: "골라 주세요"}") }
        DropdownMenu(expanded, { expanded = false }) { choices.forEach { (key, name) ->
            DropdownMenuItem(text = { Text(name) }, onClick = { onChoose(key); expanded = false })
        } }
    }
}
