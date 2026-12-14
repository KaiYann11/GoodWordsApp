package com.codex.appgoodwords.ui.screen

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.DiaryAnswers
import com.codex.appgoodwords.data.DiaryDraft
import com.codex.appgoodwords.data.DiaryEntity
import com.codex.appgoodwords.data.RecordRef
import com.codex.appgoodwords.data.DiaryKind
import com.codex.appgoodwords.data.DiaryMood
import com.codex.appgoodwords.data.DiaryWeather
import java.time.LocalDate

/** 모아 보기로 가는 길. 일기 화면에는 버튼이 여럿이라 표식으로 짚습니다. */
internal const val diaryGalleryButtonTag = "diary_gallery_button"

internal const val diaryWriteButtonTag = "diary_write_button"
internal const val diaryBodyTag = "diary_body"
internal const val diarySaveButtonTag = "diary_save_button"

/** 날씨·기분 칩은 개수가 많아 하나씩 태그를 답니다. 테스트에서 특정 칩만 누르기 위한 것입니다. */
internal fun diaryWeatherChipTag(weather: DiaryWeather) = "diary_weather_${weather.name}"

internal fun diaryMoodChipTag(mood: DiaryMood) = "diary_mood_${mood.name}"

internal fun diaryKindChipTag(kind: DiaryKind) = "diary_kind_${kind.name}"

/** 목록의 일기 하나. 누르면 펼쳐집니다. */
internal fun diaryCardTag(id: Long) = "diary_card_$id"

/** 물음 칸도 순서대로 태그를 답니다. */
internal fun diaryAnswerTag(index: Int) = "diary_answer_$index"

/**
 * 날짜별 일기.
 *
 * 첨부는 URI만 들고 있습니다. 파일은 앱 밖에 있어서, 원본이 지워지면 첨부도 열리지 않습니다.
 * 다른 기기로 동기화해도 파일 자체는 가지 않습니다.
 */
@Composable
fun DiaryScreen(
    diaries: List<DiaryEntity>,
    today: LocalDate,
    onSaveDiary: (DiaryDraft) -> Unit,
    onDeleteDiary: (Long) -> Unit,
    modifier: Modifier = Modifier,
    /** 서버가 보관하는 첨부를 받아올 주소. 서버를 안 쓰면 비어 있고, 그 첨부는 자리만 보입니다. */
    serverUrl: String = "",
    apiKey: String = "",
    /** 검색에서 고른 일기. 그 자리로 굴려 주고 잠깐 강조합니다. */
    focusId: Long? = null,
    /** 붙여 둔 사진을 한자리에 모아 봅니다. */
    onOpenGallery: () -> Unit = {},
    /**
     * 일기를 열 때 잠금을 물을지.
     *
     * 날짜와 기분은 그대로 보입니다. 그것까지 가리면 목록이 아무 뜻 없는 줄이 되어
     * 무엇을 열지 고를 수조차 없습니다. 가리는 것은 본문이고, 제목이 비었을 때 대신 나오는
     * 본문 첫 줄도 함께 가립니다.
     */
    locked: Boolean = false,
    /** 잠금을 풀어 달라고 묻습니다. 풀리면 받은 것을 부릅니다. */
    onRequestUnlock: (() -> Unit) -> Unit = {},
    /** 이어진 기록(기록 연결 2단계). 펼친 일기에 "이어진 기록 N" 단추가 붙습니다. */
    connectionsHost: RecordConnectionsHost? = null
) {
    var editing by remember { mutableStateOf<DiaryDraft?>(null) }
    var pendingDelete by remember { mutableStateOf<DiaryEntity?>(null) }
    /** 크게 보고 있는 사진. null이면 닫힌 상태입니다. */
    var viewing by remember { mutableStateOf<ViewedAttachments?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    /**
     * 펼쳐 둔 일기.
     *
     * 목록은 제목만 보여 주고 누르면 펼칩니다. 일기는 길어서 다 펼쳐 두면 어제 것을 보려고도
     * 한참 굴려야 합니다. 여럿을 함께 펼칠 수 있게 집합으로 들고 있습니다. 하나만 열리게 하면
     * 두 날을 나란히 볼 수 없습니다.
     */
    var expandedIds by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    /**
     * 이번에 한 번 풀었는지.
     *
     * 일기 하나를 열 때마다 물으면, 어제와 오늘을 견주어 보려는 것만으로도 지문을 여러 번
     * 대야 합니다. 한 번 풀면 이 화면을 떠날 때까지 열어 둡니다. 저장하지 않으므로 앱이
     * 다시 뜨면 다시 묻습니다.
     */
    var unlocked by remember(locked) { mutableStateOf(false) }
    val needsUnlock = locked && !unlocked

    val listState = rememberLazyListState()
    // 맨 위 안내 카드 하나를 지나야 목록이 시작합니다.
    val focusIndex = remember(focusId, diaries) {
        diaries.indexOfFirst { it.id == focusId }.takeIf { it >= 0 }?.plus(1)
    }
    ScrollToFocus(listState = listState, index = focusIndex, key = focusId)

    // 검색에서 찾아온 일기는 펼쳐 둡니다. 찾던 말이 본문 안에 있는데 접혀 있으면
    // 데려다 놓고도 못 보여 주는 셈입니다.
    // 잠겨 있으면 검색에서 찾아왔더라도 저절로 펼치지 않습니다. 물어보지도 않고 여는 셈입니다.
    LaunchedEffect(focusId, needsUnlock) {
        if (!needsUnlock) focusId?.let { expandedIds = expandedIds + it }
    }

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
                    Text("일기", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "날씨와 기분을 고르고 사진·동영상·음성 파일을 붙일 수 있습니다. " +
                            "쓸 말이 떠오르지 않는 날에는 감사·반성을 골라 물음에 답만 해도 됩니다. " +
                            "하루에 여러 번 써도 됩니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onOpenGallery,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(diaryGalleryButtonTag)
                    ) {
                        Text("붙여 둔 사진 모아 보기")
                    }
                    Button(
                        onClick = { editing = DiaryDraft(entryDate = today) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(diaryWriteButtonTag)
                    ) {
                        Text("오늘 일기 쓰기")
                    }
                }
            }
        }

        if (diaries.isEmpty()) {
            item {
                Text(
                    text = "아직 쓴 일기가 없습니다.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(diaries, key = { it.id }) { diary ->
            val expanded = diary.id in expandedIds && !needsUnlock
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusHighlight(focused = diary.id == focusId, key = focusId)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        // 제목 줄 전체가 펼치기 버튼입니다. 화살표만 누르게 하면 과녁이 너무 작습니다.
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                when {
                                    expanded -> expandedIds = expandedIds - diary.id
                                    needsUnlock -> onRequestUnlock {
                                        unlocked = true
                                        expandedIds = expandedIds + diary.id
                                    }
                                    else -> expandedIds = expandedIds + diary.id
                                }
                            }
                            .testTag(diaryCardTag(diary.id))
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = listOfNotNull(
                                    diary.entryDate,
                                    diary.kindOption.takeIf { it.isGuided }?.let { "${it.label} 일기" },
                                    diary.weatherOption?.let { "${it.emoji} ${it.label}" },
                                    diary.moodOption?.let { "${it.emoji} ${it.label}" },
                                    // 접혀 있어도 안에 무엇이 있는지는 알려 줍니다. 안 그러면 열어 봐야 압니다.
                                    attachmentSummary(diary).takeIf { !expanded && it.isNotBlank() },
                                    "잠김".takeIf { needsUnlock }
                                ).joinToString("  ·  "),
                                style = MaterialTheme.typography.labelMedium
                            )
                            // 제목이 비면 본문 첫 줄이 대신 나옵니다. 잠긴 동안에는 그것도 본문입니다.
                            if (diary.displayTitle.isNotBlank() && !needsUnlock) {
                                Text(diary.displayTitle, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "접기" else "펼치기",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (expanded) {
                        // 물음과 답을 함께 보여 줍니다. 답만 있으면 무엇에 답한 것인지 알 수 없습니다.
                        diary.filledAnswers.forEach { (prompt, answer) ->
                            Column {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(answer, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (diary.body.isNotBlank()) {
                            Text(diary.body, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (diary.hasAttachments) {
                            Text(
                                text = attachmentSummary(diary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            AttachmentThumbnails(
                                imageUris = diary.imageUris,
                                videoUris = diary.videoUris,
                                serverUrl = serverUrl,
                                apiKey = apiKey,
                                onOpenImage = { index ->
                                    viewing = ViewedAttachments(diary.imageUris, index)
                                },
                                onOpenVideo = { index -> playing = diary.videoUris.getOrNull(index) }
                            )
                        }
                        // 고치기와 지우기는 펼쳤을 때만 둡니다. 접힌 목록에 버튼이 줄지어 있으면
                        // 훑어보다가 잘못 누르기 쉽습니다.
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { editing = DiaryDraft.from(diary) }) { Text("수정") }
                            connectionsHost?.let { host -> ConnectionsTextButton(ref = RecordRef.of(diary), host = host) }
                            IconButton(onClick = { pendingDelete = diary }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "지우기")
                            }
                        }
                    }
                }
            }
        }
    }

    viewing?.takeIf { !needsUnlock }?.let { shown ->
        AttachmentViewerDialog(
            uris = shown.uris,
            startIndex = shown.index,
            onDismiss = { viewing = null },
            serverUrl = serverUrl,
            apiKey = apiKey
        )
    }

    // 잠긴 일기의 영상은 사진처럼 풀기 전에는 열지 않습니다.
    playing?.takeIf { !needsUnlock }?.let { uri ->
        VideoViewerDialog(
            uri = uri,
            serverUrl = serverUrl,
            apiKey = apiKey,
            onDismiss = { playing = null }
        )
    }

    editing?.takeIf { it.id == 0L || !needsUnlock }?.let { draft ->
        DiaryEditDialog(
            draft = draft,
            serverUrl = serverUrl,
            apiKey = apiKey,
            onDismiss = { editing = null },
            onSave = {
                onSaveDiary(it)
                editing = null
            }
        )
    }

    pendingDelete?.takeIf { !needsUnlock }?.let { diary ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("일기를 지울까요?") },
            text = { Text("${diary.entryDate} 일기를 지웁니다. 되돌릴 수 없습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteDiary(diary.id)
                    pendingDelete = null
                }) {
                    Text("지우기")
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("취소") } }
        )
    }
}

/**
 * 붙여 둔 사진과 영상을 줄지어 보여 줍니다.
 *
 * 기기 안 파일은 그 주소로 바로 읽고, 서버가 보관하는 파일은 http 주소로 바꿔 받습니다.
 * 서버 첨부는 API 키가 필요해서 헤더를 실어 보냅니다. 주소에 키를 붙이면 기록에 남습니다.
 */
@Composable
internal fun AttachmentThumbnails(
    imageUris: List<String>,
    videoUris: List<String>,
    serverUrl: String,
    apiKey: String,
    /**
     * 사진을 눌렀을 때. 몇 번째 사진인지를 함께 넘겨, 연 자리에서부터 옆으로 밀 수 있게 합니다.
     *
     * **사진만 엽니다.** 어느 것이 영상인지는 주소를 보고 짐작하지 않고 일기가 나눠 둔
     * 두 목록으로 가릅니다. 확장자로 짐작하면 서버 주소(`appgoodwords://...`)에서 틀립니다.
     */
    onOpenImage: (Int) -> Unit = {},
    /**
     * 영상을 눌렀을 때(1.37.2). 몇 번째 영상인지([videoUris] 안에서)를 넘깁니다. 넘기지 않은 곳에서는 영상 칸을 눌러도 아무 일이
     * 없습니다. 영상은 작은 그림을 만들지 않고 ▶ 칸으로 보여 줍니다 — 그림을 뽑으려면 영상을 통째로 받아야 합니다.
     */
    onOpenVideo: ((Int) -> Unit)? = null,
    /** 한 장의 크기. 목록 줄(할 일)은 작게 둡니다. */
    size: Dp = 96.dp
) {
    val uris = imageUris + videoUris
    if (uris.isEmpty()) return
    val context = LocalContext.current
    val imageLoader = attachmentImageLoader()

    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(uris) { index, uri ->
            val isImage = index < imageUris.size
            val model = remember(uri, serverUrl, apiKey) {
                attachmentImageRequest(context, uri, serverUrl, apiKey)
            }
            if (!isImage) {
                VideoThumbnail(
                    uri = uri,
                    size = size,
                    onClick = onOpenVideo?.let { open -> { open(index - imageUris.size) } }
                )
            } else {
                // 미리보기는 잘라서 보여 주므로 눌러서 전체를 볼 수 있어야 합니다. 열리지 않으면 칸에 까닭을 띄우고,
                // 눌러서 크게 보면 무엇을 하면 되는지까지 나옵니다(2026-12-14).
                AttachmentImage(
                    uri = uri,
                    model = model,
                    serverUrl = serverUrl,
                    imageLoader = imageLoader,
                    contentDescription = "붙여 둔 사진, 눌러서 크게 보기",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(size)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onOpenImage(index) }
                        .testTag(attachmentThumbnailTag(uri))
                )
            }
        }
    }
}

/** 영상 한 칸. 누를 곳이 있으면 ▶를 띄우고 누르면 [onClick]입니다. */
@Composable
private fun VideoThumbnail(uri: String, size: Dp, onClick: (() -> Unit)?) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = if (onClick != null) "붙여 둔 영상, 눌러서 틀기" else "붙여 둔 영상" }
            .testTag(attachmentVideoThumbnailTag(uri)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Outlined.PlayCircle,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "영상",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun attachmentVideoThumbnailTag(uri: String) = "attachment_video_thumbnail_$uri"

private fun attachmentSummary(diary: DiaryEntity): String = buildList {
    if (diary.imageUris.isNotEmpty()) add("사진 ${diary.imageUris.size}")
    if (diary.videoUris.isNotEmpty()) add("동영상 ${diary.videoUris.size}")
    if (diary.audioUris.isNotEmpty()) add("음성 ${diary.audioUris.size}")
}.joinToString(" · ")

@Composable
private fun DiaryEditDialog(
    draft: DiaryDraft,
    serverUrl: String,
    apiKey: String,
    onDismiss: () -> Unit,
    onSave: (DiaryDraft) -> Unit
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(draft) }

    // 앱을 다시 켜도 첨부를 열 수 있으려면 읽기 권한을 붙잡아 둬야 합니다.
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val kept = uris.onEach(context::persistDiaryReadPermission).map(Uri::toString)
        if (kept.isNotEmpty()) current = current.copy(imageUris = current.imageUris + kept)
    }
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val kept = uris.onEach(context::persistDiaryReadPermission).map(Uri::toString)
        if (kept.isNotEmpty()) current = current.copy(videoUris = current.videoUris + kept)
    }
    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val kept = uris.onEach(context::persistDiaryReadPermission).map(Uri::toString)
        if (kept.isNotEmpty()) current = current.copy(audioUris = current.audioUris + kept)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${current.entryDate} 일기") },
        text = {
            // 선택 줄까지 들어가면 작은 화면에서는 넘칩니다. 스크롤이 없으면 저장 버튼에 닿지 못합니다.
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = current.title,
                    onValueChange = { current = current.copy(title = it) },
                    label = { Text("제목 (선택)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // 종류를 바꿔도 적어 둔 답은 지우지 않습니다. 잘못 눌렀을 때 되돌릴 방법이 없어집니다.
                // 물음 수가 다른 종류로 옮기면 넘치는 답은 화면에서 사라지지만, 되돌아오면 다시 보입니다.
                Text("일기 종류", style = MaterialTheme.typography.labelLarge)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    DiaryKind.entries.forEach { kind ->
                        FilterChip(
                            selected = current.kindOption == kind,
                            onClick = { current = current.copy(kind = kind.name) },
                            label = { Text(kind.label) },
                            modifier = Modifier.testTag(diaryKindChipTag(kind))
                        )
                    }
                }

                val prompts = current.kindOption.prompts
                if (prompts.isNotEmpty()) {
                    val answers = DiaryAnswers.padded(current.answers, prompts.size)
                    prompts.forEachIndexed { index, prompt ->
                        OutlinedTextField(
                            value = answers[index],
                            onValueChange = { current = current.withAnswer(index, it) },
                            label = { Text(prompt) },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .longTextBox()
                                .testTag(diaryAnswerTag(index))
                        )
                    }
                }

                // 물음이 있는 일기에는 날씨·기분을 두지 않습니다. 답하는 자리에 고를 것이 늘어날수록
                // 손이 무거워집니다. 고른 값은 지우지 않아서 자유로 되돌리면 다시 보입니다.
                if (!current.kindOption.isGuided) {
                    // 같은 칩을 다시 누르면 선택이 풀립니다. 잘못 골랐을 때 되돌릴 방법이 달리 없습니다.
                    // 개수가 몇 개뿐이라 LazyRow를 쓰지 않습니다. 화면 밖 칩도 만들어 두어야 스크롤로 닿습니다.
                    Text("오늘의 날씨", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        DiaryWeather.entries.forEach { weather ->
                            val selected = current.weather == weather.name
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    current = current.copy(weather = if (selected) "" else weather.name)
                                },
                                label = { Text("${weather.emoji} ${weather.label}") },
                                modifier = Modifier.testTag(diaryWeatherChipTag(weather))
                            )
                        }
                    }

                    Text("오늘의 기분", style = MaterialTheme.typography.labelLarge)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        DiaryMood.entries.forEach { mood ->
                            val selected = current.mood == mood.name
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    current = current.copy(mood = if (selected) "" else mood.name)
                                },
                                label = { Text("${mood.emoji} ${mood.label}") },
                                modifier = Modifier.testTag(diaryMoodChipTag(mood))
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = current.body,
                    onValueChange = { current = current.copy(body = it) },
                    // 물음이 있는 날은 본문을 비워 두는 일이 흔해서, 안 적어도 된다고 알려 줍니다.
                    label = { Text(if (prompts.isEmpty()) "오늘 있었던 일" else "더 적고 싶은 말 (선택)") },
                    minLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .longTextBox()
                        .testTag(diaryBodyTag)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { imagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("사진")
                    }
                    OutlinedButton(
                        onClick = { videoPicker.launch(arrayOf("video/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("동영상")
                    }
                    OutlinedButton(
                        onClick = { audioPicker.launch(arrayOf("audio/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("음성")
                    }
                }
                val summary = buildList {
                    if (current.imageUris.isNotEmpty()) add("사진 ${current.imageUris.size}")
                    if (current.videoUris.isNotEmpty()) add("동영상 ${current.videoUris.size}")
                    if (current.audioUris.isNotEmpty()) add("음성 ${current.audioUris.size}")
                }.joinToString(" · ")
                // 붙인 사진을 한 장씩 봅니다(2026-12-14). 예전에는 "사진 3"이라는 수만 있어, 원본이 지워져 열리지 않는 한 장만
                // 빼거나 바꿀 수 없고 "첨부 비우기"로 모두 버려야 했습니다.
                PickedPhotos(
                    images = current.imageUris,
                    onChange = { current = current.copy(imageUris = it) },
                    enabled = true,
                    serverUrl = serverUrl,
                    apiKey = apiKey
                )
                if (summary.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "첨부 $summary",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            current = current.copy(
                                imageUris = emptyList(),
                                videoUris = emptyList(),
                                audioUris = emptyList()
                            )
                        }) {
                            Text("첨부 비우기")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = current.hasSomethingToSave,
                onClick = { onSave(current) },
                modifier = Modifier.testTag(diarySaveButtonTag)
            ) {
                Text("저장")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

private fun android.content.Context.persistDiaryReadPermission(uri: Uri) {
    runCatching {
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/**
 * 크게 보고 있는 사진들과, 그중 몇 번째를 열었는지.
 *
 * 목록과 자리를 따로 두면 둘이 어긋나 엉뚱한 사진이 먼저 뜹니다.
 */
private data class ViewedAttachments(
    val uris: List<String>,
    val index: Int
)
