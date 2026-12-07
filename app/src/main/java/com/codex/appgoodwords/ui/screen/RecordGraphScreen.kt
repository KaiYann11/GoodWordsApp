package com.codex.appgoodwords.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.codex.appgoodwords.data.*

internal fun graphNodeTag(ref: RecordRef) = "graph_node_${ref.kind}_${ref.syncId}"

/** 기존 연결 계산기를 사용해 선택한 기록의 이웃만 그립니다. 탐색으로 연결 데이터를 바꾸지 않습니다. */
@Composable
fun RecordGraphDialog(
    index: RecordIndex,
    links: List<RecordLinkEntity>,
    initial: RecordRef? = null,
    onOpen: (LinkedRecord) -> Unit,
    onDismiss: () -> Unit
) {
    var kinds by rememberSaveable { mutableStateOf(initial?.let { listOf(it.kind) }.orEmpty()) }
    var ids by rememberSaveable { mutableStateOf(initial?.let { listOf(it.syncId) }.orEmpty()) }
    var choosing by rememberSaveable { mutableStateOf(initial == null) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    val ref = ids.lastOrNull()?.let { RecordRef(kinds.last(), it) }
    val center = ref?.let(index::resolve)
    val connections = remember(index, links, ref) { ref?.let { index.connectionsOf(it, links) } }
    val neighbors = connections?.let { it.direct.map { record -> record to false } + it.mentions.map { record -> record to true } }.orEmpty()
    val pageCount = ((neighbors.size + 3) / 4).coerceAtLeast(1)
    val currentPage = page.coerceIn(0, pageCount - 1)
    fun focus(record: LinkedRecord) {
        if (record.ref != ref) {
            kinds = kinds + record.ref.kind
            ids = ids + record.ref.syncId
        }
        choosing = false
        page = 0
    }
    fun back() {
        when {
            choosing && ref != null -> choosing = false
            ids.size > 1 -> { ids = ids.dropLast(1); kinds = kinds.dropLast(1); page = 0 }
            else -> onDismiss()
        }
    }
    Dialog(onDismissRequest = { back() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler { back() }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { back() }, modifier = Modifier.testTag("graph_back")) { Text("뒤로") }
                    Text("기록 관계도", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("닫기") }
                }
                if (choosing) {
                    OutlinedTextField(query, { query = it }, singleLine = true,
                        label = { Text("기록 제목·종류 검색") }, modifier = Modifier.fillMaxWidth().testTag("graph_search"))
                    val records = remember(index, query) { index.allRecords().filter {
                        query.isBlank() || it.title.contains(query.trim(), true) || it.label.contains(query.trim(), true)
                    } }
                    if (records.isEmpty()) Text("표시할 기록이 없습니다.", Modifier.padding(16.dp))
                    LazyColumn(Modifier.weight(1f)) {
                        items(records, key = { it.ref.kind + ":" + it.ref.syncId }) { record ->
                            TextButton(onClick = { focus(record) }, modifier = Modifier.fillMaxWidth().testTag("graph_pick_${record.ref.syncId}")) {
                                Text("${record.label} · ${record.title}", Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).testTag("graph_content"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            TextButton(onClick = { choosing = true; query = "" }, modifier = Modifier.testTag("graph_choose")) { Text("다른 기록 찾기") }
                        }
                        if (center == null) item { Text("기록이 삭제되었거나 아직 동기화되지 않았습니다. 다른 기록을 선택해 주세요.") }
                        else {
                            item {
                                Text("${center.label} · ${center.title}", style = MaterialTheme.typography.titleMedium)
                                Text("실선: 직접 연결 · 점선: 이름 언급", style = MaterialTheme.typography.bodySmall)
                                Text("주변 기록을 누르면 그 기록의 연결을 펼칩니다.", style = MaterialTheme.typography.bodySmall)
                            }
                            item {
                                GraphNeighborhood(center, neighbors.drop(currentPage * 4).take(4), onFocus = { focus(it) })
                            }
                            item {
                                if (neighbors.isEmpty()) Text("아직 연결된 기록이 없습니다.")
                                else Text("직접 연결 ${connections!!.direct.size}개 · 이름 언급 ${connections.mentions.size}개")
                                if (pageCount > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { page = currentPage - 1 }, enabled = currentPage > 0) { Text("이전 연결") }
                                    Text("${currentPage + 1} / $pageCount")
                                    TextButton(onClick = { page = currentPage + 1 }, enabled = currentPage < pageCount - 1,
                                        modifier = Modifier.testTag("graph_next")) { Text("다음 연결") }
                                }
                                Button(onClick = { onOpen(center) }, modifier = Modifier.fillMaxWidth().testTag("graph_open")) { Text("이 기록 열기") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphNeighborhood(center: LinkedRecord, neighbors: List<Pair<LinkedRecord, Boolean>>, onFocus: (LinkedRecord) -> Unit) {
    val line = MaterialTheme.colorScheme.primary
    val mentionLine = MaterialTheme.colorScheme.tertiary
    BoxWithConstraints(Modifier.fillMaxWidth().height(360.dp).testTag("graph_canvas")) {
        val nodeWidth = minOf(104.dp, maxWidth / 3)
        val nodeHeight = 72.dp
        val cx = maxWidth / 2
        val cy = 180.dp
        val positions = listOf(cx to 42.dp, (maxWidth - nodeWidth / 2) to cy, cx to 318.dp, (nodeWidth / 2) to cy)
        Canvas(Modifier.fillMaxSize()) {
            neighbors.forEachIndexed { i, (_, mention) ->
                val (x, y) = positions[i]
                drawLine(if (mention) mentionLine else line, Offset(cx.toPx(), cy.toPx()), Offset(x.toPx(), y.toPx()),
                    strokeWidth = 2.dp.toPx(), pathEffect = if (mention) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.dp.toPx())) else null)
            }
        }
        Surface(Modifier.offset(cx - nodeWidth / 2, cy - nodeHeight / 2).size(nodeWidth, nodeHeight).testTag("graph_center"),
            shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
            Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.Center) {
                Text(center.label, style = MaterialTheme.typography.labelSmall)
                Text(center.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        neighbors.forEachIndexed { i, (record, mention) ->
            val (x, y) = positions[i]
            Surface(onClick = { onFocus(record) },
                modifier = Modifier.offset(x - nodeWidth / 2, y - nodeHeight / 2).size(nodeWidth, nodeHeight).testTag(graphNodeTag(record.ref)),
                shape = MaterialTheme.shapes.medium,
                color = if (mention) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.padding(6.dp), verticalArrangement = Arrangement.Center) {
                    Text(if (mention) "이름 언급 · ${record.label}" else "직접 연결 · ${record.label}", maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                    Text(record.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
