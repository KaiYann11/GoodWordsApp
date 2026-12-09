package com.codex.appgoodwords.ui.screen

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.TodoBucket
import com.codex.appgoodwords.data.TodoBuckets
import com.codex.appgoodwords.data.TodoDraft
import com.codex.appgoodwords.data.RecordRef
import com.codex.appgoodwords.data.TodoEntity
import com.codex.appgoodwords.data.TodoRepeatKind
import com.codex.appgoodwords.data.TodoRepeats
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar

internal const val todoInputTag = "todo_input"
internal const val todoAddButtonTag = "todo_add_button"
/** 적는 줄의 사진 단추. */
internal const val todoAddPhotoTag = "todo_add_photo"
/** 고치기 창의 사진 고르기 단추. */
internal const val todoEditPhotoTag = "todo_edit_photo"

/** 새 할 일을 언제로 둘지 고르는 칩. */
internal fun todoWhenTag(name: String): String = "todo_when_$name"

/** 적는 줄의 반복 칩(누르면 고르는 목록이 뜹니다)과 그 목록의 줄. */
internal const val todoRepeatChipTag = "todo_repeat_chip"
internal fun todoRepeatOptionTag(kind: TodoRepeatKind): String = "todo_repeat_option_${kind.name}"

/** 고치기 창의 반복 칩. */
internal fun todoEditRepeatTag(kind: TodoRepeatKind): String = "todo_edit_repeat_${kind.name}"

/**
 * 새 할 일을 담을 날.
 *
 * 대부분은 오늘 아니면 내일이라 두 번 누르지 않게 칩으로 둡니다. 그 밖의 날은 만들고 나서
 * 고치기에서 고릅니다. 여기에 달력을 붙이면 한 줄로 적어 넣는 빠름이 사라집니다.
 */
private enum class NewTodoWhen(val label: String) {
    TODAY("오늘"),
    TOMORROW("내일"),
    SOMEDAY("언젠가");

    fun dateFrom(today: LocalDate): LocalDate? = when (this) {
        TODAY -> today
        TOMORROW -> today.plusDays(1)
        SOMEDAY -> null
    }
}

/**
 * 할 일.
 *
 * 예전에는 오늘 탭 안에서 루틴과 자리를 나눠 썼고, 화면에는 지난 일과 오늘만 보였습니다.
 * 앞일을 적어 두어도 그날이 오기 전에는 보이지 않아 적어 둘 곳이 못 되었습니다.
 * 지금은 마감일이 없어도 되고([TodoBucket.SOMEDAY]), 앞으로의 일도 칸을 나눠 함께 보입니다.
 *
 * 사진을 붙일 수 있습니다(사용자가 정함, 2026-11-15) — 적는 줄의 사진 단추로 만들 때, 고치기 창에서 나중에.
 * 할 일에는 따로 여는 상세 화면이 없어서, 사진은 목록 줄에 작게 두고 누르면 크게 봅니다.
 *
 * 반복도 같은 두 자리에서 겁니다(사용자가 정함, 2026-11-19) — 적는 줄의 날짜 칩 뒤 "↻ 반복" 칩(누르면 매주·2주마다·매달·매년),
 * 나중에는 고치기 창의 반복 칸. 날짜가 있어야 반복하므로 "언젠가"에는 걸 수 없습니다.
 */
@Composable
fun TodoScreen(
    todos: List<TodoEntity>,
    today: LocalDate,
    canScheduleExactAlarms: Boolean,
    onSaveTodo: (TodoDraft) -> Unit,
    onToggleDone: (Long) -> Unit,
    onDeleteTodo: (Long) -> Unit,
    onOpenExactAlarmSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** 검색에서 고른 할 일. 그 자리로 굴려 주고 잠깐 강조합니다. */
    focusId: Long? = null,
    /** 서버에 올라간 사진은 접속 키를 실어 받습니다([attachmentImageRequest]). */
    serverUrl: String = "",
    apiKey: String = "",
    /** 이어진 기록(기록 연결 2단계). 줄마다 고리 단추가 붙습니다. */
    connectionsHost: RecordConnectionsHost? = null
) {
    var editing by remember { mutableStateOf<TodoDraft?>(null) }
    var pendingDelete by remember { mutableStateOf<TodoEntity?>(null) }
    var newTitle by remember { mutableStateOf("") }
    // 적는 줄에서 고른 사진. 추가하면 새 할 일에 붙고 비워집니다.
    var newImages by remember { mutableStateOf(emptyList<String>()) }
    val pickNewPhotos = rememberPhotoPicker(images = newImages, onChange = { newImages = it })
    // 크게 보는 사진들과 처음 펼칠 자리.
    var viewing by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    var newWhen by rememberSaveable { mutableStateOf(NewTodoWhen.TODAY.name) }
    // 적는 줄에서 고른 반복. 추가하면 "반복 안 함"으로 돌아갑니다 — 남겨 두면 다음 할 일까지 모르게 반복됩니다.
    var newRepeat by rememberSaveable { mutableStateOf(TodoRepeatKind.NONE.name) }
    var repeatMenuOpen by remember { mutableStateOf(false) }

    val selectedWhen = NewTodoWhen.valueOf(newWhen)
    val selectedRepeat = TodoRepeatKind.valueOf(newRepeat)
    val buckets = remember(todos, today) { TodoBuckets.group(todos, today) }
    val remainingToday = TodoBuckets.remainingCount(buckets[TodoBucket.TODAY].orEmpty())
    val remainingOverdue = TodoBuckets.remainingCount(buckets[TodoBucket.OVERDUE].orEmpty())

    val listState = rememberLazyListState()
    // 안내 카드 하나를 지나고, 칸마다 제목 한 줄과 그 칸의 할 일들이 이어집니다.
    val focusIndex = remember(focusId, buckets) {
        if (focusId == null) return@remember null
        var index = 1
        for ((_, list) in buckets) {
            index += 1
            val found = list.indexOfFirst { it.id == focusId }
            if (found >= 0) return@remember index + found
            index += list.size
        }
        null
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = when {
                            remainingOverdue > 0 -> "오늘 남은 일 ${remainingToday}개 · 지난 일 ${remainingOverdue}개"
                            remainingToday > 0 -> "오늘 남은 일 ${remainingToday}개"
                            else -> "오늘 할 일을 다 끝냈습니다."
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text("할 일") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(todoInputTag)
                        )
                        IconButton(
                            onClick = pickNewPhotos,
                            modifier = Modifier.testTag(todoAddPhotoTag)
                        ) {
                            Icon(imageVector = Icons.Outlined.AddPhotoAlternate, contentDescription = "사진 붙이기")
                        }
                        Button(
                            enabled = newTitle.isNotBlank(),
                            onClick = {
                                onSaveTodo(
                                    TodoDraft(
                                        title = newTitle,
                                        dueDate = selectedWhen.dateFrom(today),
                                        imageUris = newImages,
                                        repeat = selectedRepeat
                                    )
                                )
                                newTitle = ""
                                newImages = emptyList()
                                newRepeat = TodoRepeatKind.NONE.name
                            },
                            modifier = Modifier.testTag(todoAddButtonTag)
                        ) {
                            Text("추가")
                        }
                    }

                    PickedPhotos(
                        images = newImages,
                        onChange = { newImages = it },
                        enabled = true,
                        serverUrl = serverUrl,
                        apiKey = apiKey
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(NewTodoWhen.entries) { choice ->
                            FilterChip(
                                selected = selectedWhen == choice,
                                onClick = {
                                    newWhen = choice.name
                                    // 날짜가 없는 할 일은 반복할 수 없습니다.
                                    if (choice.dateFrom(today) == null) newRepeat = TodoRepeatKind.NONE.name
                                },
                                label = { Text(choice.label) },
                                modifier = Modifier.testTag(todoWhenTag(choice.name))
                            )
                        }
                        // 날짜 칩 뒤의 반복(사용자가 고름, 2026-11-19). 누르면 고르는 목록이 뜹니다.
                        item {
                            Box {
                                FilterChip(
                                    selected = selectedRepeat != TodoRepeatKind.NONE,
                                    enabled = selectedWhen.dateFrom(today) != null,
                                    onClick = { repeatMenuOpen = true },
                                    label = { Text("↻ ${selectedRepeat.label} ▾") },
                                    modifier = Modifier.testTag(todoRepeatChipTag)
                                )
                                DropdownMenu(expanded = repeatMenuOpen, onDismissRequest = { repeatMenuOpen = false }) {
                                    TodoRepeatKind.choices.forEach { kind ->
                                        DropdownMenuItem(
                                            text = { Text(kind.label) },
                                            onClick = {
                                                newRepeat = kind.name
                                                repeatMenuOpen = false
                                            },
                                            modifier = Modifier.testTag(todoRepeatOptionTag(kind))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!canScheduleExactAlarms) {
                        Text(
                            text = "정확한 알람 권한이 없어 알람이 늦게 울릴 수 있습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        TextButton(onClick = onOpenExactAlarmSettings) {
                            Text("알람 권한 설정 열기")
                        }
                    }
                }
            }
        }

        if (todos.isEmpty()) {
            item {
                EmptyCard(
                    title = "적어 둔 할 일이 없습니다.",
                    body = "오늘 것도, 다음 주 것도, 날짜를 정하지 않은 것도 여기에 함께 모입니다."
                )
            }
        }

        buckets.forEach { (bucket, list) ->
            item(key = "head-${bucket.name}") {
                val remaining = TodoBuckets.remainingCount(list)
                Text(
                    text = if (remaining > 0) "${bucket.label} ${remaining}개" else bucket.label,
                    style = MaterialTheme.typography.titleSmall,
                    // 지난 일만 붉게 둡니다. 다 물들이면 어느 것이 급한지 알 수 없습니다.
                    color = if (bucket == TodoBucket.OVERDUE) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.testTag(todoBucketTag(bucket.name))
                )
            }

            items(list, key = { "${bucket.name}-${it.id}" }) { todo ->
                TodoRow(
                    todo = todo,
                    focused = todo.id == focusId,
                    focusKey = focusId,
                    isOverdue = bucket == TodoBucket.OVERDUE && !todo.isDone,
                    onToggleDone = { onToggleDone(todo.id) },
                    onEdit = { editing = TodoDraft.from(todo) },
                    onDelete = { pendingDelete = todo },
                    onOpenImage = { index -> viewing = todo.imageUris to index },
                    serverUrl = serverUrl,
                    apiKey = apiKey,
                    connectionsHost = connectionsHost
                )
            }
        }
    }

    editing?.let { draft ->
        TodoEditDialog(
            draft = draft,
            // 매달 31일처럼 들고 있는 날을 미리 보기에 보이려면 고치기 전의 규칙이 있어야 합니다.
            original = todos.firstOrNull { it.id == draft.id },
            today = today,
            serverUrl = serverUrl,
            apiKey = apiKey,
            onDismiss = { editing = null },
            onSave = {
                onSaveTodo(it)
                editing = null
            }
        )
    }

    viewing?.let { (uris, startIndex) ->
        AttachmentViewerDialog(
            uris = uris,
            startIndex = startIndex,
            onDismiss = { viewing = null },
            serverUrl = serverUrl,
            apiKey = apiKey
        )
    }

    pendingDelete?.let { todo ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("할 일을 지울까요?") },
            text = { Text("\"${todo.title}\"을(를) 지웁니다. 되돌릴 수 없습니다.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteTodo(todo.id)
                    pendingDelete = null
                }) {
                    Text("지우기")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("취소") }
            }
        )
    }
}

/** 칸 제목. 화면에는 같은 글자가 여럿이라 표식으로 짚습니다. */
internal fun todoBucketTag(name: String): String = "todo_bucket_$name"

@Composable
private fun TodoRow(
    todo: TodoEntity,
    isOverdue: Boolean,
    onToggleDone: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenImage: (Int) -> Unit,
    serverUrl: String,
    apiKey: String,
    focused: Boolean = false,
    focusKey: Any? = null,
    connectionsHost: RecordConnectionsHost? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .focusHighlight(focused = focused, key = focusKey)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val haptics = rememberHaptics()
                // 끝낼 때만 빛이 한 번 터집니다(은은한 빛과 깊이, 2026-11-27). 되돌릴 때는 고치는 일이라 조용합니다.
                var burstCount by remember { mutableIntStateOf(0) }
                Checkbox(
                    checked = todo.isDone,
                    onCheckedChange = {
                        // 끝냈을 때만 울립니다. 되돌리는 것은 기쁜 일이 아니라 고치는 일입니다.
                        if (!todo.isDone) {
                            haptics.commit()
                            burstCount += 1
                        } else {
                            haptics.tap()
                        }
                        onToggleDone()
                    },
                    modifier = Modifier.burst(trigger = burstCount, color = MaterialTheme.colorScheme.secondary)
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = todo.title,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (todo.isDone) TextDecoration.LineThrough else null,
                        color = if (isOverdue) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    val subtitle = listOfNotNull(
                        todo.dueDate.takeIf { it.isNotBlank() },
                        TodoRepeats.label(todo.repeatRule, todo.dueDate)?.let { "↻ $it" },
                        todo.remindAt?.let { "알람 ${formatTime(it)}" },
                        todo.note.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                connectionsHost?.let { host -> ConnectionsIconButton(ref = RecordRef.of(todo), host = host) }
                TextButton(onClick = onEdit) { Text("고치기") }
                IconButton(onClick = onDelete) {
                    Icon(imageVector = Icons.Outlined.Delete, contentDescription = "할 일 지우기")
                }
            }
            // 사진이 있는 할 일만 작은 줄이 붙습니다. 따로 여는 화면이 없어 여기서 눌러 크게 봅니다.
            // 체크 상자(48)와 글 앞 여백(4)만큼 들여 제목 아래에 맞춥니다 — 줄 안에 넣으면 체크 상자가 가운데로 내려갑니다.
            if (todo.imageUris.isNotEmpty()) {
                Box(modifier = Modifier.padding(start = 52.dp, top = 2.dp, bottom = 4.dp)) {
                    AttachmentThumbnails(
                        imageUris = todo.imageUris,
                        videoUris = emptyList(),
                        serverUrl = serverUrl,
                        apiKey = apiKey,
                        onOpenImage = onOpenImage,
                        size = 56.dp
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodoEditDialog(
    draft: TodoDraft,
    original: TodoEntity?,
    today: LocalDate,
    serverUrl: String,
    apiKey: String,
    onDismiss: () -> Unit,
    onSave: (TodoDraft) -> Unit
) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(draft) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("할 일 고치기") },
        text = {
            // 사진까지 붙으면 작은 화면에서 넘칩니다. 창 안에서 밀어 봅니다.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = current.title,
                    onValueChange = { current = current.copy(title = it) },
                    label = { Text("할 일") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = current.note,
                    onValueChange = { current = current.copy(note = it) },
                    label = { Text("메모") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val date = current.dueDate ?: today
                        DatePickerDialog(
                            context,
                            { _, year, month, dayOfMonth ->
                                current = current.copy(dueDate = LocalDate.of(year, month + 1, dayOfMonth))
                            },
                            date.year,
                            date.monthValue - 1,
                            date.dayOfMonth
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(current.dueDate?.let { "날짜 $it" } ?: "날짜 없음 (언젠가)")
                }
                if (current.dueDate != null) {
                    // 날짜를 지우면 알람도 함께 지웁니다. 붙을 날이 없는 알람은 언제 울릴지 정할 수 없습니다.
                    TextButton(
                        // 날짜가 없으면 반복할 날도 없습니다.
                        onClick = { current = current.copy(dueDate = null, remindAt = null, repeat = TodoRepeatKind.NONE) },
                        modifier = Modifier.testTag(todoClearDateTag)
                    ) {
                        Text("날짜 지우기")
                    }
                }
                OutlinedButton(
                    // 날짜가 없으면 알람을 걸 날이 없습니다.
                    enabled = current.dueDate != null,
                    onClick = {
                        val dueDate = current.dueDate ?: return@OutlinedButton
                        val base = current.remindAt?.let {
                            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime()
                        } ?: LocalDateTime.of(dueDate, java.time.LocalTime.of(9, 0))
                        TimePickerDialog(
                            context,
                            { _, hour, minute ->
                                current = current.copy(remindAt = toEpochMillis(dueDate, hour, minute))
                            },
                            base.hour,
                            base.minute,
                            true
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        current.remindAt?.let { "알람 ${formatTime(it)}" }
                            ?: if (current.dueDate == null) "날짜를 정해야 알람을 걸 수 있습니다" else "알람 없음"
                    )
                }
                if (current.remindAt != null) {
                    TextButton(onClick = { current = current.copy(remindAt = null) }) {
                        Text("알람 지우기")
                    }
                }
                // 반복(사용자가 정함, 2026-11-19). 끝내면 다음 회차가 새 할 일로 생깁니다.
                Text(text = "반복", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TodoRepeatKind.choices.forEach { kind ->
                        FilterChip(
                            selected = current.repeat == kind,
                            enabled = current.dueDate != null || kind == TodoRepeatKind.NONE,
                            onClick = { current = current.copy(repeat = kind) },
                            label = { Text(kind.label) },
                            modifier = Modifier.testTag(todoEditRepeatTag(kind))
                        )
                    }
                }
                val repeatLabel = TodoRepeats.label(
                    TodoRepeats.ruleFor(current.repeat, current.dueDate, original),
                    current.dueDate?.toString()
                )
                Text(
                    text = when {
                        current.dueDate == null -> "날짜를 정해야 반복할 수 있습니다"
                        repeatLabel != null -> "↻ $repeatLabel · 끝내면 다음 회차가 생깁니다"
                        else -> "한 번만 합니다"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(text = "사진", style = MaterialTheme.typography.titleSmall)
                PhotoPicker(
                    images = current.imageUris,
                    onChange = { current = current.copy(imageUris = it) },
                    enabled = true,
                    serverUrl = serverUrl,
                    apiKey = apiKey,
                    addTag = todoEditPhotoTag
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = current.title.isNotBlank(),
                onClick = { onSave(current) }
            ) {
                Text("저장")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

internal const val todoClearDateTag = "todo_clear_date"

/** 날짜를 바꾸면 알람도 그 날짜로 따라가야 합니다. 시각만 남으면 지난 날에 걸립니다. */
private fun toEpochMillis(date: LocalDate, hour: Int, minute: Int): Long {
    val calendar = Calendar.getInstance().apply {
        set(date.year, date.monthValue - 1, date.dayOfMonth, hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return calendar.timeInMillis
}

private fun formatTime(millis: Long): String = Instant.ofEpochMilli(millis)
    .atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("M월 d일 HH:mm"))
