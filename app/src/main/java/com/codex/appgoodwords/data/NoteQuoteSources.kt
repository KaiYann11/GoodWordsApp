package com.codex.appgoodwords.data

/**
 * 고른 문장을 새 글귀로 담을 수 있는 노트(상세의 "글귀로" 단추).
 *
 * 메모에서 시작했고(2026-12-14, 1.39.1) 같은 날 아이디어와 공부 노트로 넓혔습니다(사용자가 정함). 셋 다 내가 적은 글이라
 * 그 안의 한 문장을 글귀로 다시 만나고 싶을 때가 있습니다. 글귀·책·목표처럼 따로 쓰임이 있는 것에는 두지 않습니다.
 */
object NoteQuoteSources {
    val types: Set<ContentType> = setOf(ContentType.MEMO, ContentType.IDEA, ContentType.CONCEPT)

    fun accepts(type: ContentType): Boolean = type in types

    /** 스낵바와 거절 말에 쓰는 이름. 받지 않는 종류는 빈 글자입니다. */
    fun nameOf(type: ContentType): String = when (type) {
        ContentType.MEMO -> "메모"
        ContentType.IDEA -> "아이디어"
        ContentType.CONCEPT -> "공부 노트"
        else -> ""
    }

    /** 담은 뒤 띄우는 말. 어디와 이어졌는지 알려 줍니다. */
    fun savedMessage(type: ContentType): String = "글귀로 담았습니다. 이 ${nameOf(type).ifBlank { "기록" }}와 이어져 있습니다."

    const val REJECTED = "메모·아이디어·공부 노트에서만 글귀를 뽑습니다."
}
