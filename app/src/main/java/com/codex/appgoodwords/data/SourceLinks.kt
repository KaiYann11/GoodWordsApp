package com.codex.appgoodwords.data

/**
 * 기록의 원문 주소 가운데 앱이 열어 줄 것.
 *
 * http·https 주소만 엽니다(보안 점검, 2026-12-16, 사용자가 정함). 원문 주소는 다른 앱에서 공유로 들어오거나 다른 기기에서
 * 동기화로 들어오므로, 아무 꼴이나 열면 `market:`·`intent:`·`file:` 같은 주소로 엉뚱한 앱이나 파일을 열게 됩니다.
 * 열지 않는 주소는 화면에 글자로만 보입니다.
 *
 * `java.net.URI`로 읽지 않습니다 — 그것은 한글이나 빈칸이 든 주소를 틀렸다고 해서, 지금까지 열리던 https 링크가 막힙니다.
 */
object SourceLinks {
    private val openable = Regex("^https?://[^/?#\\s]+", RegexOption.IGNORE_CASE)

    /** 열어 줄 주소면 앞뒤 빈칸을 뺀 주소를, 아니면 null을 돌려줍니다. */
    fun openableUrl(url: String): String? {
        val trimmed = url.trim()
        return trimmed.takeIf { openable.containsMatchIn(it) }
    }
}
