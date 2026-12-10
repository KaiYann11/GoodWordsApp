package com.codex.appgoodwords.ui.screen

import com.codex.appgoodwords.data.AttachmentUris

/** 영상 칸이 실제로 여는 주소와 함께 실을 헤더. */
internal data class VideoSource(val uri: String, val headers: Map<String, String> = emptyMap())

/**
 * 보관함 상세의 영상을 어디서 열지 정합니다(2026-12-10).
 *
 * 서버에 올라간 영상(`appgoodwords://attachment/…`)은 그 주소 그대로는 `VideoView`가 열지 못합니다. 사진
 * ([attachmentImageRequest])과 같이 서버의 `/api/attachments/…` 주소로 바꾸고 접속 키를 `X-API-Key` 헤더로 싣습니다.
 * 서버 첨부인데 서버 주소가 없으면 열 곳이 없어 null입니다. 기기의 파일(`content://`)이나 다른 주소는 그대로 엽니다.
 */
internal fun attachmentVideoSource(uri: String, serverUrl: String, apiKey: String): VideoSource? {
    if (!AttachmentUris.isServerAttachment(uri)) return VideoSource(uri)
    val target = runCatching { AttachmentUris.toHttpUrl(serverUrl, uri) }.getOrNull() ?: return null
    val headers = if (apiKey.isNotBlank()) mapOf("X-API-Key" to apiKey.trim()) else emptyMap()
    return VideoSource(target, headers)
}
