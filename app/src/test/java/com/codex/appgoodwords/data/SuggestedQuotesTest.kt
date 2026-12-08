package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI가 권한 글귀가 이미 보관함에 있는지(사용자가 정함, 2026-12-09). 모델은 같은 글귀를 띄어쓰기만 바꾸거나 따옴표를 둘러
 * 돌려주곤 해서, 그런 차이는 같은 것으로 봐야 "이미 보관함에 있음"이 제 구실을 합니다.
 */
class SuggestedQuotesTest {
    private val library = listOf(
        ContentItemEntity(type = ContentType.QUOTE, title = "삶은", body = "삶은 가까이서 보면 비극이지만\n멀리서 보면 희극이다"),
        ContentItemEntity(type = ContentType.MEMO, title = "내 다짐", body = "오늘 할 일을 내일로 미루지 말자"),
        // 본문이 빈 기록은 제목으로 견줍니다(링크·영상은 제목만 있기도 합니다).
        ContentItemEntity(type = ContentType.LINK, title = "Stay Hungry, Stay Foolish", body = "")
    )

    @Test
    fun spacesLineBreaksCaseAndQuoteMarksDoNotMatter() {
        assertTrue(SuggestedQuotes.isOwned("“삶은 가까이서 보면 비극이지만 멀리서 보면 희극이다”", library))
        assertTrue(SuggestedQuotes.isOwned("삶은가까이서보면비극이지만멀리서보면희극이다", library))
        assertTrue(SuggestedQuotes.isOwned("  stay hungry,  STAY foolish ", library))
    }

    @Test
    fun whatIWroteMyselfCountsAsOwnedToo() {
        // 내가 적어 둔 말이 남의 좋은 말인 척 추천으로 돌아오지 않게 합니다.
        assertTrue(SuggestedQuotes.isOwned("오늘 할 일을 내일로 미루지 말자", library))
    }

    @Test
    fun aDifferentSentenceOrAnEmptyOneIsNotOwned() {
        assertFalse(SuggestedQuotes.isOwned("삶은 가까이서 보면 비극이다", library))
        assertFalse(SuggestedQuotes.isOwned("", library))
        assertFalse(SuggestedQuotes.isOwned("  “ ”  ", library))
        assertEquals(emptySet<String>(), SuggestedQuotes.keysOf(listOf(ContentItemEntity(type = ContentType.QUOTE, title = "", body = " "))))
    }
}
