package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoQuotesTest {
    private fun w(text: String, hl: Boolean = false, block: Boolean = false) = PhotoQuotes.Word(text, hl, blockEnd = block)

    @Test fun sentencesRunAcrossLinesAndSplitAtTheEnd() {
        val words = listOf(w("습관은"), w("복리로"), w("쌓인다."), w("작은"), w("변화가"), w("큰"), w("결과를"), w("만든다.", block = true))
        assertEquals(listOf("습관은 복리로 쌓인다.", "작은 변화가 큰 결과를 만든다."), PhotoQuotes.sentences(words))
    }

    @Test fun closingQuotesStayWithTheSentence() {
        assertEquals(listOf("“오늘을 살아라.”", "그는 웃었다."), PhotoQuotes.sentences(listOf(w("“오늘을"), w("살아라.”"), w("그는"), w("웃었다."))))
    }

    @Test fun pageNumbersAndTinyBitsAreDropped() {
        assertEquals(listOf("본문 한 줄입니다."), PhotoQuotes.sentences(listOf(w("123", block = true), w("본문"), w("한"), w("줄입니다."), w("- 45 -", block = true))))
    }

    @Test fun aBlockEndClosesAnUnfinishedSentence() {
        assertEquals(listOf("제1장 시작", "본문입니다."), PhotoQuotes.sentences(listOf(w("제1장"), w("시작", block = true), w("본문입니다."))))
    }

    @Test fun highlightsAreTheMarkedRunsAcrossLines() {
        val words = listOf(w("평범한"), w("문장."), w("밑줄"), w("친", true), w("문장은", true), w("여기까지", true), w("다음", false), w("또", true), w("하나의", true), w("표시"))
        assertEquals(listOf("친 문장은 여기까지", "또 하나의"), PhotoQuotes.highlights(words))
        assertTrue(PhotoQuotes.hasHighlights(words))
    }

    @Test fun noHighlightsMeansNone() {
        assertFalse(PhotoQuotes.hasHighlights(listOf(w("그냥"), w("글입니다."))))
    }

    @Test fun aHyphenatedEnglishWordIsJoined() {
        assertEquals(listOf("A good habit is strong."), PhotoQuotes.sentences(listOf(w("A"), w("good"), w("ha-"), w("bit"), w("is"), w("strong."))))
    }

    @Test fun highlighterColours() {
        assertTrue(HighlightColors.isHighlighter(0xFFFFF176.toInt()))   // 노랑
        assertTrue(HighlightColors.isHighlighter(0xFFB9F6CA.toInt()))   // 연두
        assertTrue(HighlightColors.isHighlighter(0xFFFF99CC.toInt()))   // 분홍
        assertFalse(HighlightColors.isHighlighter(0xFFFFFFFF.toInt()))  // 흰 종이
        assertFalse(HighlightColors.isHighlighter(0xFFF5EEDC.toInt()))  // 누런 종이
        assertFalse(HighlightColors.isHighlighter(0xFF222222.toInt()))  // 글자
    }

    @Test fun aWordIsHighlightedWhenMostOfItsPaperIsMarked() {
        val ink = 0xFF111111.toInt(); val yellow = 0xFFFFF176.toInt(); val paper = 0xFFFAFAF5.toInt()
        assertTrue(HighlightColors.isHighlighted(IntArray(30) { ink } + IntArray(60) { yellow } + IntArray(10) { paper }))
        assertFalse(HighlightColors.isHighlighted(IntArray(30) { ink } + IntArray(10) { yellow } + IntArray(60) { paper }))
        assertFalse(HighlightColors.isHighlighted(IntArray(10) { ink }))
    }
}
