package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.BookEntity
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentMemoEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.ConceptExplanation
import com.codex.appgoodwords.data.StudyCardEntity
import com.codex.appgoodwords.data.StudyCards
import java.time.LocalDate

internal const val inboxPasteTag = "inbox_paste"
internal const val collectionAddTag = "collection_add"
internal fun inboxClassifyTag(id: Long) = "inbox_classify_$id"
internal fun askConceptTag(id: Long) = "ask_concept_$id"
internal fun collectionAttachmentsTag(id: Long) = "collection_attachments_$id"
internal fun collectionStudyCardsTag(id: Long) = "collection_study_cards_$id"

/** 공부 노트 목록에서 노트마다 적는 한 줄: 카드 몇 장, 그중 오늘 볼 차례 몇 장. 카드가 없으면 null입니다. */
internal fun studyCardsLine(cards: List<StudyCardEntity>, today: LocalDate): String? {
    if (cards.isEmpty()) return null
    val due = cards.count { it.box <= 0 || StudyCards.dueDateOf(it)?.isAfter(today) != true }
    return if (due > 0) "핵심 카드 ${cards.size}장 · 오늘 볼 차례 ${due}장" else "핵심 카드 ${cards.size}장"
}

/**
 * 수집한 글과 정리한 메모는 읽음 횟수를 세지 않고 최신순으로 찾습니다.
 *
 * **임시저장소를 거치지 않고도 담을 수 있어야 합니다([onAddNew]).** 여기 모이는 것이 늘
 * 남이 보내 준 글은 아닙니다. 메모도 개념도 그냥 떠올라서 적을 때가 있는데, 그때마다
 * 임시저장소에 넣고 다시 옮기게 하면 한 번에 끝날 일이 두 번이 됩니다.
 */
@Composable
fun TextCollectionScreen(
    items: List<ContentItemEntity>,
    collectionType: ContentType,
    onOpenItem: (ContentItemEntity) -> Unit,
    modifier: Modifier = Modifier,
    contentMemos: List<ContentMemoEntity> = emptyList(),
    /** 공부 노트의 핵심 카드. 노트마다 몇 장인지 적고, 찾기에도 씁니다. */
    studyCards: List<StudyCardEntity> = emptyList(),
    onPaste: (String) -> Unit = {},
    onClassifyItem: (ContentItemEntity) -> Unit = {},
    onAiSort: ((ContentItemEntity) -> Unit)? = null,
    aiSortBadges: Map<String, String> = emptyMap(),
    askingConceptId: Long? = null,
    /** 걸어 두지 않으면 묻는 단추를 아예 두지 않습니다. */
    onAskConcept: ((ContentItemEntity) -> Unit)? = null,
    /** 걸어 두면 이 자리에 바로 적어 담는 단추가 생깁니다. */
    onAddNew: (() -> Unit)? = null
) {
    val isInbox = collectionType == ContentType.INBOX
    val isConcept = collectionType == ContentType.CONCEPT
    var query by rememberSaveable(collectionType) { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val label = when (collectionType) {
        ContentType.INBOX -> "임시저장소"
        ContentType.CONCEPT -> "공부"
        else -> "메모"
    }
    val memoBodiesByItem = contentMemos.groupBy { it.contentItemId }
    val cardsByNote = remember(studyCards) { studyCards.groupBy { it.noteSyncId } }
    val today = remember { LocalDate.now() }
    val filtered = items.filter { item ->
        query.isBlank() || (listOf(item.title, item.body, item.sourceUrl, item.tags.joinToString(" ")) +
            memoBodiesByItem[item.id].orEmpty().map { it.body } +
            cardsByNote[item.syncId].orEmpty().flatMap { listOf(it.question, it.answer) })
            .any { it.contains(query.trim(), ignoreCase = true) }
    }.sortedByDescending { it.createdAt }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "$label ${items.size}",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (isInbox) {
                        Button(
                            onClick = { onPaste(clipboard.getText()?.text.orEmpty()) },
                            modifier = Modifier.testTag(inboxPasteTag)
                        ) {
                            Text("붙여넣기")
                        }
                    }
                    if (onAddNew != null) {
                        Button(onClick = onAddNew, modifier = Modifier.testTag(collectionAddTag)) {
                            Text("+ 직접 쓰기")
                        }
                    }
                }
                Text(
                    text = when {
                        isInbox -> "먼저 담아 두고, AI에게 뜻을 묻거나 직접 정리하세요."
                        isConcept -> "공부한 것을 적고 핵심을 물음·답 카드로 뽑아 두면, 볼 날이 된 카드가 홈 '오늘' 칸에 나옵니다."
                        else -> "참고할 정보와 문장을 모아 둔 곳입니다."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("$label 검색") },
                    singleLine = true,
                    trailingIcon = if (query.isNotEmpty()) {
                        { TextButton(onClick = { query = "" }) { Text("지우기") } }
                    } else null,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyCard(
                    title = if (query.isNotBlank()) "검색 결과가 없습니다."
                        else if (isInbox) "정리할 글이 없습니다."
                        else if (isConcept) "아직 공부 노트가 없습니다."
                        else "아직 메모가 없습니다.",
                    body = if (query.isNotBlank()) "다른 검색어로 찾아보세요."
                        else if (isInbox) "다른 앱에서 텍스트를 공유하거나, 복사한 뒤 위의 붙여넣기를 눌러 주세요."
                        else if (isConcept) "공부한 것이나 모르는 용어를 직접 적어 보세요. 임시저장소에서 골라 AI에게 뜻을 물어도 됩니다."
                        else "직접 쓰거나, 임시저장소에서 글을 골라 메모로 옮겨 보세요."
                )
            }
        }
        items(filtered, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenItem(item) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (item.body.isNotBlank() && !item.body.startsWith(item.title)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                    }
                    Text(
                        text = item.body.ifBlank { item.title },
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (item.sourceUrl.isNotBlank()) {
                        Text(
                            text = item.sourceUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    // 사진은 그리지 않고 몇 장인지만 적습니다(사용자가 정함, 2026-11-15 — 목록이 가볍게). 사진은 상세에서 봅니다.
                    attachmentCountLine(item)?.let { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag(collectionAttachmentsTag(item.id))
                        )
                    }
                    if (isConcept) {
                        studyCardsLine(cardsByNote[item.syncId].orEmpty(), today)?.let { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag(collectionStudyCardsTag(item.id))
                            )
                        }
                    }
                    val explanation = if (isConcept) {
                        memoBodiesByItem[item.id]
                            .orEmpty()
                            .sortedBy { it.createdAt }
                            .firstNotNullOfOrNull { ConceptExplanation.fromMemo(it.body) }
                    } else null
                    explanation?.let {
                        Text("AI 설명", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 8,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isInbox && onAiSort != null) {
                        OutlinedButton(onClick = { onAiSort(item) }, enabled = askingConceptId == null,
                            modifier = Modifier.fillMaxWidth().testTag("inbox_ai_sort_${item.id}")) { Text("AI로 정리") }
                        aiSortBadges[item.syncId]?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                    }
                    if ((isInbox || isConcept) && onAskConcept != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { onAskConcept(item) },
                                enabled = askingConceptId == null,
                                modifier = Modifier.fillMaxWidth().testTag(askConceptTag(item.id))
                            ) {
                                Text(
                                    when {
                                        askingConceptId == item.id -> "AI에게 묻는 중…"
                                        // 이미 받아 둔 답이 있으면 덮어쓰게 되므로 미리 알려 줍니다.
                                        explanation != null -> "AI에게 다시 묻기"
                                        else -> "AI에게 의미 묻기"
                                    }
                                )
                            }
                            if (isInbox) {
                                OutlinedButton(
                                    onClick = { onClassifyItem(item) },
                                    enabled = askingConceptId == null,
                                    modifier = Modifier.fillMaxWidth().testTag(inboxClassifyTag(item.id))
                                ) {
                                    Text("직접 분류하기")
                                }
                            }
                        }
                    } else if (isInbox) {
                        OutlinedButton(
                            onClick = { onClassifyItem(item) },
                            enabled = askingConceptId == null,
                            modifier = Modifier.fillMaxWidth().testTag(inboxClassifyTag(item.id))
                        ) {
                            Text("직접 분류하기")
                        }
                    }
                }
            }
        }
    }
}

/** 붙여 둔 것의 수("사진 3 · 동영상 1"). 없으면 null입니다. 일기 목록과 같은 말을 씁니다. */
private fun attachmentCountLine(item: ContentItemEntity): String? = buildList {
    if (item.imageUris.isNotEmpty()) add("사진 ${item.imageUris.size}")
    if (item.videoUris.isNotEmpty()) add("동영상 ${item.videoUris.size}")
}.joinToString(" · ").ifBlank { null }

@Composable
fun ClassifyInboxDialog(
    item: ContentItemEntity,
    saving: Boolean,
    onSelect: (ContentType) -> Unit,
    onDismiss: () -> Unit,
    books: List<BookEntity> = emptyList(),
    onBookReview: ((String) -> Unit)? = null
) {
    var choosingBook by rememberSaveable(item.syncId) { mutableStateOf(false) }
    if (choosingBook && onBookReview != null) {
        InboxBookReviewDialog(books, saving, onBookReview, { choosingBook = false })
        return
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("어디로 옮길까요?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.body.ifBlank { item.title }, maxLines = 4, overflow = TextOverflow.Ellipsis)
                listOf(
                    ContentType.MEMO to "메모로 이동",
                    ContentType.QUOTE to "글귀로 이동",
                    ContentType.IDEA to "아이디어로 이동"
                ).forEach { (type, label) ->
                    TextButton(
                        onClick = { onSelect(type) },
                        enabled = !saving,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(label) }
                }
                if (onBookReview != null) TextButton(
                    onClick = { choosingBook = true }, enabled = !saving,
                    modifier = Modifier.fillMaxWidth().testTag("inbox_to_review")
                ) { Text("독후감에 추가") }
                if (saving) Text("옮기는 중…")
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("취소") }
        }
    )
}


/** 책은 syncId로 선택하고, 마지막 확인 전까지 원문은 바꾸지 않습니다. */
@Composable
internal fun InboxBookReviewDialog(
    books: List<BookEntity>,
    saving: Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val book = books.firstOrNull { it.syncId == selected }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("독후감에 추가") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("기존 독후감 끝에 글을 추가합니다. 원문과 첨부·덧메모는 책에 연결된 메모로 보관합니다.")
                if (books.isEmpty()) Text("먼저 독서에서 책을 추가해 주세요.")
                else {
                    OutlinedTextField(query, { query = it }, enabled = !saving,
                        label = { Text("책 제목·저자 검색") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    val matches = books.filter { query.isBlank() || it.title.contains(query, true) || it.author.contains(query, true) }
                    if (matches.isEmpty()) Text("일치하는 책이 없습니다.")
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                        items(matches, key = { it.syncId }) { candidate ->
                            TextButton(onClick = { selected = candidate.syncId }, enabled = !saving,
                                modifier = Modifier.fillMaxWidth().testTag("inbox_review_book_${candidate.syncId}")) {
                                Text((if (selected == candidate.syncId) "✓ " else "") + candidate.title +
                                    candidate.author.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
                            }
                        }
                    }
                    if (book != null) Text("선택한 책: ${book.title}")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { book?.let { onSave(it.syncId) } }, enabled = !saving && book != null,
                modifier = Modifier.testTag("inbox_review_save")) { Text(if (saving) "추가하는 중…" else "추가") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("취소") } }
    )
}
