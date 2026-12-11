package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** 홈 글귀 카드에 붙일 메모를 고르는 셈(사용자가 정함, 2026-12-11 — 가장 최근 메모 한 줄). */
class ContentMemosTest {
    @Test
    fun eachQuoteGetsItsMostRecentlyWrittenMemo() {
        val memos = listOf(
            ContentMemoEntity(id = 1, contentItemId = 10, contentTitle = "a", body = "처음 생각", createdAt = 100),
            ContentMemoEntity(id = 2, contentItemId = 10, contentTitle = "a", body = "나중 생각", createdAt = 300),
            ContentMemoEntity(id = 3, contentItemId = 10, contentTitle = "a", body = "  ", createdAt = 400),
            ContentMemoEntity(id = 4, contentItemId = 20, contentTitle = "b", body = "같은 시각 앞", createdAt = 200),
            ContentMemoEntity(id = 5, contentItemId = 20, contentTitle = "b", body = "같은 시각 뒤", createdAt = 200),
            ContentMemoEntity(id = 6, contentItemId = 30, contentTitle = "c", body = "", createdAt = 500)
        )

        val latest = ContentMemos.latestByItem(memos)

        // 빈 메모는 건너뛰고 그 앞의 생각을, 같은 시각이면 나중에 들어온 것을 고릅니다. 빈 메모뿐인 글귀는 없습니다.
        assertEquals(mapOf(10L to "나중 생각", 20L to "같은 시각 뒤"), latest.mapValues { it.value.body })
    }
}
