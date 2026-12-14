package com.codex.appgoodwords.data

import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** 열리지 않는 첨부의 까닭과 설정 → 사진 점검(사용자가 정함, 2026-12-14). */
class AttachmentProblemTest {
    private val server = "appgoodwords://attachment/" + "a".repeat(64) + ".jpg"
    private val server2 = "appgoodwords://attachment/" + "b".repeat(64) + ".jpg"
    private val server3 = "appgoodwords://attachment/" + "c".repeat(64) + ".mp4"
    private val local = "content://com.android.providers.media.documents/document/image%3A12"
    private val local2 = "content://com.android.providers.media.documents/document/image%3A13"

    @Test
    fun aDeletedOrUnpermittedOriginalIsGone() {
        assertEquals(AttachmentProblem.ORIGINAL_GONE, AttachmentProblem.classify(local, null, FileNotFoundException("ENOENT"), hasServer = true))
        assertEquals(AttachmentProblem.ORIGINAL_GONE, AttachmentProblem.classify(local, null, SecurityException("no grant"), hasServer = false))
        // 열리긴 했는데 그림으로 못 푼 것은 원본 탓이 아닙니다.
        assertEquals(AttachmentProblem.UNREADABLE, AttachmentProblem.classify(local, null, IllegalStateException("decode"), hasServer = true))
    }

    @Test
    fun serverPhotosSayWhatWentWrong() {
        assertEquals(AttachmentProblem.NO_SERVER, AttachmentProblem.classify(server, null, null, hasServer = false))
        assertEquals(AttachmentProblem.UNREACHABLE, AttachmentProblem.classify(server, null, ConnectException("refused"), hasServer = true))
        assertEquals(AttachmentProblem.NOT_ON_SERVER, AttachmentProblem.classify(server, 404, RuntimeException("HTTP 404"), hasServer = true))
        assertEquals(AttachmentProblem.KEY_REJECTED, AttachmentProblem.classify(server, 401, null, hasServer = true))
        assertEquals(AttachmentProblem.KEY_REJECTED, AttachmentProblem.classify(server, 403, null, hasServer = true))
        assertEquals(AttachmentProblem.UNREADABLE, AttachmentProblem.classify(server, 500, null, hasServer = true))
    }

    @Test
    fun theCheckSortsEveryAttachmentByItsReason() = runBlocking {
        val shots = listOf(shot(local), shot(local2), shot(server), shot(server2), shot(local))
        val result = AttachmentCheck.run(
            shots = shots,
            hasServer = true,
            openLocal = { uri -> if (uri == local) FileNotFoundException("gone") else null },
            askServer = { uri -> if (uri == server) 200 else 404 }
        )

        // 같은 주소는 한 번만 셉니다.
        assertEquals(4, result.total)
        assertEquals(2, result.ok)
        assertEquals(
            mapOf(AttachmentProblem.ORIGINAL_GONE to listOf(local), AttachmentProblem.NOT_ON_SERVER to listOf(server2)),
            result.byProblem().mapValues { (_, list) -> list.map { it.uri } }
        )
    }

    @Test
    fun afterTheServerIsOutOfReachTheRestAreNotAsked() = runBlocking {
        val asked = mutableListOf<String>()
        val result = AttachmentCheck.run(
            shots = listOf(shot(server), shot(server2), shot(server3)),
            hasServer = true,
            openLocal = { null },
            askServer = { uri ->
                asked += uri
                throw IOException("timeout")
            }
        )

        assertEquals(listOf(server), asked)
        assertEquals(3, result.problems.count { it.second == AttachmentProblem.UNREACHABLE })
        assertEquals(2, result.skippedAfterUnreachable)
    }

    @Test
    fun withoutAServerNothingIsAsked() = runBlocking {
        val result = AttachmentCheck.run(
            shots = listOf(shot(server), shot(local)),
            hasServer = false,
            openLocal = { null },
            askServer = { error("should not ask") }
        )

        assertEquals(listOf(AttachmentProblem.NO_SERVER), result.problems.map { it.second })
    }

    private fun shot(uri: String) = AttachmentShot(uri, AttachmentKind.IMAGE, SearchKind.DIARY, 1, LocalDate.of(2026, 11, 2), "산책")
}
