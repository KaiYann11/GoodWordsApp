package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.Connections
import com.codex.appgoodwords.data.LinkedRecord
import com.codex.appgoodwords.data.RecordRef
import kotlinx.coroutines.launch

internal fun recordConnectionsButtonTag(syncId: String): String = "record_connections_$syncId"
internal const val recordConnectionsPanelTag = "record_connections_panel"
internal const val recordConnectionsGraphTag = "record_connections_graph"
internal const val recordConnectionsDialogTag = "record_connections_dialog"

/**
 * 이어진 기록을 그리고, 잇고, 푸는 데 드는 것(기록 연결 2단계, 2026-12-09). 앱 한 곳(`AppGoodWordsApp`)에서 만들어 화면마다
 * 넘깁니다 — 화면마다 따로 셈하면 같은 기록이 화면마다 다른 연결을 말합니다. 셈은 [com.codex.appgoodwords.data.RecordIndex]입니다.
 */
class RecordConnectionsHost(
    val connectionsOf: (RecordRef) -> Connections,
    /** 이을 기록 찾기 — 검색과 같은 규칙이고 잠긴 일기는 찾지 않습니다. */
    val searchRecords: (String) -> List<LinkedRecord>,
    val link: suspend (RecordRef, RecordRef) -> Result<Boolean>,
    val unlink: suspend (RecordRef, RecordRef) -> Result<Int>,
    /** 이어진 기록을 그 기록이 사는 화면으로 엽니다. */
    val open: (LinkedRecord) -> Unit,
    /** 이 기록을 가운데 두고 관계도를 엽니다. */
    val openGraph: (RecordRef) -> Unit,
    /** 목록 카드의 단추가 부릅니다 — 이어진 기록 창을 띄웁니다. */
    val showConnections: (RecordRef) -> Unit,
    val message: (String) -> Unit
) {
    /** 단추에 붙일 수 — 직접 이은 것과 이름이 나온 곳을 합친 것. */
    fun count(ref: RecordRef): Int = connectionsOf(ref).let { it.direct.size + it.mentions.size }
}

/**
 * 상세 화면 아래의 이어진 기록 칸. 행복한 순간·좋아하는 것 화면과 같은 칸(직접 이은 것 + 이름이 나온 곳, *기록 잇기*)에
 * *관계도로 보기*를 얹었습니다.
 */
@Composable
fun RecordConnectionsPanel(
    ref: RecordRef,
    host: RecordConnectionsHost,
    modifier: Modifier = Modifier,
    /** 창 안에서 쓸 때, 다른 화면으로 가기 전에 창을 닫습니다. */
    onLeave: () -> Unit = {}
) {
    val connections = remember(ref, host) { host.connectionsOf(ref) }
    var linking by rememberSaveable(ref.kind, ref.syncId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (linking) {
        LinkPickerDialog(
            self = ref,
            linked = connections.direct.mapTo(HashSet()) { it.ref },
            searchRecords = host.searchRecords,
            onPick = { other ->
                host.link(ref, other)
                    .onSuccess { added -> host.message(if (added) "이었습니다." else "이미 이어져 있습니다.") }
                    .onFailure { host.message(it.message ?: "잇지 못했습니다.") }
            },
            onDismiss = { linking = false }
        )
    }

    Column(modifier = modifier.fillMaxWidth().testTag(recordConnectionsPanelTag), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ConnectionsSection(
            connections = connections,
            onLink = { linking = true },
            onOpen = { record -> onLeave(); host.open(record) },
            onUnlink = { record ->
                scope.launch {
                    host.unlink(ref, record.ref)
                        .onSuccess { host.message("잇기를 풀었습니다.") }
                        .onFailure { host.message(it.message ?: "풀지 못했습니다.") }
                }
            },
            onPromote = { record ->
                scope.launch {
                    host.link(ref, record.ref)
                        .onSuccess { host.message("이었습니다.") }
                        .onFailure { host.message(it.message ?: "잇지 못했습니다.") }
                }
            }
        )
        TextButton(
            onClick = { onLeave(); host.openGraph(ref) },
            modifier = Modifier.testTag(recordConnectionsGraphTag)
        ) { Text("관계도로 보기") }
    }
}

/**
 * 상세 화면이 따로 없는 기록(일기·할 일·책)의 이어진 기록. 목록 카드의 단추로 엽니다 — 고치기 창 안에 두면 이어진 기록을
 * 열러 갈 때 고치던 글이 사라집니다.
 */
@Composable
fun RecordConnectionsDialog(
    ref: RecordRef,
    title: String,
    host: RecordConnectionsHost,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(recordConnectionsDialogTag),
        title = { Text(title, maxLines = 2) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                RecordConnectionsPanel(ref = ref, host = host, onLeave = onDismiss)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } }
    )
}

/** 목록 카드에 붙는 글자 단추 — "이어진 기록 3", 없으면 "기록 잇기". */
@Composable
fun ConnectionsTextButton(ref: RecordRef, host: RecordConnectionsHost, modifier: Modifier = Modifier) {
    val count = remember(ref, host) { host.count(ref) }
    TextButton(
        onClick = { host.showConnections(ref) },
        modifier = modifier.testTag(recordConnectionsButtonTag(ref.syncId))
    ) { Text(if (count > 0) "이어진 기록 $count" else "기록 잇기") }
}

/** 줄이 좁은 카드(할 일)에 붙는 고리 단추. 이어진 것이 있으면 수를 곁에 둡니다. */
@Composable
fun ConnectionsIconButton(ref: RecordRef, host: RecordConnectionsHost, modifier: Modifier = Modifier) {
    val count = remember(ref, host) { host.count(ref) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        IconButton(
            onClick = { host.showConnections(ref) },
            modifier = Modifier.testTag(recordConnectionsButtonTag(ref.syncId))
        ) {
            Icon(
                imageVector = Icons.Outlined.Link,
                contentDescription = if (count > 0) "이어진 기록 ${count}개" else "기록 잇기",
                tint = if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (count > 0) {
            Text(
                text = "$count",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
