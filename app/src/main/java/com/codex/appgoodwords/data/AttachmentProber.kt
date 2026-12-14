package com.codex.appgoodwords.data

import android.content.Context
import android.net.Uri
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 설정 → 사진 점검이 첨부를 하나씩 열어 봅니다([AttachmentCheck]). 파일을 받지는 않습니다 — 기기 파일은 열어 보고 닫고,
 * 서버 첨부는 `HEAD`로 있는지만 묻습니다.
 */
class AttachmentProber(private val context: Context) {
    suspend fun check(shots: List<AttachmentShot>, settings: ServerSyncSettings): AttachmentCheckResult = withContext(Dispatchers.IO) {
        val hasServer = runCatching { ServerUrlPolicy.normalize(settings.serverUrl) }.isSuccess
        AttachmentCheck.run(
            shots = shots,
            hasServer = hasServer,
            openLocal = { uri -> openLocal(uri) },
            askServer = { uri -> head(settings, uri) }
        )
    }

    private fun openLocal(uri: String): Throwable? = runCatching {
        context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { } ?: throw FileNotFoundException("열리지 않습니다.")
    }.exceptionOrNull()

    private fun head(settings: ServerSyncSettings, uri: String): Int {
        val url = requireNotNull(AttachmentUris.toHttpUrl(settings.serverUrl, uri)) { "서버 첨부 주소가 아닙니다." }
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            if (settings.apiKey.isNotBlank()) setRequestProperty("X-API-Key", settings.apiKey.trim())
        }
        return try {
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 8_000
    }
}
