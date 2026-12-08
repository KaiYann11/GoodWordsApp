package com.codex.appgoodwords.data

/**
 * AI가 권한 글귀가 이미 보관함에 있는지(사용자가 정함, 2026-12-09 — "이미 담음 ✓" 표시).
 *
 * 물음에 "이미 담아 둔 것은 권하지 말라"고 부탁은 하지만(`GrowthPrompt.ownedQuoteLines`) 모델이 늘 지키지는 않습니다. 그래서
 * 받은 글귀를 보관함과 견줘, 있으면 담기 단추 대신 "이미 보관함에 있음 ✓"을 적고, 담는 자리(돌아보기·한마디)에서도 한 번 더
 * 막습니다. 다시 묻지 않습니다 — 요청이 두 번 나가 값이 듭니다.
 *
 * 견줄 때 띄어쓰기·줄바꿈·대소문자·따옴표는 보지 않습니다. 모델은 같은 글귀를 띄어쓰기만 바꾸거나 따옴표를 둘러 돌려주곤
 * 합니다. 글귀가 아니라도(메모·개념 등) 보관함에 같은 글이 있으면 있는 것으로 봅니다 — 내가 적어 둔 말이 남의 좋은 말인 척
 * 추천으로 돌아오는 것도 막습니다.
 */
object SuggestedQuotes {
    private val QUOTE_MARKS = setOf('"', '\'', '“', '”', '‘', '’', '「', '」', '『', '』', '«', '»')

    /** 견주는 열쇠. 빈 글이면 빈 열쇠입니다. */
    fun key(text: String): String = text.lowercase().filterNot { it.isWhitespace() || it in QUOTE_MARKS }

    /** 보관함 기록마다의 열쇠(본문, 본문이 비었으면 제목). */
    fun keysOf(items: List<ContentItemEntity>): Set<String> =
        items.mapNotNull { item -> key(item.body.ifBlank { item.title }).takeIf(String::isNotEmpty) }.toSet()

    fun isOwned(quote: String, keys: Set<String>): Boolean {
        val wanted = key(quote)
        return wanted.isNotEmpty() && wanted in keys
    }

    fun isOwned(quote: String, items: List<ContentItemEntity>): Boolean = isOwned(quote, keysOf(items))

    /** 담는 자리에서 막을 때 보여 줄 말. */
    const val OWNED_MESSAGE = "이미 보관함에 있는 글귀입니다."
}
