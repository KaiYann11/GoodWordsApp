package com.codex.appgoodwords.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 보안 점검(2026-12-16, 사용자가 정함): 원문 주소는 http·https만 엽니다. */
class SourceLinksTest {
    @Test
    fun httpAndHttpsOpenEvenWithKoreanOrSpaces() {
        assertEquals("https://example.com/a?b=1", SourceLinks.openableUrl("https://example.com/a?b=1"))
        assertEquals("http://example.com", SourceLinks.openableUrl("  http://example.com \n"))
        assertEquals("HTTPS://Example.com/x", SourceLinks.openableUrl("HTTPS://Example.com/x"))
        // java.net.URI라면 틀렸다고 할 주소도 지금까지처럼 엽니다.
        assertEquals("https://ko.wikipedia.org/wiki/글귀 모음", SourceLinks.openableUrl("https://ko.wikipedia.org/wiki/글귀 모음"))
        assertEquals("https://youtu.be/abc", SourceLinks.openableUrl("https://youtu.be/abc"))
    }

    @Test
    fun otherSchemesAndBrokenAddressesDoNotOpen() {
        listOf(
            "",
            "   ",
            "javascript:alert(1)",
            "intent://scan/#Intent;scheme=zxing;package=com.example;end",
            "market://details?id=com.example",
            "file:///sdcard/secret.txt",
            "content://com.example.provider/x",
            "data:text/html,<script>alert(1)</script>",
            "https://",
            "https:///path",
            "//example.com",
            "example.com",
            "그냥 글자",
        ).forEach { assertNull(it, SourceLinks.openableUrl(it)) }
    }
}
