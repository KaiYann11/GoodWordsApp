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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.ContentDraft
import com.codex.appgoodwords.data.ContentType
import com.codex.appgoodwords.data.LinkMetadata

/** 번뜩인 것으로 담는 스위치. 이 화면에 스위치가 둘이라 이름으로 짚습니다. */
internal const val ideaSwitchTag = "add_idea_switch"

/** 메모의 사진 고르기 단추. */
internal const val memoAddPhotoTag = "memo_add_photo"

@Composable
fun AddContentScreen(
    categories: List<String>,
    existingTags: List<String>,
    sharedText: String?,
    initialDraft: ContentDraft?,
    formVersion: Int,
    submitLabel: String,
    secondaryActionLabel: String?,
    onSecondaryAction: (() -> Unit)?,
    onSharedTextConsumed: () -> Unit,
    onSave: (ContentDraft) -> Unit,
    onFetchMetadata: (String, (LinkMetadata) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    /** 메모를 고칠 때 서버에 올라간 사진을 작게 보여 주는 데 씁니다. */
    serverUrl: String = "",
    apiKey: String = ""
) {
    val context = LocalContext.current
    val isEditing = (initialDraft?.id ?: 0L) != 0L
    val suggestedCategories = remember(categories) {
        (categories + listOf("동기부여", "습관", "집중", "성장", "건강", "커리어"))
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
    }

    var title by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.title.orEmpty()) }
    var body by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.body.orEmpty()) }
    var author by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.author.orEmpty()) }
    var sourceUrl by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.sourceUrl.orEmpty()) }
    var thumbnailUrl by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.thumbnailUrl.orEmpty()) }
    var category by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.category.orEmpty()) }
    var tagsText by rememberSaveable(formVersion) {
        mutableStateOf(initialDraft?.tags?.joinToString(", ").orEmpty())
    }
    var imageUris by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.imageUris ?: emptyList()) }
    var videoUris by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.videoUris ?: emptyList()) }
    var isFavorite by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.isFavorite ?: false) }
    // 번뜩인 것은 겉모습으로 알 수 없습니다. 주소로 종류를 알아내는 규칙이 짚어 주지 못합니다.
    var isIdea by rememberSaveable(formVersion) { mutableStateOf(initialDraft?.type == ContentType.IDEA) }
    val collectionType = initialDraft?.type?.takeIf { it.isPersonalRecord }

    /**
     * 메모는 제목과 본문, 사진만 받습니다(사진은 사용자가 정함, 2026-11-15 — 행복한 순간과 같은 사진 칸).
     *
     * 글귀를 담는 칸(저자·링크·첨부·카테고리·태그·즐겨찾기)을 메모에도 다 늘어놓으면 적을 것보다 지나칠
     * 칸이 많아, 떠오른 것을 바로 적는 자리가 되지 못합니다. **숨긴 칸의 값은 그대로 저장합니다** — 임시저장소에서
     * 링크와 태그를 달고 메모로 옮겨 온 글을 고칠 때 그것이 지워지면 안 됩니다(붙여 온 영상도 그대로 둡니다).
     */
    val isMemo = collectionType == ContentType.MEMO

    val selectedTags = remember(tagsText) { parseTags(tagsText) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val granted = uris
            .mapNotNull { uri ->
                context.persistReadPermission(uri)
                uri.toString().takeIf(String::isNotBlank)
            }
        imageUris = (imageUris + granted).distinct()
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val granted = uris
            .mapNotNull { uri ->
                context.persistReadPermission(uri)
                uri.toString().takeIf(String::isNotBlank)
            }
        videoUris = (videoUris + granted).distinct()
    }

    LaunchedEffect(sharedText, isEditing) {
        if (isEditing) return@LaunchedEffect

        val text = sharedText.orEmpty().trim()
        if (text.isNotBlank()) {
            // 메모에는 링크 칸이 보이지 않습니다. 주소도 본문에 둬야 적은 사람 눈에 보입니다.
            if (!isMemo && (text.startsWith("http://") || text.startsWith("https://"))) {
                sourceUrl = text
            } else if (body.isBlank()) {
                body = text
            }
            onSharedTextConsumed()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = when {
                    isEditing -> "기존 게시글을 수정 중입니다. 저장하면 같은 항목에 반영됩니다."
                    // 보관함에서 종류를 짚어 들어왔습니다. 주소를 넣어도 그 종류 그대로 담깁니다.
                    collectionType == ContentType.CONCEPT ->
                        "공부 노트로 담깁니다. 공부한 것을 적어 두고, 담은 뒤 핵심을 물음·답 카드로 뽑거나 AI에게 뜻을 물어볼 수 있습니다."
                    collectionType == ContentType.MEMO ->
                        "메모로 담깁니다. 참고할 정보와 문장을 적고 사진을 붙여 두세요."
                    else ->
                        "텍스트, 링크, 사진, 영상을 한 화면에서 같이 추가할 수 있습니다. 링크를 넣으면 자동으로 링크/영상 항목으로 분류됩니다."
                },
                style = MaterialTheme.typography.bodyMedium
            )
        }

        item {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("제목") },
                supportingText = {
                    Text(
                        if (isMemo) "비워 두면 본문 첫머리가 제목이 됩니다. 사진만 있으면 '사진 메모'입니다."
                        else "비워두면 본문이나 첨부 파일 이름으로 자동 생성됩니다."
                    )
                }
            )
        }

        item {
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                modifier = Modifier.fillMaxWidth().longTextBox(),
                label = { Text(if (isMemo) "본문" else "본문 / 메모") },
                minLines = if (isMemo) 8 else 4
            )
        }

        // 고른 사진이 작게 보이고 ×로 뺍니다. 글귀의 첨부 칸(파일 이름 칩·영상)은 메모에 늘어놓지 않습니다.
        if (isMemo) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "사진", style = MaterialTheme.typography.titleSmall)
                PhotoPicker(
                    images = imageUris,
                    onChange = { imageUris = it },
                    enabled = true,
                    serverUrl = serverUrl,
                    apiKey = apiKey,
                    addTag = memoAddPhotoTag
                )
            }
        }

        if (!isMemo) item {
            OutlinedTextField(
                value = author,
                onValueChange = { author = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("저자 / 출처 메모") }
            )
        }

        if (!isMemo) item {
            OutlinedTextField(
                value = sourceUrl,
                onValueChange = { sourceUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("링크 주소") },
                supportingText = { Text("유튜브 같은 영상 링크를 넣으면 자동으로 영상 항목으로 분류됩니다.") }
            )
        }

        if (!isMemo) item {
            TextButton(
                onClick = {
                    onFetchMetadata(sourceUrl) { metadata ->
                        if (title.isBlank()) {
                            title = metadata.title
                        }
                        if (body.isBlank()) {
                            body = metadata.description
                        }
                        if (thumbnailUrl.isBlank()) {
                            thumbnailUrl = metadata.thumbnailUrl
                        }
                    }
                },
                enabled = sourceUrl.isNotBlank()
            ) {
                Text("링크 메타데이터 가져오기")
            }
        }

        if (!isMemo) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "첨부",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { imagePicker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("사진 추가")
                    }
                    OutlinedButton(
                        onClick = { videoPicker.launch(arrayOf("video/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("영상 추가")
                    }
                }
            }
        }

        if (!isMemo && imageUris.isNotEmpty()) {
            item {
                AttachmentChips(
                    title = "선택된 사진",
                    values = imageUris,
                    onRemove = { target -> imageUris = imageUris - target }
                )
            }
        }

        if (!isMemo && videoUris.isNotEmpty()) {
            item {
                AttachmentChips(
                    title = "선택된 영상",
                    values = videoUris,
                    onRemove = { target -> videoUris = videoUris - target }
                )
            }
        }

        if (!isMemo) item {
            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("카테고리") },
                supportingText = {
                    Text("콘텐츠 종류가 아니라 주제 분류입니다. 예: 동기부여, 습관, 집중, 성장")
                }
            )
        }

        if (!isMemo && suggestedCategories.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(suggestedCategories) { suggestedCategory ->
                        FilterChip(
                            selected = category == suggestedCategory,
                            onClick = { category = suggestedCategory },
                            label = { Text(suggestedCategory) }
                        )
                    }
                }
            }
        }

        if (!isMemo) item {
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("태그") },
                supportingText = { Text("쉼표로 구분해서 입력합니다.") }
            )
        }

        if (!isMemo && existingTags.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "빠른 태그",
                        style = MaterialTheme.typography.titleSmall
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(existingTags) { tag ->
                            FilterChip(
                                selected = tag in selectedTags,
                                onClick = { tagsText = toggleTag(tagsText, tag) },
                                label = { Text(tag) }
                            )
                        }
                    }
                }
            }
        }

        if (collectionType == null) item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("내가 번뜩인 것")
                    Switch(
                        checked = isIdea,
                        onCheckedChange = { isIdea = it },
                        modifier = Modifier.testTag(ideaSwitchTag)
                    )
                }
                Text(
                    text = "할 일이 아니라 여기에 둡니다. 익어서 할 만한 것이 되면 그때 " +
                        "루틴이나 할 일로 옮기면 됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!isMemo) item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("즐겨찾기로 저장")
                Switch(
                    checked = isFavorite,
                    onCheckedChange = { isFavorite = it }
                )
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (secondaryActionLabel != null && onSecondaryAction != null) {
                    OutlinedButton(
                        onClick = onSecondaryAction,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(secondaryActionLabel)
                    }
                }

                Button(
                    onClick = {
                        onSave(
                            ContentDraft(
                                // 켜지 않으면 예전처럼 주소를 보고 알아서 정합니다.
                                type = collectionType ?: if (isIdea) ContentType.IDEA else ContentType.QUOTE,
                                title = title,
                                body = body,
                                author = author,
                                sourceUrl = sourceUrl,
                                thumbnailUrl = thumbnailUrl,
                                category = category,
                                tags = parseTags(tagsText),
                                imageUris = imageUris,
                                videoUris = videoUris,
                                isFavorite = isFavorite
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(submitLabel)
                }
            }
        }
    }
}

@Composable
private fun AttachmentChips(
    title: String,
    values: List<String>,
    onRemove: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(values) { value ->
                FilterChip(
                    selected = true,
                    onClick = { onRemove(value) },
                    label = { Text(displayNameFromUri(value)) }
                )
            }
        }
        Text(
            text = "칩을 누르면 첨부에서 제거됩니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun parseTags(tagsText: String): List<String> {
    return tagsText.split(",")
        .map(String::trim)
        .filter(String::isNotBlank)
        .distinct()
}

private fun toggleTag(tagsText: String, tag: String): String {
    val currentTags = parseTags(tagsText)
    val updated = if (tag in currentTags) {
        currentTags - tag
    } else {
        currentTags + tag
    }
    return updated.joinToString(", ")
}

private fun displayNameFromUri(uriString: String): String {
    val uri = Uri.parse(uriString)
    return uri.lastPathSegment
        ?.substringAfterLast('/')
        ?.substringAfterLast(':')
        ?.takeIf(String::isNotBlank)
        ?: "첨부 파일"
}

private fun android.content.Context.persistReadPermission(uri: Uri) {
    runCatching {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }
}
