package com.codex.appgoodwords.data

import org.junit.Assert.*
import org.junit.Test

class RecordGraphTest {
    private val a=ContentItemEntity(id=1,syncId="a",type=ContentType.MEMO,title="Memo",body="BookName")
    private val b=BookEntity(id=2,syncId="b",title="BookName")
    private val isolated=a.copy(id=3,syncId="c",title="Alone",body="")
    private val link=RecordLinkEntity(fromKind=RecordKind.CONTENT_ITEM.name,fromSyncId="a",toKind=RecordKind.BOOK.name,toSyncId="b")
    @Test fun directOverridesMentionAndDuplicateReverseEdge() {
        val graph=RecordGraph.build(RecordIndex(items=listOf(a,isolated),books=listOf(b)),listOf(link,link))
        assertEquals(1,graph.edges.size); assertFalse(graph.edges.single().mention)
        assertEquals(1,graph.degree(RecordRef.of(a)))
        assertEquals(2,graph.visible("","",false).records.size)
        assertEquals(3,graph.visible("","",true).records.size)
        val filtered=graph.visible("책","",false)
        assertEquals(listOf("BookName"),filtered.records.map { it.title }); assertTrue(filtered.edges.isEmpty())
    }
    @Test fun deletedEndpointsAndSelfLinksAreExcluded() {
        val graph=RecordGraph.build(RecordIndex(items=listOf(a)),listOf(link,link.copy(toKind=link.fromKind,toSyncId="a")))
        assertTrue(graph.edges.isEmpty())
    }
    @Test fun lockedDiaryNeverExposesTitleOrSnippetAndLayoutKeepsAllNodes() {
        val diary=DiaryEntity(id=4,syncId="d",entryDate="2026-12-08",title="SECRET",body="BookName")
        val graph=RecordGraph.build(RecordIndex(books=listOf(b),diaries=listOf(diary),diaryLocked=true),emptyList())
        assertEquals(1,graph.edges.size); assertTrue(graph.edges.single().mention)
        assertTrue(graph.records.none { it.title.contains("SECRET") || it.snippet.isNotEmpty() })
        assertTrue(graph.visible("","SECRET",true).records.isEmpty())
        val points=graph.layout(); assertEquals(2,points.size)
        assertTrue(points.values.all { it.x.isFinite() && it.y.isFinite() })
        assertEquals(points,graph.layout())
    }
    @Test fun layoutIncludesLargeLibrariesWithoutTruncation() {
        val items=(1..600).map { a.copy(id=it.toLong(),syncId="n$it",body="") }
        val graph=RecordGraph.build(RecordIndex(items=items),emptyList())
        val points=graph.layout()
        assertEquals(600,points.size); assertEquals(600,points.values.toSet().size)
    }
}
