package com.codex.appgoodwords.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 상세 화면 영상이 서버 첨부일 때 서버 주소와 접속 키로 여는지(2026-12-10 전에는 그 주소를 그대로 넘겨 재생되지 않음). */
class AttachmentVideoSourceTest {
    private val id = "a".repeat(64) + ".mp4"
    private val synced = "appgoodwords://attachment/$id"

    @Test
    fun aSyncedVideoOpensFromTheServerWithTheKey() {
        val source = attachmentVideoSource(synced, "https://example.test/", " synthetic-key ")

        assertEquals(VideoSource("https://example.test/api/attachments/$id", mapOf("X-API-Key" to "synthetic-key")), source)
    }

    @Test
    fun withoutAKeyNoHeaderIsSent() {
        assertEquals(emptyMap<String, String>(), attachmentVideoSource(synced, "https://example.test", "")?.headers)
    }

    @Test
    fun aSyncedVideoWithoutAServerHasNowhereToOpen() {
        assertNull(attachmentVideoSource(synced, "", "synthetic-key"))
    }

    @Test
    fun localAndOtherVideosOpenAsTheyAre() {
        val local = "content://media/external/video/media/7"
        assertEquals(VideoSource(local), attachmentVideoSource(local, "https://example.test", "synthetic-key"))
        assertEquals(VideoSource(local), attachmentVideoSource(local, "", ""))
    }
}
