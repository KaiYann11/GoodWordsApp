package com.codex.appgoodwords.data

/**
 * 기분 지도를 AI에게 물어보기(사용자가 고름, 2026-12-09 — 설정의 스위치, 기본 꺼짐).
 *
 * **나가는 것은 지도에 보이는 것뿐입니다** — 고른 기분의 이름, 그런 날과 평소의 날 수, 자주/덜 한 것의 이름과 비율,
 * 그런 날의 좋아하는 것 이름과 날 수. 날짜·일기·순간의 글은 보내지 않습니다. 답은 저장하지 않습니다.
 */
object MoodMapPrompt {
    /** 받은 글이 이보다 길면 자릅니다. 화면 한 칸에 들어갈 만큼입니다. */
    const val MAX_ANSWER_LENGTH = 700

    fun systemPrompt(): String = """
        당신은 사용자가 스스로 남긴 기록을 함께 돌아보는 다정한 코치입니다.
        사용자는 어떤 기분(또는 행복한 순간)이 있었던 날에 평소보다 무엇을 자주 했고 무엇을 덜 했는지 숫자로 보고 있습니다.
        - 한국어로, 3~5문장의 짧은 글로 답하세요. 목록·제목·마크다운은 쓰지 마세요.
        - 숫자는 함께 있었던 것일 뿐 원인이 아닙니다. "때문에" 같은 인과로 단정하지 마세요.
        - 진단하거나 고치라고 다그치지 마세요. 힘든 기분의 날이면 먼저 그날들을 알아주세요.
        - 기록에서 보이는 것 하나를 짚고, 다음에 해 볼 만한 작은 것 하나를 권하세요.
        - 받은 이름(루틴·좋아하는 것) 밖의 것을 지어내지 마세요.
    """.trimIndent()

    fun userPrompt(report: MoodMapReport): String = buildString {
        appendLine("고른 것: ${report.pick.label}${if (report.pick == MoodMapPick.Moment) "을 남긴 날" else "이 있었던 날"}")
        appendLine("그런 날: ${report.dates.size}일 / 평소(기분이나 행복한 순간을 남긴 날): ${report.baseDayCount}일")
        if (report.more.isNotEmpty()) {
            appendLine("그런 날 평소보다 자주 한 것(그날 비율 / 평소 비율):")
            report.more.forEach { appendLine("- ${it.label}: ${MoodMap.percent(it.rate)} / ${MoodMap.percent(it.baseRate)}") }
        }
        if (report.less.isNotEmpty()) {
            appendLine("그런 날 평소보다 덜 한 것(그날 비율 / 평소 비율):")
            report.less.forEach { appendLine("- ${it.label}: ${MoodMap.percent(it.rate)} / ${MoodMap.percent(it.baseRate)}") }
        }
        if (report.likes.isNotEmpty()) {
            appendLine("그런 날 행복한 순간에 있었던 좋아하는 것: " + report.likes.joinToString(", ") { "${it.name} ${it.days}일" })
        }
        if (report.more.isEmpty() && report.less.isEmpty()) appendLine("평소와 크게 다른 것은 없었습니다.")
        append("이 기록을 보고 짧게 말해 주세요.")
    }

    /** 받은 글을 다듬습니다 — 앞뒤 빈칸을 지우고 너무 길면 자릅니다. */
    fun parse(text: String): String {
        val trimmed = text.trim().removeSurrounding("\"").trim()
        require(trimmed.isNotBlank()) { "AI가 빈 답을 보냈습니다." }
        return if (trimmed.length <= MAX_ANSWER_LENGTH) trimmed else trimmed.take(MAX_ANSWER_LENGTH).trimEnd() + "…"
    }
}
