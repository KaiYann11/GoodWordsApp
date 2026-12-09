package com.codex.appgoodwords.data

import java.text.NumberFormat
import java.util.Locale

/**
 * 올해 돌아보기의 *AI에게 한 해 편지 받기*(2026-12-10 — 설정의 스위치, 기본 꺼짐).
 *
 * **나가는 것은 화면의 숫자와 이름뿐입니다** — 해, 횟수·날수, 가장 많던 루틴·책·좋아하는 것의 이름, 가장 많이 읽은 글귀의
 * 제목(없으면 앞부분 40자). 일기·행복한 순간의 글과 날짜는 보내지 않습니다. 답은 저장하지 않습니다.
 */
object YearReviewPrompt {
    /** 받은 글이 이보다 길면 자릅니다. */
    const val MAX_ANSWER_LENGTH = 900

    fun systemPrompt(): String = """
        당신은 사용자가 한 해 동안 스스로 남긴 기록을 함께 돌아보는 다정한 코치입니다.
        사용자의 한 해가 숫자로 주어집니다. 그 숫자를 보고 사용자에게 짧은 편지를 써 주세요.
        - 한국어 존댓말로, 5~7문장의 편지 한 편. 목록·제목·마크다운은 쓰지 마세요.
        - 받은 숫자와 이름만 쓰세요. 없는 사건·사람·감정을 지어내지 마세요.
        - 숫자가 적거나 비어 있는 갈래는 탓하지 말고 넘어가세요. 평가하거나 다그치지 마세요.
        - 기록에서 보이는 것 두세 가지를 짚어 알아주고, 마지막에 다음 해에 해 볼 만한 가벼운 것 하나를 권하세요.
    """.trimIndent()

    fun userPrompt(summary: YearReviewSummary): String = buildString {
        val n = NumberFormat.getIntegerInstance(Locale.KOREA)
        appendLine("${summary.year}년의 기록입니다. 무엇이든 남긴 날: ${summary.activeDays}일")
        if (summary.quoteReads > 0) {
            append("글귀: 읽음 ${summary.quoteReads}번, 글귀 ${summary.quotesRead}개")
            summary.topQuote?.let { append(", 가장 많이 읽은 글귀 '${it.label}' ${it.count}번") }
            appendLine()
        }
        if (summary.routineChecks > 0) {
            append("루틴: 실천 ${summary.routineChecks}번, 실천한 날 ${summary.routineDays}일")
            summary.topRoutine?.let { append(", 가장 많이 한 루틴 '${it.label}' ${it.count}번") }
            summary.longestRoutine?.let { append(", 가장 길게 이어 간 루틴 '${it.label}' ${it.count}일") }
            appendLine()
        }
        if (summary.booksFinished.isNotEmpty() || summary.readingDays > 0) {
            append("책: 다 읽은 책 ${summary.booksFinished.size}권")
            if (summary.booksFinished.isNotEmpty()) append("(" + summary.booksFinished.take(BOOKS_SENT).joinToString(", ") + ")")
            appendLine(", 책을 읽은 날 ${summary.readingDays}일")
        }
        if (summary.totalSteps > 0 || summary.walkedDays > 0) {
            appendLine("걷기: 걸음 ${n.format(summary.totalSteps)}, 걸은 날 ${summary.walkedDays}일")
        }
        if (summary.moodDays > 0 || summary.diaries > 0) {
            append("기분과 일기: 기분을 남긴 날 ${summary.moodDays}일")
            summary.topMood?.let { append(", 가장 많던 기분 ${it.label} ${summary.topMoodDays}일") }
            appendLine(", 일기 ${summary.diaries}편")
        }
        if (summary.moments > 0) {
            append("행복한 순간 ${summary.moments}개")
            summary.topLike?.let { append(", 가장 자주 함께한 좋아하는 것 '${it.label}' ${it.count}일") }
            appendLine()
        }
        if (summary.todosDone > 0) appendLine("끝낸 할 일 ${summary.todosDone}개")
        append("이 한 해를 보고 편지를 써 주세요.")
    }

    /** 받은 글을 다듬습니다 — 앞뒤 빈칸을 지우고 너무 길면 자릅니다. */
    fun parse(text: String): String {
        val trimmed = text.trim().removeSurrounding("\"").trim()
        require(trimmed.isNotBlank()) { "AI가 빈 답을 보냈습니다." }
        return if (trimmed.length <= MAX_ANSWER_LENGTH) trimmed else trimmed.take(MAX_ANSWER_LENGTH).trimEnd() + "…"
    }

    private const val BOOKS_SENT = 10
}
