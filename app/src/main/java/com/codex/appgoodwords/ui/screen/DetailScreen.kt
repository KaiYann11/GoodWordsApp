package com.codex.appgoodwords.ui.screen

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import coil.compose.SubcomposeAsyncImage
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.QuoteRotation
import com.codex.appgoodwords.data.ConceptExplanation
import com.codex.appgoodwords.data.ContentMemoEntity
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.NoteQuoteSources
import com.codex.appgoodwords.data.RecordRef
import com.codex.appgoodwords.data.RoutineEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun DetailScreen(
    item: ContentItemEntity,
    confirmedToday: Boolean,
    onEdit: (ContentItemEntity) -> Unit,
    onDelete: (ContentItemEntity) -> Unit,
    onConfirm: (ContentItemEntity) -> Unit,
    onToggleFavorite: (ContentItemEntity) -> Unit,
    modifier: Modifier = Modifier,
    /** 홈·위젯·알림에 돌아오는 빈도를 바꿉니다(사용자가 정함, 2026-12-09). 읽는 종류에만 칩이 있습니다. */
    onRotation: (ContentItemEntity, QuoteRotation) -> Unit = { _, _ -> },
    /** 이 글귀에 달아 둔 메모. 최근 것이 위로 옵니다. */
    memos: List<ContentMemoEntity> = emptyList(),
    onSaveMemo: (String) -> Unit = {},
    onDeleteMemo: (ContentMemoEntity) -> Unit = {},
    /** 이 글귀에서 뽑아낸 루틴. 두 번 뽑지 않도록 보여 줍니다. */
    routinesFromItem: List<RoutineEntity> = emptyList(),
    /** 이 글귀를 오늘부터 밟을 루틴으로 옮깁니다. */
    onMakeRoutine: (String) -> Unit = {},
    /** 이 글귀를 할 일 하나로 옮깁니다. */
    onMakeTodo: (String) -> Unit = {},
    /**
     * 노트에서 고른 문장을 새 글귀로 담습니다(사용자가 정함, 2026-12-14). 메모·아이디어·공부 노트일 때만 넘기고
     * ([com.codex.appgoodwords.data.NoteQuoteSources]), null이면 "글귀로" 단추가 없습니다.
     * 본문이 비어 고를 문장이 없는 노트(사진 메모)에도 두지 않습니다.
     */
    onMakeQuote: ((String) -> Unit)? = null,
    onClassify: () -> Unit = {},
    onAiSort: (() -> Unit)? = null,
    aiSortBadge: String? = null,
    askingConcept: Boolean = false,
    onAskConcept: () -> Unit = {},
    /** 서버에 올라간 사진을 받는 데 씁니다. 비어 있으면 그 사진은 "서버 연결 필요"로 보입니다. */
    serverUrl: String = "",
    apiKey: String = "",
    /** 이어진 기록(기록 연결 2단계). 없으면 칸을 두지 않습니다. */
    connectionsHost: RecordConnectionsHost? = null,
    /** 공부 노트의 핵심 카드 칸(사용자가 정함, 2026-12-11). 공부 노트가 아니면 null이라 칸을 두지 않습니다. */
    studyCards: StudyCardsHost? = null
) {
    val context = LocalContext.current
    var showDeleteDialog by remember { mutableStateOf(false) }
    // 크게 보는 사진의 차례. null이면 닫혀 있습니다.
    var viewerIndex by remember(item.id) { mutableStateOf<Int?>(null) }
    var practiceKind by remember { mutableStateOf<PracticeKind?>(null) }
    var quoting by remember(item.id) { mutableStateOf(false) }
    val quoteFromMemo = onMakeQuote?.takeIf { item.body.isNotBlank() }
    // 단추 셋이 한 줄에 들도록 안쪽 여백을 줄입니다(기본 24dp면 작은 화면에서 "루틴으로"가 두 줄이 됩니다).
    val practicePadding = if (quoteFromMemo != null) PaddingValues(horizontal = 8.dp, vertical = 8.dp) else ButtonDefaults.ContentPadding
    var memoText by rememberSaveable(item.id) { mutableStateOf("") }
    val sortedMemos = remember(memos) { memos.sortedByDescending { it.createdAt } }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("삭제할까요?") },
            text = { Text("이 게시글과 관련 보관 정보가 기기에서 삭제됩니다.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDelete(item)
                    }
                ) {
                    Text("삭제")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("취소")
                }
            }
        )
    }

    viewerIndex?.let { index ->
        AttachmentViewerDialog(
            uris = item.imageUris,
            startIndex = index,
            onDismiss = { viewerIndex = null },
            serverUrl = serverUrl,
            apiKey = apiKey
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag(detailListTag),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f),
                                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DetailPill(
                                text = item.type.displayLabel(),
                                containerBrush = Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                                    )
                                ),
                                textColor = MaterialTheme.colorScheme.onPrimary
                            )
                            DetailPill(
                                text = item.category.ifBlank { "미분류" },
                                containerBrush = Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.secondaryContainer,
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    )
                                ),
                                textColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }

                        if (item.type.isReadingContent) DetailPill(
                            text = if (confirmedToday) "읽음" else "안읽음",
                            containerBrush = Brush.horizontalGradient(
                                listOf(
                                    if (confirmedToday) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surfaceVariant,
                                    if (confirmedToday) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primaryContainer
                                )
                            ),
                            textColor = if (confirmedToday) {
                                MaterialTheme.colorScheme.onSecondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (item.title.isNotBlank()) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text(
                                text = item.body.ifBlank { "본문 메모가 없습니다." },
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (item.author.isNotBlank()) {
                            Text(
                                text = "출처 · ${item.author}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (item.type == ContentType.VIDEO && item.sourceUrl.isNotBlank()) {
            item {
                VideoLinkPreview(
                    sourceUrl = item.sourceUrl,
                    thumbnailUrl = item.thumbnailUrl
                )
            }
        }

        if (item.imageUris.isNotEmpty() || item.videoUris.isNotEmpty()) {
            item {
                SectionCard(title = "첨부 미디어") {
                    // 작은 사진 줄이고 누르면 전체 화면입니다(사용자가 정함, 2026-11-15 — 일기·행복한 순간과 같게). 서버에 올라간
                    // 사진은 접속 키를 실어 받습니다. 예전에는 주소를 Coil에 그대로 넘겨, 동기화로 주소가 서버 것
                    // (`appgoodwords://`)으로 바뀐 사진이 "이미지를 불러오지 못했습니다"로 나왔습니다.
                    if (item.imageUris.isNotEmpty()) {
                        AttachmentThumbnails(
                            imageUris = item.imageUris,
                            videoUris = emptyList(),
                            serverUrl = serverUrl,
                            apiKey = apiKey,
                            onOpenImage = { index -> viewerIndex = index }
                        )
                    }

                    if (item.videoUris.isNotEmpty()) {
                        Text(
                            text = "영상",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        item.videoUris.forEach { videoUri ->
                            AttachmentVideo(uriString = videoUri, serverUrl = serverUrl, apiKey = apiKey)
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = "정보") {
                if (item.type.isReadingContent) {
                    MetaRow(label = "읽음 처리 수", value = "${item.showCount}회")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    MetaRow(
                        label = "최근 읽음",
                        value = item.lastShownAt?.let(::formatDateTime) ?: "아직 없음"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                }
                MetaRow(label = "생성일", value = formatDateTime(item.createdAt))

                if (item.tags.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "태그",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(item.tags) { tag ->
                                DetailPill(
                                    text = "#$tag",
                                    containerBrush = Brush.horizontalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                        )
                                    ),
                                    textColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (item.sourceUrl.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "원본 링크",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                text = item.sourceUrl,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 공부 노트는 적은 것보다 거기서 뽑은 핵심이 먼저 손이 갑니다. 그래서 본문 바로 아래입니다.
        studyCards?.let { host ->
            item {
                SectionCard(title = "핵심 카드 ${host.cards.size}") {
                    StudyCardSectionBody(host)
                }
            }
        }

        item {
            SectionCard(title = "빠른 작업") {
                // 공부 노트(예전 이름 개념)에서도 물어볼 수 있습니다. 직접 적어 둔 노트에는 아직 설명이 없고,
                // 받아 둔 설명이 아쉬울 때도 있습니다.
                if (item.type == ContentType.INBOX || item.type == ContentType.CONCEPT) {
                    val hasExplanation = memos.any { ConceptExplanation.fromMemo(it.body) != null }
                    Button(
                        onClick = onAskConcept,
                        enabled = !askingConcept,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                askingConcept -> "AI에게 묻는 중…"
                                hasExplanation -> "AI에게 다시 묻기"
                                else -> "AI에게 의미 묻기"
                            }
                        )
                    }
                }
                if (item.type == ContentType.INBOX && onAiSort != null) {
                    OutlinedButton(onClick = onAiSort, enabled = !askingConcept, modifier = Modifier.fillMaxWidth()) { Text("AI로 정리") }
                    aiSortBadge?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                }
                if (item.type == ContentType.INBOX) {
                    OutlinedButton(
                        onClick = onClassify,
                        enabled = !askingConcept,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("직접 분류하기")
                    }
                }
                if (item.type.isReadingContent) {
                    Button(
                        onClick = { onConfirm(item) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (confirmedToday) "안읽음으로 변경" else "읽음으로 변경")
                    }
                }

                OutlinedButton(
                    onClick = { shareContentItem(context, item) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("공유하기")
                }

                if (item.sourceUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.sourceUrl))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            try {
                                context.startActivity(intent)
                            } catch (_: ActivityNotFoundException) {
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("원본 링크 열기")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onEdit(item) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("편집")
                    }

                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("삭제")
                    }
                }

                OutlinedButton(
                    onClick = { onToggleFavorite(item) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (item.isFavorite) "즐겨찾기 해제" else "즐겨찾기 추가")
                }

                if (item.type.isReadingContent) {
                    QuoteRotationRow(rotation = item.rotation, onChange = { rotation -> onRotation(item, rotation) })
                }
            }
        }

        item {
            // 글귀 본문은 남이 쓴 말이라 고칠 수 없습니다. 그런데 읽을 때마다 드는 생각은
            // 다릅니다. 루틴처럼 옆에 붙여 두면 언제 무슨 생각을 했는지가 함께 남습니다.
            SectionCard(title = if (item.type == ContentType.CONCEPT) "AI 설명과 메모 ${memos.size}" else "메모 ${memos.size}") {
                OutlinedTextField(
                    value = memoText,
                    onValueChange = { memoText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(detailMemoFieldTag),
                    label = { Text(if (item.type == ContentType.CONCEPT) "이 노트에 남길 메모" else "이 글귀에 남길 생각") },
                    minLines = 2
                )
                Button(
                    onClick = {
                        onSaveMemo(memoText)
                        memoText = ""
                    },
                    enabled = memoText.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(detailSaveMemoTag)
                ) {
                    Text("메모 저장")
                }

                if (sortedMemos.isEmpty()) {
                    Text(
                        text = "아직 메모가 없습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    // 바깥이 이미 LazyColumn이라 여기서 또 스크롤을 두면 서로 잡아먹습니다.
                    sortedMemos.forEach { memo ->
                        ContentMemoRow(memo = memo, onDelete = { onDeleteMemo(memo) })
                    }
                }
            }
        }

        item {
            // 읽고 마는 대신 실천으로 옮기는 자리입니다. 모아 두는 것과 실천하는 것이 한 앱에
            // 있는데 그 사이를 잇는 길이 AI 추천에만 있었습니다.
            SectionCard(title = "실천으로 옮기기") {
                Text(
                    text = if (quoteFromMemo != null) "루틴이나 할 일로 만들거나, 마음에 남은 문장을 골라 글귀로 담습니다."
                    else "마음에 남은 글귀를 루틴이나 할 일로 만들어 둡니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (routinesFromItem.isNotEmpty()) {
                    // 이미 뽑아 둔 것을 알려 주지 않으면 같은 글귀로 같은 루틴을 또 만듭니다.
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "이 글귀에서 뽑은 루틴",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            routinesFromItem.forEach { routine ->
                                Text(
                                    text = "· ${routine.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { practiceKind = PracticeKind.ROUTINE },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(detailMakeRoutineTag),
                        contentPadding = practicePadding
                    ) {
                        Text("루틴으로")
                    }
                    OutlinedButton(
                        onClick = { practiceKind = PracticeKind.TODO },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(detailMakeTodoTag),
                        contentPadding = practicePadding
                    ) {
                        Text("할 일로")
                    }
                    if (quoteFromMemo != null) {
                        OutlinedButton(
                            onClick = { quoting = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(detailMakeQuoteTag),
                            contentPadding = practicePadding
                        ) {
                            Text("글귀로")
                        }
                    }
                }
            }
        }

        connectionsHost?.let { host ->
            item(key = "connections") {
                RecordConnectionsPanel(ref = RecordRef.of(item), host = host)
            }
        }
    }

    if (quoting && quoteFromMemo != null) {
        MemoQuoteDialog(
            body = item.body,
            sourceName = NoteQuoteSources.nameOf(item.type).ifBlank { "노트" },
            onDismiss = { quoting = false },
            onSave = { text ->
                quoting = false
                quoteFromMemo(text)
            }
        )
    }

    practiceKind?.let { kind ->
        PracticeDialog(
            kind = kind,
            initialTitle = practiceTitleOf(item),
            onDismiss = { practiceKind = null },
            onConfirm = { title ->
                when (kind) {
                    PracticeKind.ROUTINE -> onMakeRoutine(title)
                    PracticeKind.TODO -> onMakeTodo(title)
                }
                practiceKind = null
            }
        )
    }
}

internal const val detailMakeRoutineTag = "detail_make_routine"
internal const val detailMakeTodoTag = "detail_make_todo"
internal const val practiceTitleFieldTag = "practice_title_field"
internal const val detailMemoFieldTag = "detail_memo_field"
internal const val detailSaveMemoTag = "detail_save_memo"
internal const val detailMemoBodyTag = "detail_memo_body"

/** 화면이 LazyColumn이라, 시험이 아직 안 그려진 자리로 굴러가려면 목록을 집어야 합니다. */
internal const val detailListTag = "detail_list"

@Composable
private fun ContentMemoRow(
    memo: ContentMemoEntity,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = memo.body,
                    modifier = Modifier.testTag(detailMemoBodyTag),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = formatDateTime(memo.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "메모 삭제"
                )
            }
        }
    }
}

private enum class PracticeKind(val label: String) {
    ROUTINE("루틴"),
    TODO("할 일")
}

/**
 * 글귀에서 실천 이름을 뽑습니다.
 *
 * 본문을 그대로 넣지 않습니다. 글귀는 대개 한 문단이라 루틴 이름으로는 너무 길고,
 * 목록에서 잘려 무엇인지 알 수 없게 됩니다. 제목이 있으면 제목을, 없으면 첫 줄만 씁니다.
 * 어차피 다음 칸에서 고칠 수 있으니 여기서는 손이 덜 가는 쪽으로 채워 둡니다.
 */
private fun practiceTitleOf(item: ContentItemEntity): String {
    val source = item.title.ifBlank { item.body }
    val firstLine = source.trim().lineSequence().firstOrNull().orEmpty().trim()
    return firstLine.take(PRACTICE_TITLE_LIMIT).trim()
}

private const val PRACTICE_TITLE_LIMIT = 30

@Composable
private fun PracticeDialog(
    kind: PracticeKind,
    initialTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${kind.label}으로 만들기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (kind == PracticeKind.ROUTINE) {
                        "하루에 밟는 차례 맨 뒤에 붙습니다. 글귀 본문은 루틴 메모로 함께 옮깁니다."
                    } else {
                        "오늘 할 일로 담습니다. 날짜는 할 일 화면에서 바꿀 수 있습니다."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("이름") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(practiceTitleFieldTag)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onConfirm(title.trim()) }
            ) {
                Text("만들기")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
private fun VideoLinkPreview(
    sourceUrl: String,
    thumbnailUrl: String
) {
    val context = LocalContext.current
    val previewUrl = remember(sourceUrl, thumbnailUrl) {
        thumbnailUrl.takeIf { it.isNotBlank() } ?: deriveVideoThumbnailUrl(sourceUrl)
    }

    if (previewUrl == null) return

    SectionCard(title = "영상 링크") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "썸네일을 누르면 원본 영상 페이지로 이동합니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            RemoteOrLocalImage(
                source = previewUrl,
                contentDescription = "영상 썸네일",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clickable {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(sourceUrl))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try {
                            context.startActivity(intent)
                        } catch (_: ActivityNotFoundException) {
                        }
                    }
            )
            Text(
                text = sourceUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 이미지 로딩은 Coil에 맡깁니다.
 *
 * 직접 스레드를 띄워 받던 이전 방식은 캐시와 다운샘플링이 없어 스크롤할 때마다 다시 받고,
 * 큰 이미지에서 메모리를 통째로 잡아먹었습니다. content:// 로컬 파일과 http(s) 원격 주소를
 * 모두 같은 경로로 처리합니다.
 *
 * **붙여 둔 첨부는 여기로 넘기지 않습니다.** 서버가 보관하는 첨부(`appgoodwords://`)는 Coil이 열 줄 모르고 접속 키도
 * 실어야 해서 [attachmentImageRequest]로 받습니다([AttachmentThumbnails]). 지금은 영상 링크의 썸네일만 씁니다.
 */
@Composable
private fun RemoteOrLocalImage(
    source: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    SubcomposeAsyncImage(
        model = source,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Crop,
        loading = {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(strokeWidth = 2.dp)
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "이미지를 불러오지 못했습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun MetaRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun DetailPill(
    text: String,
    containerBrush: Brush,
    textColor: androidx.compose.ui.graphics.Color
) {
    Box(
        modifier = Modifier
            .background(containerBrush, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = textColor
        )
    }
}

private fun formatDateTime(timestamp: Long): String {
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    return Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(formatter)
}

// 이름은 한 곳(`ContentType.label`)에서 정합니다. 따로 적어 두면 종류가 늘 때 한쪽만 빠집니다.
private fun ContentType.displayLabel(): String = label

private fun deriveVideoThumbnailUrl(sourceUrl: String): String? {
    val uri = Uri.parse(sourceUrl)
    val host = uri.host.orEmpty().lowercase()
    val pathSegments = uri.pathSegments

    val videoId = when {
        "youtu.be" in host -> pathSegments.firstOrNull()
        "youtube.com" in host && uri.getQueryParameter("v") != null -> uri.getQueryParameter("v")
        "youtube.com" in host && pathSegments.firstOrNull() == "shorts" -> pathSegments.getOrNull(1)
        "youtube.com" in host && pathSegments.firstOrNull() == "embed" -> pathSegments.getOrNull(1)
        else -> null
    }?.substringBefore("?")

    return videoId?.takeIf { it.isNotBlank() }?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
}
