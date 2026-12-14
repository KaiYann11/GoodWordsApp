package com.codex.appgoodwords.ui.screen

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.AttachmentProblem

internal const val photoBrokenHintTag = "photo_broken_hint"
internal fun photoReplaceTag(uri: String) = "photo_replace_$uri"

/**
 * 사진 고르기와 고른 사진 — 행복한 순간·좋아하는 것·메모와 할 일 고치기가 같이 씁니다. 앱을 다시 켜도 그 사진을 읽을 수
 * 있게 권한을 붙들어 둡니다(보관함 담기와 같게). 올리는 것은 동기화가 맡습니다 — 보관함 기록의 사진과 같은 길입니다.
 *
 * @param addTag 고르기 단추의 시험 표식. 쓰는 화면마다 다릅니다.
 */
@Composable
internal fun PhotoPicker(
    images: List<String>,
    onChange: (List<String>) -> Unit,
    enabled: Boolean,
    serverUrl: String,
    apiKey: String,
    addTag: String
) {
    val pickPhotos = rememberPhotoPicker(images = images, onChange = onChange)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PickedPhotos(images = images, onChange = onChange, enabled = enabled, serverUrl = serverUrl, apiKey = apiKey)
        OutlinedButton(
            onClick = pickPhotos,
            enabled = enabled,
            modifier = Modifier.testTag(addTag)
        ) { Text(if (images.isEmpty()) "+ 사진" else "+ 사진 더") }
    }
}

/**
 * 사진 고르기 창을 여는 손잡이. 고른 사진은 권한을 붙들어 둔 뒤 [images] 뒤에 더해 [onChange]로 넘깁니다.
 * 고르기 단추를 따로 두는 화면(할 일 적는 줄)이 씁니다.
 */
@Composable
internal fun rememberPhotoPicker(images: List<String>, onChange: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val granted = uris.mapNotNull { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            uri.toString().takeIf(String::isNotBlank)
        }
        onChange((images + granted).distinct())
    }
    return { picker.launch(arrayOf("image/*")) }
}

/**
 * 고른 사진들. 한 장마다 ×로 뺍니다. 고른 것이 없으면 아무것도 그리지 않습니다.
 *
 * 열리지 않는 사진(원본을 지웠거나 서버에 닿지 못함)은 칸에 까닭이 뜨고, **눌러서 다른 사진으로 바꿉니다**(2026-12-14).
 * 바꾼 사진은 같은 자리에 들어갑니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PickedPhotos(
    images: List<String>,
    onChange: (List<String>) -> Unit,
    enabled: Boolean,
    serverUrl: String,
    apiKey: String
) {
    if (images.isEmpty()) return
    val context = LocalContext.current
    val broken = remember { mutableStateMapOf<String, AttachmentProblem>() }
    var replacing by remember { mutableStateOf<String?>(null) }
    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        val target = replacing
        replacing = null
        if (picked == null || target == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val fresh = picked.toString()
        onChange(images.map { if (it == target) fresh else it }.distinct())
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            images.forEach { uri ->
                Box {
                    PhotoThumbnail(
                        uri = uri,
                        serverUrl = serverUrl,
                        apiKey = apiKey,
                        size = 64.dp,
                        onProblem = { found -> if (found == null) broken.remove(uri) else broken[uri] = found },
                        onReplace = if (enabled) {
                            {
                                replacing = uri
                                replacePicker.launch(arrayOf("image/*"))
                            }
                        } else {
                            null
                        }
                    )
                    // 단추가 누를 자리를 48dp로 키워, 64dp 칸의 오른쪽 위를 큰 원으로 덮고 까닭 글자까지 가렸습니다(2026-12-14).
                    // 처음 뜻대로 작은 원으로 둡니다.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(2.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .clickable(enabled = enabled, role = Role.Button, onClickLabel = "사진 빼기") { onChange(images - uri) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = "사진 빼기", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        if (images.any { it in broken }) {
            Text(
                text = "열리지 않는 사진은 눌러서 다른 사진으로 바꾸거나 ×로 뺄 수 있습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(photoBrokenHintTag)
            )
        }
    }
}

/**
 * 작은 사진 한 장. 서버에 올라간 사진은 접속 키를 실어 받습니다([attachmentImageRequest]). 열지 못하면 까닭을 띄웁니다
 * ([AttachmentImage]). [onReplace]를 넘기면 열리지 않는 칸을 눌러 다른 사진으로 바꿉니다(고치는 화면).
 */
@Composable
internal fun PhotoThumbnail(
    uri: String,
    serverUrl: String,
    apiKey: String,
    size: Dp,
    onProblem: (AttachmentProblem?) -> Unit = {},
    onReplace: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val model = remember(uri, serverUrl, apiKey) { attachmentImageRequest(context, uri, serverUrl, apiKey) }
    var broken by remember(uri) { mutableStateOf(false) }
    AttachmentImage(
        uri = uri,
        model = model,
        serverUrl = serverUrl,
        imageLoader = attachmentImageLoader(),
        contentDescription = "붙여 둔 사진",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (broken && onReplace != null) {
                    Modifier
                        .clickable(onClickLabel = "다시 고르기", onClick = onReplace)
                        .testTag(photoReplaceTag(uri))
                } else {
                    Modifier
                }
            ),
        onProblem = { found ->
            broken = found != null
            onProblem(found)
        }
    )
}
