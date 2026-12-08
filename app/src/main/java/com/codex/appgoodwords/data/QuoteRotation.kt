package com.codex.appgoodwords.data

/**
 * 글귀가 홈·위젯·알림에 얼마나 자주 돌아오는지(사용자가 정함, 2026-12-09).
 *
 * 돌아오는 차례는 "오래 안 본 것부터"입니다([ContentItemDao.pickLeastRecentlySurfaced]). 여기 값은 그 "오래"를 몇 배로
 * 볼지입니다 — 더 자주는 안 본 시간을 두 배로 쳐서 대략 두 배 자주, 덜 자주는 절반으로 쳐서 대략 절반만 돌아옵니다.
 * 그만 보기는 돌아오는 차례에서 빠질 뿐 보관함·검색·읽음 기록에는 그대로 있고, 언제든 되돌릴 수 있습니다.
 *
 * 동기화합니다(`rotation` 칸, 형식 31) — 휴대폰을 바꾸거나 서버에서 가져와도 고른 것이 남습니다.
 */
enum class QuoteRotation(val label: String, val weight: Int) {
    NORMAL("보통", 2),
    MORE("더 자주", 4),
    LESS("덜 자주", 1),
    OFF("그만 보기", 0);

    companion object {
        /** 모르는 값·빈 값은 보통입니다. 새 판이 값을 더해도 옛 판이 글귀를 버리지 않습니다. */
        fun fromCode(code: String?): QuoteRotation = entries.firstOrNull { it.name == code } ?: NORMAL
    }
}
