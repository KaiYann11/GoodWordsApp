package com.codex.appgoodwords.data

import kotlin.math.*

data class GraphEdge(val a: RecordRef, val b: RecordRef, val mention: Boolean)
data class GraphPoint(val x: Float, val y: Float)
data class RecordGraph(val records: List<LinkedRecord>, val edges: List<GraphEdge>) {
    val adjacent: Map<RecordRef, List<GraphEdge>> = buildMap {
        edges.forEach { edge ->
            put(edge.a, get(edge.a).orEmpty() + edge)
            put(edge.b, get(edge.b).orEmpty() + edge)
        }
    }
    fun degree(ref: RecordRef) = adjacent[ref].orEmpty().size
    fun visible(label: String, query: String, isolated: Boolean): RecordGraph {
        val nodes = records.filter { (label.isEmpty() || it.label == label) &&
            (query.isBlank() || it.title.contains(query.trim(), true) || it.label.contains(query.trim(), true)) &&
            (isolated || degree(it.ref) > 0) }
        val refs = nodes.mapTo(HashSet()) { it.ref }
        return RecordGraph(nodes, edges.filter { it.a in refs && it.b in refs })
    }
    companion object {
        /** Same connection rules as record details; no snippets or diary body enter the graph. */
        fun build(index: RecordIndex, links: List<RecordLinkEntity>): RecordGraph {
            val records = index.allRecords()
            val ranks = records.mapIndexed { i, record -> record.ref to i }.toMap()
            val edges = LinkedHashMap<Pair<Int, Int>, GraphEdge>()
            records.forEach { record ->
                val connections = index.connectionsOf(record.ref, links)
                fun add(other: LinkedRecord, mention: Boolean) {
                    val a = ranks.getValue(record.ref); val b = ranks.getValue(other.ref)
                    if (a == b) return
                    val key = minOf(a, b) to maxOf(a, b)
                    if (edges[key] == null || !mention) edges[key] = GraphEdge(records[key.first].ref, records[key.second].ref, mention)
                }
                connections.direct.forEach { add(it, false) }
                connections.mentions.forEach { add(it, true) }
            }
            return RecordGraph(records, edges.values.toList())
        }
    }
}

/** Each connected component has its own space; grid repulsion avoids all-pairs work on large libraries. */
fun RecordGraph.layout(): Map<RecordRef, GraphPoint> {
    if (records.isEmpty()) return emptyMap()
    val unseen = records.mapTo(LinkedHashSet()) { it.ref }
    val components = mutableListOf<List<RecordRef>>()
    while (unseen.isNotEmpty()) {
        val queue = ArrayDeque<RecordRef>(); queue.add(unseen.first().also { unseen.remove(it) })
        val component = mutableListOf<RecordRef>()
        while (queue.isNotEmpty()) {
            val ref = queue.removeFirst(); component.add(ref)
            adjacent[ref].orEmpty().forEach { edge ->
                val next = if (edge.a == ref) edge.b else edge.a
                if (unseen.remove(next)) queue.add(next)
            }
        }
        components.add(component)
    }
    val result = LinkedHashMap<RecordRef, GraphPoint>()
    var offsetX = 0f; var offsetY = 0f; var rowHeight = 0f
    val rowWidth = max(400f, sqrt(records.size.toFloat()) * 100f)
    components.sortedByDescending { it.size }.forEach { component ->
        val ids = component.withIndex().associate { it.value to it.index }
        val x = FloatArray(component.size) { cos(it * 2.39996).toFloat() * sqrt(it + 1f) * 42f }
        val y = FloatArray(component.size) { sin(it * 2.39996).toFloat() * sqrt(it + 1f) * 42f }
        val localEdges = component.flatMap { adjacent[it].orEmpty() }.distinct()
        repeat(50) {
            val dx = FloatArray(x.size); val dy = FloatArray(y.size)
            val buckets = HashMap<Pair<Int, Int>, MutableList<Int>>()
            x.indices.forEach { i -> buckets.getOrPut(floor(x[i] / 80).toInt() to floor(y[i] / 80).toInt()) { mutableListOf() }.add(i) }
            x.indices.forEach { i ->
                val gx = floor(x[i] / 80).toInt(); val gy = floor(y[i] / 80).toInt()
                for (bx in gx-1..gx+1) for (by in gy-1..gy+1) buckets[bx to by].orEmpty().forEach { j ->
                    if (i != j) {
                        val vx = x[i]-x[j]; val vy = y[i]-y[j]; val d = max(1f, hypot(vx, vy))
                        val force = max(0f, 75f-d) * 0.12f
                        dx[i] += vx/d*force; dy[i] += vy/d*force
                    }
                }
            }
            localEdges.forEach { edge ->
                val a = ids.getValue(edge.a); val b = ids.getValue(edge.b)
                val vx = x[b]-x[a]; val vy = y[b]-y[a]; val d = max(1f, hypot(vx, vy)); val force = (d-85f)*0.025f
                dx[a] += vx/d*force; dy[a] += vy/d*force; dx[b] -= vx/d*force; dy[b] -= vy/d*force
            }
            x.indices.forEach { i -> x[i] += dx[i].coerceIn(-10f,10f); y[i] += dy[i].coerceIn(-10f,10f) }
        }
        val minX = x.min(); val minY = y.min(); val width = x.max()-minX+110f; val height = y.max()-minY+110f
        if (offsetX > 0 && offsetX+width > rowWidth) { offsetX=0f; offsetY += rowHeight; rowHeight=0f }
        component.forEachIndexed { i, ref -> result[ref] = GraphPoint(x[i]-minX+offsetX+55f,y[i]-minY+offsetY+55f) }
        offsetX += width; rowHeight=max(rowHeight,height)
    }
    return result
}
