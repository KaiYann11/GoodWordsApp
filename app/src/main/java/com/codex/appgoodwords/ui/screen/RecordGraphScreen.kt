package com.codex.appgoodwords.ui.screen

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.codex.appgoodwords.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

internal fun graphNodeTag(ref: RecordRef) = "graph_node_${ref.kind}_${ref.syncId}"
private fun recordColor(record: LinkedRecord): Color {
    val ordinal = record.contentType?.ordinal ?: (ContentType.values().size + RecordKind.values().indexOfFirst { it.name == record.ref.kind })
    return Color(android.graphics.Color.HSVToColor(floatArrayOf((ordinal * 137.508f) % 360f, 0.68f, 0.78f)))
}
private data class GraphView(val graph: RecordGraph, val points: Map<RecordRef, GraphPoint>)

@Composable
fun RecordGraphDialog(index: RecordIndex, links: List<RecordLinkEntity>, initial: RecordRef? = null,
    onOpen: (LinkedRecord) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var isolated by rememberSaveable { mutableStateOf(false) }
    var listMode by rememberSaveable { mutableStateOf(false) }
    var selectedKind by rememberSaveable { mutableStateOf(initial?.kind) }
    var selectedId by rememberSaveable { mutableStateOf(initial?.syncId) }
    val selectedRef = selectedId?.let { id -> selectedKind?.let { RecordRef(it, id) } }
    fun select(record: LinkedRecord) { selectedKind = record.ref.kind; selectedId = record.ref.syncId }
    val graph by produceState<RecordGraph?>(null, index, links) {
        value = null
        value = withContext(Dispatchers.Default) { RecordGraph.build(index, links) }
    }
    val view by produceState<GraphView?>(null, graph, label, query, isolated) {
        value = null
        val source = graph
        if (source != null) value = withContext(Dispatchers.Default) {
            val visible = source.visible(label, query, isolated)
            GraphView(visible, visible.layout())
        }
    }
    val selected = selectedRef?.let(index::resolve)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("기록 관계도", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text("닫기") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!listMode, { listMode=false }, label={ Text("전체 관계도") }, modifier=Modifier.testTag("graph_mode"))
                    FilterChip(listMode, { listMode=true }, label={ Text("종류별 목록") }, modifier=Modifier.testTag("graph_list_mode"))
                }
                OutlinedTextField(query, { query=it }, singleLine=true, label={ Text("기록 제목·종류 검색") },
                    modifier=Modifier.fillMaxWidth().testTag("graph_search"))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    FilterChip(label.isEmpty(), { label="" }, label={Text("모든 종류")})
                    graph?.records?.map { it.label }?.distinct()?.sorted()?.forEach { kind ->
                        FilterChip(label==kind, { label=if(label==kind) "" else kind }, label={Text(kind)}, leadingIcon={ Text("●", color=recordColor(graph!!.records.first { it.label==kind })) },
                            modifier=Modifier.testTag("graph_filter_$kind"))
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Checkbox(isolated, { isolated=it }, modifier=Modifier.testTag("graph_isolated"))
                    Text("연결 없는 기록도 보기", style=MaterialTheme.typography.bodySmall)
                }
                val current = view
                if (current == null) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment=Alignment.Center) { CircularProgressIndicator() }
                else {
                    Text("기록 ${current.graph.records.size}개 · 연결 ${current.graph.edges.size}개", style=MaterialTheme.typography.labelMedium,
                        modifier=Modifier.testTag("graph_counts"))
                    if (current.graph.records.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment=Alignment.Center) {
                        Text("표시할 연결이 없습니다. 검색·종류 필터를 바꾸거나 연결 없는 기록도 표시해 보세요.")
                    } else if (listMode) {
                        LazyColumn(Modifier.weight(1f).testTag("graph_list"), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            current.graph.records.groupBy { it.label }.toSortedMap().forEach { (kind, records) ->
                                item(key="heading_$kind") { Text("$kind · ${records.size}개", Modifier.padding(top=8.dp), style=MaterialTheme.typography.titleSmall) }
                                items(records.sortedWith(compareByDescending<LinkedRecord> { graph!!.degree(it.ref) }.thenBy { it.title }), key={it.ref.kind+it.ref.syncId}) { record ->
                                    Surface(onClick={select(record)}, modifier=Modifier.fillMaxWidth().testTag("graph_pick_${record.ref.syncId}"),
                                        color=if(record.ref==selectedRef) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        shape=MaterialTheme.shapes.medium) {
                                        Column(Modifier.padding(12.dp)) {
                                            Text(record.title, maxLines=2, overflow=TextOverflow.Ellipsis)
                                            Text("${record.label} · 전체 연결 ${graph!!.degree(record.ref)}개", style=MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        GraphCanvas(current, selectedRef, Modifier.weight(1f), ::select)
                    }
                    if (selected != null) {
                        val connections = graph?.adjacent?.get(selected.ref).orEmpty()
                        val neighbors = connections.mapNotNull { edge -> index.resolve(if(edge.a==selected.ref) edge.b else edge.a)?.let { it to edge.mention } }
                        Surface(color=MaterialTheme.colorScheme.surfaceVariant, shape=MaterialTheme.shapes.medium) {
                            Column(Modifier.padding(10.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                Text("${selected.label} · ${selected.title}", maxLines=2, overflow=TextOverflow.Ellipsis, style=MaterialTheme.typography.titleSmall)
                                Text("직접 연결 ${connections.count { !it.mention }}개 · 이름 언급 ${connections.count { it.mention }}개", style=MaterialTheme.typography.labelSmall)
                                if (neighbors.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                    neighbors.forEach { (record, mention) ->
                                        TextButton(onClick={select(record)}, modifier=Modifier.testTag(graphNodeTag(record.ref))) {
                                            Text("${if(mention) "언급" else "연결"} · ${record.label}\n${record.title.take(22)}")
                                        }
                                    }
                                }
                                Row {
                                    TextButton(onClick={onOpen(selected)}, modifier=Modifier.testTag("graph_open")) { Text("이 기록 열기") }
                                    TextButton(onClick={ selectedId=null; selectedKind=null }) { Text("선택 해제") }
                                }
                            }
                        }
                    } else if (selectedRef != null) Text("기록이 삭제되었거나 아직 동기화되지 않았습니다.")
                }
            }
        }
    }
}

@Composable
private fun GraphCanvas(view: GraphView, selected: RecordRef?, modifier: Modifier, onSelect: (LinkedRecord) -> Unit) {
    var zoom by remember(view) { mutableFloatStateOf(1f) }
    var pan by remember(view) { mutableStateOf(Offset.Zero) }
    val foreground = MaterialTheme.colorScheme.onSurface
    val lineColor = MaterialTheme.colorScheme.outline
    val latestSelect by rememberUpdatedState(onSelect)
    val highlight = remember(view, selected) {
        selected?.let { view.graph.adjacent[it] }.orEmpty().flatMap { listOf(it.a,it.b) }.toSet() + listOfNotNull(selected)
    }
    val maxX = view.points.values.maxOfOrNull { it.x }?.plus(55f) ?: 110f
    val maxY = view.points.values.maxOfOrNull { it.y }?.plus(55f) ?: 110f
    fun scale(width: Float, height: Float) = min(width/maxX, height/maxY)*zoom
    fun point(ref: RecordRef, width: Float, height: Float): Offset {
        val p = view.points.getValue(ref); val s=scale(width,height)
        return Offset((p.x-maxX/2)*s+width/2,(p.y-maxY/2)*s+height/2)+pan
    }
    Column(modifier.fillMaxWidth()) {
        Text("실선: 직접 연결 · 점선: 이름 언급", style=MaterialTheme.typography.labelSmall)
        Text("점을 눌러 연결 확인 · 두 손가락 확대 · 끌어서 이동", style=MaterialTheme.typography.labelSmall)
        Canvas(Modifier.weight(1f).fillMaxWidth().testTag("graph_canvas")
            .semantics { contentDescription="전체 기록 관계도. 종류별 목록에서도 기록을 선택할 수 있습니다." }
            .pointerInput(view) { detectTransformGestures { centroid, drag, factor, _ ->
                val old=zoom; zoom=(zoom*factor).coerceIn(0.5f,10f)
                val center=Offset(size.width/2f,size.height/2f)
                pan=(pan+center-centroid)*(zoom/old)+centroid-center+drag
            } }
            .pointerInput(view) { detectTapGestures { tap ->
                val target=view.graph.records.minByOrNull { (point(it.ref,size.width.toFloat(),size.height.toFloat())-tap).getDistance() }
                if(target!=null && (point(target.ref,size.width.toFloat(),size.height.toFloat())-tap).getDistance()<=26.dp.toPx()) latestSelect(target)
            } }) {
            clipRect {
                view.graph.edges.forEach { edge ->
                    val active = selected==null || edge.a==selected || edge.b==selected
                    drawLine(lineColor.copy(alpha=if(active) 0.7f else 0.12f),point(edge.a,size.width,size.height),point(edge.b,size.width,size.height),
                        strokeWidth=if(active) 1.5.dp.toPx() else 1.dp.toPx(), pathEffect=if(edge.mention) PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(),5.dp.toPx())) else null)
                }
                val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize=12.dp.toPx(); color=foreground.toArgb() }
                val boxes=mutableListOf<android.graphics.RectF>()
                view.graph.records.sortedBy { if(it.ref==selected) 0 else 1 }.forEach { record ->
                    val p=point(record.ref,size.width,size.height)
                    if(p.x in -30f..(size.width+30) && p.y in -30f..(size.height+30)) {
                        val active=selected==null || record.ref in highlight
                        val radius=(if(record.ref==selected) 9.dp else 6.dp).toPx()
                        drawCircle(recordColor(record).copy(alpha=if(active) 1f else 0.2f),radius,p)
                        if(record.ref==selected) drawCircle(foreground, radius+4.dp.toPx(),p,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        if(record.ref==selected || (active && (zoom>=1.8f || view.graph.records.size<=25))) {
                            val text=record.title.take(18); val tx=p.x+radius+5.dp.toPx(); val ty=p.y+4.dp.toPx()
                            val box=android.graphics.RectF(tx,ty-paint.textSize,tx+paint.measureText(text),ty+4f)
                            if(record.ref==selected || boxes.none { android.graphics.RectF.intersects(it,box) }) {
                                drawContext.canvas.nativeCanvas.drawText(text,tx,ty,paint); boxes.add(box)
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick={zoom=(zoom/1.4f).coerceAtLeast(0.5f)}, modifier=Modifier.testTag("graph_zoom_out")) { Text("축소") }
            TextButton(onClick={zoom=(zoom*1.4f).coerceAtMost(10f)}, modifier=Modifier.testTag("graph_zoom_in")) { Text("확대") }
            TextButton(onClick={zoom=1f;pan=Offset.Zero}, modifier=Modifier.testTag("graph_fit")) { Text("전체 맞춤") }
        }
    }
}
