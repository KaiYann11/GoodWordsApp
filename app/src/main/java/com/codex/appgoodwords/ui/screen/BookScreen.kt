package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.BookDraft
import com.codex.appgoodwords.data.BookEntity
import com.codex.appgoodwords.data.RecordRef
import com.codex.appgoodwords.data.BookNotes

internal const val bookAddButtonTag = "book_add_button"
internal const val bookTitleInputTag = "book_title_input"
internal const val bookSaveButtonTag = "book_save_button"
internal const val bookQuoteBodyTag = "book_quote_body"
internal const val bookQuoteSaveTag = "book_quote_save"
internal const val bookProgressNoteInputTag = "book_progress_note_input"
internal const val bookProgressSaveTag = "book_progress_save"

internal fun bookExtractButtonTag(bookId: Long) = "book_extract_$bookId"

internal fun bookProgressButtonTag(bookId: Long) = "book_progress_$bookId"

internal fun bookReviewButtonTag(bookId: Long) = "book_review_$bookId"

/** 책 카드의 "메모 전체 보기"/"접기". */
internal fun bookNoteToggleTag(bookId: Long) = "book_note_toggle_$bookId"

/** 진도 줄을 눌러 날짜별 보기로 들어가는 자리. 진도를 적는 `bookProgressButtonTag`와 다릅니다. */
internal fun bookProgressOpenTag(bookId: Long) = "book_progress_open_$bookId"

/**
 * 읽고 있는 책과 읽은 책.
 *
 * 읽는 중인 책이 위로 옵니다. 다 읽은 책은 아래로 내려가 목록을 가리지 않습니다.
 * 읽는 중인 책에서는 그 자리에서 글귀를 뽑아 보관함에 넣을 수 있습니다.
 */
@Composable
fun BookScreen(
    books: List<BookEntity>,
    onSaveBook: (BookDraft) -> Unit,
    /** 책·읽은 쪽·그때 남긴 말. 남긴 말이 있으면 날짜·쪽 머리와 함께 독후감 끝에 붙습니다([BookNotes]). */
    onUpdateProgress: (Long, Int, String) -> Unit,
    onToggleFinished: (Long) -> Unit,
    onDeleteBook: (Long) -> Unit,
    onExtractQuote: (Long, String, Int) -> Unit,
    /** 독후감 화면을 엽니다. 긴 글이라 대화상자가 아니라 화면을 따로 씁니다. */
    onOpenReview: (Long) -> Unit,
    /** 날짜별 진행 화면을 엽니다. 카드에는 지금 몇 쪽인지만 있어 어제와 견줄 수 없습니다. */
    onOpenProgress: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** 책마다 그 책에서 뽑은 글귀가 몇 개인지. syncId로 셉니다. */
    quoteCountBySyncId: Map<String, Int> = emptyMap(),
    linkedQuotes: List<ContentItemEntity> = emptyList(),
    onOpenQuote: (ContentItemEntity) -> Unit = {},
    onEditQuote: (ContentItemEntity) -> Unit = {},
    /**
     * 책마다 진도나 다 읽음을 남긴 날이 며칠인지. syncId로 셉니다.
     *
     * 진도만 보면 "어디까지 왔는지"만 보이고 "얼마나 자주 폈는지"는 안 보입니다.
     * 독서를 하루의 걸음으로 삼은 사람에게는 그쪽이 더 중요합니다.
     */
    readingDaysBySyncId: Map<String, Int> = emptyMap(),
    /** 검색에서 고른 책. 그 자리로 굴려 주고 잠깐 강조합니다. */
    focusId: Long? = null,
    /** 사진에서 승인한 글귀 여러 개를 한 번에 넣습니다(알림 한 번). */
    onExtractQuotes: (Long, List<String>, Int) -> Unit = { id, texts, page -> texts.forEach { onExtractQuote(id, it, page) } },
    /** 이어진 기록(기록 연결 2단계). 카드에 "이어진 기록 N" 단추가 붙습니다. */
    connectionsHost: RecordConnectionsHost? = null
) {
    var quotesBookSyncId by rememberSaveable { mutableStateOf<String?>(null) }
    val quotesBook = books.firstOrNull { it.syncId == quotesBookSyncId }
    if (quotesBook != null) {
        val quotes = remember(linkedQuotes, quotesBook.syncId) {
            linkedQuotes.filter { it.type == ContentType.QUOTE && it.bookSyncId == quotesBook.syncId }
                .sortedWith(compareBy<ContentItemEntity> { if (it.bookPage > 0) it.bookPage else Int.MAX_VALUE }
                    .thenBy { it.createdAt }.thenBy { it.syncId })
        }
        AlertDialog(
            onDismissRequest = { quotesBookSyncId = null },
            title = { Text("${quotesBook.title} · 연결된 글귀 ${quotes.size}개") },
            text = {
                if (quotes.isEmpty()) {
                    Text("아직 연결된 글귀가 없습니다.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(quotes, key = { it.syncId }) { quote ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(if (quote.bookPage > 0) "${quote.bookPage}쪽" else "쪽수 미입력",
                                        style = MaterialTheme.typography.labelMedium)
                                    Text(quote.body, maxLines = 5, overflow = TextOverflow.Ellipsis)
                                    Row {
                                        TextButton(modifier = Modifier.testTag("book_quote_open_${quote.id}"), onClick = {
                                            quotesBookSyncId = null
                                            onOpenQuote(quote)
                                        }) { Text("전체 보기") }
                                        TextButton(modifier = Modifier.testTag("book_quote_edit_${quote.id}"), onClick = {
                                            quotesBookSyncId = null
                                            onEditQuote(quote)
                                        }) { Text("수정") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { quotesBookSyncId = null }) { Text("닫기") } }
        )
    }
    var editing by remember { mutableStateOf<BookDraft?>(null) }
    var pendingDelete by remember { mutableStateOf<BookEntity?>(null) }
    var progressTarget by remember { mutableStateOf<BookEntity?>(null) }
    var quoteTarget by remember { mutableStateOf<BookEntity?>(null) }

    val reading = books.filterNot { it.isFinished }
    val finished = books.filter { it.isFinished }

    val listState = rememberLazyListState()
    // 안내 카드 1 + (읽는 중 제목 1 + 읽는 중 책들) + (읽은 책 제목 1 + 읽은 책들) 순서입니다.
    val focusIndex = remember(focusId, reading, finished) {
        val inReading = reading.indexOfFirst { it.id == focusId }
        if (inReading >= 0) return@remember 2 + inReading

        val inFinished = finished.indexOfFirst { it.id == focusId }
        if (inFinished < 0) return@remember null
        // 읽는 중이 없으면 그 묶음(제목 + 책들)이 통째로 빠집니다.
        val readingBlock = if (reading.isEmpty()) 0 else 1 + reading.size
        2 + readingBlock + inFinished
    }
    ScrollToFocus(listState = listState, index = focusIndex, key = focusId)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("독서", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "읽고 있는 책의 진도를 남기고, 그 자리에서 좋은 글귀를 뽑아 보관함에 넣을 수 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { editing = BookDraft() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(bookAddButtonTag)
                    ) {
                        Text("책 추가")
                    }
                }
            }
        }

        if (books.isEmpty()) {
            item {
                Text(
                    text = "아직 담아 둔 책이 없습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (reading.isNotEmpty()) {
            item { SectionTitle("읽고 있는 책 ${reading.size}권") }
            items(reading, key = { it.id }) { book ->
                BookCard(
                    book = book,
                    focused = book.id == focusId,
                    focusKey = focusId,
                    quoteCount = quoteCountBySyncId[book.syncId] ?: 0,
                    readingDays = readingDaysBySyncId[book.syncId] ?: 0,
                    onEdit = { editing = BookDraft.from(book) },
                    onProgress = { progressTarget = book },
                    onToggleFinished = { onToggleFinished(book.id) },
                    onExtract = { quoteTarget = book },
                    onOpenQuotes = { quotesBookSyncId = book.syncId },
                    onOpenReview = { onOpenReview(book.id) },
                    onOpenProgress = { onOpenProgress(book.id) },
                    onDelete = { pendingDelete = book },
                    connectionsHost = connectionsHost
                )
            }
        }

        if (finished.isNotEmpty()) {
            item { SectionTitle("읽은 책 ${finished.size}권") }
            items(finished, key = { it.id }) { book ->
                BookCard(
                    book = book,
                    focused = book.id == focusId,
                    focusKey = focusId,
                    quoteCount = quoteCountBySyncId[book.syncId] ?: 0,
                    readingDays = readingDaysBySyncId[book.syncId] ?: 0,
                    onEdit = { editing = BookDraft.from(book) },
                    onProgress = { progressTarget = book },
                    onToggleFinished = { onToggleFinished(book.id) },
                    onExtract = { quoteTarget = book },
                    onOpenQuotes = { quotesBookSyncId = book.syncId },
                    onOpenReview = { onOpenReview(book.id) },
                    onOpenProgress = { onOpenProgress(book.id) },
                    onDelete = { pendingDelete = book },
                    connectionsHost = connectionsHost
                )
            }
        }
    }

    editing?.let { draft ->
        BookEditDialog(
            draft = draft,
            onDismiss = { editing = null },
            onSave = {
                onSaveBook(it)
                editing = null
            }
        )
    }

    progressTarget?.let { book ->
        ProgressDialog(
            book = book,
            onDismiss = { progressTarget = null },
            onExtractQuotes = { texts, page -> onExtractQuotes(book.id, texts, page) },
            onSave = { page, reviewNote ->
                onUpdateProgress(book.id, page, reviewNote)
                progressTarget = null
            }
        )
    }

    quoteTarget?.let { book ->
        QuoteDialog(
            book = book,
            onDismiss = { quoteTarget = null },
            onSave = { body, page ->
                onExtractQuote(book.id, body, page)
                quoteTarget = null
            }
        )
    }

    pendingDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("책을 지울까요?") },
            text = { Text("${book.title}을(를) 목록에서 지웁니다. 이 책에서 뽑아 둔 글귀는 보관함에 남습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteBook(book.id)
                    pendingDelete = null
                }) {
                    Text("지우기")
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("취소") } }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun BookCard(
    book: BookEntity,
    quoteCount: Int,
    readingDays: Int = 0,
    onOpenQuotes: () -> Unit = {},
    onOpenReview: () -> Unit = {},
    onOpenProgress: () -> Unit = {},
    onEdit: () -> Unit,
    onProgress: () -> Unit,
    onToggleFinished: () -> Unit,
    onExtract: () -> Unit,
    onDelete: () -> Unit,
    focused: Boolean = false,
    focusKey: Any? = null,
    connectionsHost: RecordConnectionsHost? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .focusHighlight(focused = focused, key = focusKey)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        textDecoration = if (book.isFinished) TextDecoration.LineThrough else null
                    )
                    Text(
                        text = book.displayAuthor,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = "지우기")
                }
            }

            // 진도 줄을 그대로 눌러 날짜별 보기로 들어갑니다. 버튼을 또 늘리면 카드가 버튼밭이 되고,
            // 정작 자주 쓰는 "글귀 뽑기"와 "진도 기록"이 묻힙니다.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraSmall)
                    .clickable(role = Role.Button, onClick = onOpenProgress)
                    .testTag(bookProgressOpenTag(book.id))
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = progressText(book),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "날짜별 보기",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                // 전체 쪽수를 모르면 막대를 그리지 않습니다. 0%라고 단정하면 안 읽은 것처럼 보입니다.
                book.progress?.let { ratio ->
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (book.note.isNotBlank()) {
                BookNote(bookId = book.id, note = book.note)
            }
            if (quoteCount > 0 || readingDays > 0 || connectionsHost != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (readingDays > 0) {
                        Text(
                            text = "읽은 날 ${readingDays}일",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (quoteCount > 0) {
                        TextButton(
                            onClick = onOpenQuotes,
                            modifier = Modifier.testTag("book_quotes_${book.id}")
                        ) { Text("연결된 글귀 ${quoteCount}개 ›") }
                    }
                    connectionsHost?.let { host -> ConnectionsTextButton(ref = RecordRef.of(book), host = host) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onExtract,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(bookExtractButtonTag(book.id))
                ) {
                    Text("글귀 뽑기")
                }
                OutlinedButton(
                    onClick = onProgress,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(bookProgressButtonTag(book.id))
                ) {
                    Text("진도 기록")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onOpenReview,
                    modifier = Modifier.testTag(bookReviewButtonTag(book.id))
                ) {
                    // 한 자라도 적어 두었으면 "이어 쓰기"입니다. 빈 화면과 쓰던 글은 다른 마음가짐입니다.
                    Text(if (book.hasReview) "독후감 이어 쓰기" else "독후감 쓰기")
                }
                TextButton(onClick = onEdit) { Text("수정") }
                TextButton(onClick = onToggleFinished) {
                    Text(if (book.isFinished) "다시 읽는 중" else "다 읽음")
                }
            }
        }
    }
}

/** 접어 둘 때 한 기록이 차지할 수 있는 줄. 넘으면 그 기록도 잘리고 "메모 전체 보기"가 나옵니다. */
private const val NOTE_ENTRY_MAX_LINES = 3

/**
 * 책 메모. 끝의 두 줄만 보이고 눌러서 펼칩니다(사용자가 정함, 2026-11-08). 다 보이면 메모가 길수록 카드가 길어져 다른 책이 밀려납니다.
 *
 * 진도를 적을 때 남긴 말은 이제 독후감에 붙어([BookNotes], 2026-11-09) 메모는 수정 창에서 적은 것뿐이지만,
 * 1.21.0이 한 줄씩 쌓아 둔 메모가 남아 있어 접는 것은 그대로 둡니다.
 */
@Composable
private fun BookNote(bookId: Long, note: String) {
    val lines = remember(note) { BookNotes.lines(note) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 아주 긴 한 줄도 접힙니다. 잘렸는지는 그려 봐야 알아서, 그린 뒤에 알게 되면 펼칠 길을 엽니다.
    var clipped by remember(note) { mutableStateOf(false) }
    val hidden = (lines.size - BookNotes.COLLAPSED_LINES).coerceAtLeast(0)
    val expandable = hidden > 0 || clipped

    Column {
        if (expanded && expandable) {
            Text(note.trim(), style = MaterialTheme.typography.bodyMedium)
        } else {
            if (hidden > 0) {
                Text(
                    text = "…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            lines.takeLast(BookNotes.COLLAPSED_LINES).forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = NOTE_ENTRY_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (it.hasVisualOverflow) clipped = true }
                )
            }
        }
        if (expandable) {
            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.testTag(bookNoteToggleTag(bookId))
            ) {
                Text(if (expanded) "접기" else "메모 전체 보기 (${lines.size}줄)")
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun progressText(book: BookEntity): String {
    val percent = book.progress?.let { " · ${(it * 100).toInt()}%" }.orEmpty()
    return if (book.totalPages > 0) {
        "${book.currentPage} / ${book.totalPages}쪽$percent"
    } else if (book.currentPage > 0) {
        // 전체 쪽수를 모를 때도 어디까지 읽었는지는 남길 수 있어야 합니다.
        "${book.currentPage}쪽까지"
    } else {
        if (book.isFinished) "다 읽음 · 쪽수 모름" else "쪽수 기록 전"
    }
}

@Composable
private fun BookEditDialog(
    draft: BookDraft,
    onDismiss: () -> Unit,
    onSave: (BookDraft) -> Unit
) {
    var current by remember { mutableStateOf(draft) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.id == 0L) "책 추가" else "책 수정") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = current.title,
                    onValueChange = { current = current.copy(title = it) },
                    label = { Text("제목") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(bookTitleInputTag)
                )
                OutlinedTextField(
                    value = current.author,
                    onValueChange = { current = current.copy(author = it) },
                    label = { Text("저자 (선택)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = current.currentPageText,
                        onValueChange = { value -> current = current.copy(currentPageText = value.digitsOnly()) },
                        label = { Text("읽은 쪽") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = current.totalPagesText,
                        onValueChange = { value -> current = current.copy(totalPagesText = value.digitsOnly()) },
                        label = { Text("전체 쪽 (선택)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = current.note,
                    onValueChange = { current = current.copy(note = it) },
                    label = { Text("메모 (선택)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = current.canSave,
                onClick = { onSave(current) },
                modifier = Modifier.testTag(bookSaveButtonTag)
            ) {
                Text("저장")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
private fun ProgressDialog(
    book: BookEntity,
    onDismiss: () -> Unit,
    onSave: (Int, String) -> Unit,
    onExtractQuotes: (List<String>, Int) -> Unit = { _, _ -> }
) {
    var pageText by remember { mutableStateOf(if (book.currentPage > 0) book.currentPage.toString() else "") }
    var reviewNote by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("어디까지 읽었나요?") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { pageText = it.digitsOnly() },
                    label = { Text("읽은 쪽") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (book.totalPages > 0) {
                    Text(
                        text = "전체 ${book.totalPages}쪽. 마지막 쪽에 닿으면 다 읽은 책으로 옮깁니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = reviewNote,
                    onValueChange = { reviewNote = it },
                    label = { Text("독후감에 남길 말 (선택)") },
                    minLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(bookProgressNoteInputTag)
                )
                Text(
                    text = "적으면 날짜·쪽과 함께 독후감 끝에 붙습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // 사진에서 글귀(사용자가 정함, 2026-12-01). 독후감에 넣을 글은 위 칸에 붙어 저장할 때 날짜·쪽과 함께 들어갑니다.
                PhotoQuoteButton(
                    currentPage = pageText.toIntOrNull() ?: book.currentPage,
                    onApprove = { approval ->
                        if (approval.target != PhotoQuoteTarget.REVIEW) onExtractQuotes(approval.texts, approval.page)
                        if (approval.target != PhotoQuoteTarget.QUOTE) {
                            val joined = approval.texts.joinToString("\n")
                            reviewNote = if (reviewNote.isBlank()) joined else reviewNote.trimEnd() + "\n" + joined
                        }
                        // 사진 속 쪽이 적어 둔 쪽보다 뒤면 진도도 그 쪽으로 옮겨 둡니다.
                        if (approval.page > (pageText.toIntOrNull() ?: 0)) pageText = approval.page.toString()
                    }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(pageText.trim().toIntOrNull() ?: 0, reviewNote) },
                modifier = Modifier.testTag(bookProgressSaveTag)
            ) {
                Text("저장")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
private fun QuoteDialog(
    book: BookEntity,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit
) {
    var body by remember { mutableStateOf("") }
    var pageText by remember { mutableStateOf(if (book.currentPage > 0) book.currentPage.toString() else "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("글귀 뽑기") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "${book.title} · ${book.displayAuthor}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("마음에 남은 문장") },
                    minLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .longTextBox()
                        .testTag(bookQuoteBodyTag)
                )
                OutlinedTextField(
                    value = pageText,
                    onValueChange = { pageText = it.digitsOnly() },
                    label = { Text("쪽 (선택)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "저자와 제목은 책에서 채웁니다. 적은 쪽이 지금 진도보다 뒤면 진도도 함께 옮깁니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = body.isNotBlank(),
                onClick = { onSave(body, pageText.trim().toIntOrNull() ?: 0) },
                modifier = Modifier.testTag(bookQuoteSaveTag)
            ) {
                Text("보관함에 넣기")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

/** 숫자만 남깁니다. 문자가 섞이면 쪽수를 못 읽어 진도가 0으로 떨어집니다. */
private fun String.digitsOnly(): String = filter { it.isDigit() }.take(6)
