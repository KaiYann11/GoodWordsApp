package com.codex.appgoodwords.data

/**
 * 책 사진에서 읽은 글자를 글귀 후보로 나눕니다(사용자가 정함, 2026-12-01).
 *
 * "독서 진도기록/독후감 기록시 사진 입력하면 글귀 자동 추출해서 사용자 승인 받고 입력" + "형광펜으로 밑줄 그은게 있다면 그것만".
 * 글자는 휴대폰 안에서 읽고([PhotoTextReader], ML Kit) 사진은 남기지 않습니다. 여기는 읽은 단어들을 문장으로 묶는 순수 함수라
 * 기기 없이 검증할 수 있습니다.
 *
 * - [sentences]: 사진 속 모든 글을 문장으로. 줄이 바뀌어도 문장이 이어지면 붙입니다(책은 한 문장이 여러 줄에 걸칩니다).
 * - [highlights]: 형광펜 친 단어가 이어진 덩어리마다 하나. 줄이 바뀌어도 이어 칠했으면 한 덩어리입니다.
 */
object PhotoQuotes {
    /** 사진에서 읽은 단어 하나. [highlighted]는 그 단어 아래 종이가 형광펜 색인지([HighlightColors]). */
    data class Word(val text: String, val highlighted: Boolean, val lineEnd: Boolean = false, val blockEnd: Boolean = false)

    /** 이보다 짧은 덩어리는 후보로 내지 않습니다. 쪽 번호·머리글·한두 글자 잡티입니다. */
    const val MIN_LENGTH = 4

    private val sentenceEnd = Regex("""[.!?。…]["'”’」』)]*$""")

    fun hasHighlights(words: List<Word>): Boolean = highlights(words).isNotEmpty()

    fun sentences(words: List<Word>): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            clean(current.toString())?.let(out::add)
            current.clear()
        }
        for (word in words) {
            current.append(join(current, word.text))
            if (sentenceEnd.containsMatchIn(word.text) || word.blockEnd) flush()
        }
        flush()
        return out
    }

    fun highlights(words: List<Word>): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            clean(current.toString())?.let(out::add)
            current.clear()
        }
        for (word in words) {
            if (word.highlighted) current.append(join(current, word.text)) else flush()
            if (word.blockEnd) flush()
        }
        flush()
        return out
    }

    /**
     * 앞 글에 이어 붙일 꼴. 줄 끝에서 하이픈으로 끊긴 영어 단어는 하이픈을 떼고 붙입니다.
     */
    private fun join(current: StringBuilder, text: String): String {
        if (current.isEmpty()) return text
        if (current.endsWith("-") && current.length > 1 && current[current.length - 2].isLetter() && text.firstOrNull()?.isLowerCase() == true) {
            current.setLength(current.length - 1)
            return text
        }
        return " $text"
    }

    private fun clean(text: String): String? {
        val t = text.replace(Regex("""\s+"""), " ").trim()
        if (t.length < MIN_LENGTH) return null
        // 쪽 번호만 있는 줄(“123”, “- 45 -”)은 글귀가 아닙니다.
        if (t.none { it.isLetter() }) return null
        return t
    }
}

/**
 * 형광펜 색 판별. 종이는 희거나 누르스름하고(채도 낮음), 글자는 어둡습니다(명도 낮음). 형광펜은 밝고 채도가 높습니다.
 * 단어 상자 안의 점들 가운데 글자가 아닌 점의 몫으로 봅니다.
 */
object HighlightColors {
    /** 글자가 아닌 점 가운데 형광펜 색이 이만큼 넘으면 형광펜 친 단어입니다. */
    const val MIN_SHARE = 0.35f

    fun isHighlighter(argb: Int): Boolean {
        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        if (max < 0.55f) return false
        val saturation = if (max == 0f) 0f else (max - min) / max
        return saturation >= 0.20f  // 연한 연두 형광펜도 0.25쯤, 누런 종이는 0.10쯤
    }

    private fun isInk(argb: Int): Boolean {
        val r = argb shr 16 and 0xFF
        val g = argb shr 8 and 0xFF
        val b = argb and 0xFF
        return maxOf(r, g, b) < 110
    }

    fun isHighlighted(pixels: IntArray): Boolean {
        var paper = 0
        var marked = 0
        for (p in pixels) {
            if (isInk(p)) continue
            paper++
            if (isHighlighter(p)) marked++
        }
        return paper > 0 && marked.toFloat() / paper >= MIN_SHARE
    }
}
