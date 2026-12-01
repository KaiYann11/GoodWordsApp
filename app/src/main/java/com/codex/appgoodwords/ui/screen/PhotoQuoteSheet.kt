package com.codex.appgoodwords.ui.screen

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.codex.appgoodwords.data.PhotoQuotes
import com.codex.appgoodwords.data.PhotoTextReader
import kotlinx.coroutines.launch
import java.io.File

internal const val photoQuoteButtonTag = "photo_quote_button"
internal const val photoQuoteCameraTag = "photo_quote_camera"
internal const val photoQuoteGalleryTag = "photo_quote_gallery"
internal const val photoQuoteHighlightTag = "photo_quote_highlight_only"
internal const val photoQuotePageTag = "photo_quote_page"
internal const val photoQuoteApproveTag = "photo_quote_approve"
internal fun photoQuoteRowTag(index: Int): String = "photo_quote_row_$index"
internal fun photoQuoteTargetTag(target: PhotoQuoteTarget): String = "photo_quote_target_${target.name}"

/** 승인한 글을 어디에 넣는지(사용자가 고름, 2026-12-01 — "고를 수 있게"). */
enum class PhotoQuoteTarget(val label: String) {
    QUOTE("글귀로"),
    REVIEW("독후감에"),
    BOTH("둘 다")
}

/** 승인한 글. [texts]는 고친 뒤의 글이고 차례는 사진 속 차례입니다. */
data class PhotoQuoteApproval(val texts: List<String>, val page: Int, val target: PhotoQuoteTarget)

/** 검토 창이 보여 주는 것. 읽는 중·못 읽음·읽은 단어. */
internal sealed interface PhotoReadState {
    data object Reading : PhotoReadState
    data class Failed(val message: String) : PhotoReadState
    data class Done(val words: List<PhotoQuotes.Word>) : PhotoReadState
}

/**
 * 📷 단추 — 사진 찍기 / 사진 고르기 → 휴대폰 안에서 글자 읽기 → 검토 창에서 고르고 고쳐 승인.
 *
 * 찍은 사진은 캐시에 잠깐 두었다가 읽은 뒤 바로 지웁니다. 고른 사진은 읽기만 하고 권한을 붙들지 않습니다(사진을 남기지 않기로 함).
 */
@Composable
internal fun PhotoQuoteButton(
    currentPage: Int,
    onApprove: (PhotoQuoteApproval) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<PhotoReadState?>(null) }
    var shot by remember { mutableStateOf<File?>(null) }

    fun readPhoto(uri: Uri, cleanup: () -> Unit = {}) {
        state = PhotoReadState.Reading
        scope.launch {
            state = runCatching { PhotoTextReader.read(context, uri) }
                .fold(
                    onSuccess = { PhotoReadState.Done(it) },
                    onFailure = { PhotoReadState.Failed(it.message ?: "글자를 읽지 못했습니다.") }
                )
            cleanup()
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = shot
        shot = null
        if (ok && file != null) {
            readPhoto(Uri.fromFile(file)) { file.delete() }
        } else {
            file?.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) readPhoto(uri)
    }

    Box(modifier = modifier) {
        OutlinedButton(onClick = { menu = true }, modifier = Modifier.testTag(photoQuoteButtonTag)) {
            Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("  사진에서 글귀")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("사진 찍기") },
                onClick = {
                    menu = false
                    val file = cameraFile(context)
                    shot = file
                    runCatching {
                        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
                    }.onFailure {
                        file.delete()
                        shot = null
                        state = PhotoReadState.Failed("사진기를 열 수 없습니다.")
                    }
                },
                modifier = Modifier.testTag(photoQuoteCameraTag)
            )
            DropdownMenuItem(
                text = { Text("사진 고르기") },
                onClick = {
                    menu = false
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.testTag(photoQuoteGalleryTag)
            )
        }
    }

    state?.let { current ->
        PhotoQuoteDialog(
            state = current,
            currentPage = currentPage,
            onDismiss = { state = null },
            onApprove = {
                state = null
                onApprove(it)
            }
        )
    }
}

private fun cameraFile(context: Context): File {
    val dir = File(context.cacheDir, "photo-quotes").apply { mkdirs() }
    // 지난번에 남은 것이 있으면 지웁니다. 사진은 남기지 않습니다.
    dir.listFiles()?.forEach { it.delete() }
    return File(dir, "shot-${System.currentTimeMillis()}.jpg")
}

/**
 * 검토 창. 형광펜 친 것이 있으면 "형광펜 친 것만"이 켜진 채로 열리고 그 덩어리들이 모두 골라져 있습니다.
 * 끄면 사진 속 모든 문장이 나오고 아무것도 골라져 있지 않습니다. 고른 문장은 그 자리에서 고칠 수 있습니다(글자를 잘못 읽을 수 있음).
 */
@Composable
internal fun PhotoQuoteDialog(
    state: PhotoReadState,
    currentPage: Int,
    onDismiss: () -> Unit,
    onApprove: (PhotoQuoteApproval) -> Unit
) {
    val words = (state as? PhotoReadState.Done)?.words.orEmpty()
    val highlights = remember(words) { PhotoQuotes.highlights(words) }
    val sentences = remember(words) { PhotoQuotes.sentences(words) }
    var highlightOnly by remember(words) { mutableStateOf(highlights.isNotEmpty()) }
    val items = if (highlightOnly) highlights else sentences
    // 목록이 바뀌면(스위치) 고른 것과 고친 글을 새로 둡니다.
    val edits = remember(items) { mutableStateListOf(*items.toTypedArray()) }
    val picked = remember(items) { mutableStateListOf<Int>().apply { if (highlightOnly) addAll(items.indices) } }
    var pageText by remember { mutableStateOf(if (currentPage > 0) currentPage.toString() else "") }
    var target by remember { mutableStateOf(PhotoQuoteTarget.QUOTE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("사진에서 글귀") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                when (state) {
                    PhotoReadState.Reading -> Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Text("글자를 읽는 중…")
                    }
                    is PhotoReadState.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
                    is PhotoReadState.Done -> if (sentences.isEmpty()) {
                        Text("사진에서 글자를 찾지 못했습니다. 글자가 크고 반듯하게 나오도록 다시 찍어 보세요.")
                    } else {
                        if (highlights.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(value = highlightOnly, role = Role.Switch, onValueChange = { highlightOnly = it })
                                    .testTag(photoQuoteHighlightTag)
                            ) {
                                Text("형광펜 친 것만 (${highlights.size})", modifier = Modifier.weight(1f))
                                Switch(checked = highlightOnly, onCheckedChange = null)
                            }
                        }
                        Text(
                            text = if (highlightOnly) "형광펜 친 곳을 골라 두었습니다. 글자가 틀렸으면 고쳐 주세요."
                            else "넣을 문장을 누르세요. 글자가 틀렸으면 고쳐 주세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        items.indices.forEach { i ->
                            val on = i in picked
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(photoQuoteRowTag(i))
                            ) {
                                Checkbox(
                                    checked = on,
                                    onCheckedChange = { if (it) picked.add(i) else picked.remove(i) }
                                )
                                if (on) {
                                    OutlinedTextField(
                                        value = edits[i],
                                        onValueChange = { edits[i] = it },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                    )
                                } else {
                                    Text(
                                        text = edits[i],
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { picked.add(i) }
                                            .padding(top = 12.dp)
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = pageText,
                            onValueChange = { pageText = it.filter(Char::isDigit) },
                            label = { Text("쪽") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(photoQuotePageTag)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PhotoQuoteTarget.entries.forEach { t ->
                                FilterChip(
                                    selected = target == t,
                                    onClick = { target = t },
                                    label = { Text(t.label) },
                                    modifier = Modifier.testTag(photoQuoteTargetTag(t))
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val chosen = picked.sorted().map { edits[it].trim() }.filter { it.isNotBlank() }
            TextButton(
                enabled = chosen.isNotEmpty(),
                onClick = { onApprove(PhotoQuoteApproval(chosen, pageText.toIntOrNull() ?: 0, target)) },
                modifier = Modifier.testTag(photoQuoteApproveTag)
            ) { Text(if (chosen.isEmpty()) "넣기" else "${chosen.size}개 넣기") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

