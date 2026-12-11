package com.codex.appgoodwords.data

/**
 * 보관함에 담기는 것의 종류.
 *
 * [IDEA]는 남의 좋은 말이 아니라 **내가 번뜩인 것**입니다. 할 일에 적어 두지 않는 이유가
 * 있습니다. 할 일은 하기로 한 것이고 아이디어는 아직 아무것도 아닌데, 섞어 두면 할 일 목록이
 * "안 한 것들"로 불어나 목록 자체를 믿을 수 없게 됩니다.
 *
 * 번뜩인 것의 핵심 성질은 **나중에 다시 만나야 한다**는 것입니다. 그 일을 하는 장치(알림·위젯·
 * 앱 켤 때 섞기·안 읽은 것부터 보여 주기)가 보관함에 다 있어서 여기에 둡니다.
 * 익어서 할 만한 것이 되면 그때 루틴이나 할 일로 옮깁니다.
 */
enum class ContentType {
    QUOTE,
    LINK,
    VIDEO,
    IDEA,
    INBOX,
    MEMO,
    NOT_TO_DO,

    /**
     * 공부 노트 — 보관함 "노트" 칸의 "공부" 알약(사용자가 정함, 2026-12-11; 예전 이름 "개념").
     *
     * 공부한 것을 적고, 거기서 떠올려 볼 핵심을 물음·답 카드([StudyCardEntity])로 뽑아 둡니다. 볼 날이 된 카드는 홈 "오늘"
     * 칸에 나옵니다. 모르는 용어 하나를 적고 AI에게 뜻을 묻던 쓰임([ConceptExplanation])도 그대로입니다. 저장된 이름(`CONCEPT`)은
     * 동기화·옛 앱과 맞추려고 그대로 둡니다.
     */
    CONCEPT,

    /**
     * 지키기로 한 인생의 기준. [NOT_TO_DO]의 반대편입니다.
     *
     * 루틴과 다릅니다. 루틴은 **오늘 밟았는지**를 세는 것이고, 원칙은 세지 않습니다.
     * 지킨 날을 세기 시작하면 원칙이 또 하나의 할 일이 되어, 못 지킨 날 목록만 쌓입니다.
     * 그래서 수행 버튼이 없습니다 — 그냥 거기 있고, 흔들릴 때 다시 읽는 것입니다.
     */
    PRINCIPLE,

    /**
     * 되고 싶은 나 — 목표 탭의 첫 칸(사용자가 정함, 2026-10-29).
     *
     * 할 일이나 메모와 다릅니다. 끝내는 것도, 적어 두고 마는 것도 아니라 **자꾸 마주치고 되새기는 것**입니다.
     * 되새긴 기록은 덧메모([ContentMemoEntity])로 쌓이고, 이 모습을 위해 하는 루틴을 이어 둡니다
     * ([ContentItemEntity.linkedRoutineSyncIds]). 목표·롤모델도 같습니다.
     */
    VISION,

    /** 이루고 싶은 것. 기한이나 숫자로 재지 않습니다 — 되새긴 기록과 이어 둔 루틴의 실천으로 봅니다. */
    GOAL,

    /** 닮고 싶은 사람. 제목이 이름이고, 보관함에서 저자가 같은 글귀를 모아 보여 줍니다. */
    ROLE_MODEL,

    /**
     * 행복했던 순간 — 보관함 "행복" 칸의 첫 알약(사용자가 정함, 2026-11-12).
     *
     * 글(무엇이 행복했나)은 [ContentItemEntity.body]에, 날짜는 [ContentItemEntity.createdAt]에 둡니다 — 지난날의 순간은
     * 그날로 적습니다. 그 순간에 있던 [LIKE]는 잇기 표([RecordLinkEntity])로 이어 둡니다.
     */
    HAPPY_MOMENT,

    /**
     * 내가 좋아하는 것 — 이름([ContentItemEntity.title])·갈래([ContentItemEntity.category])·왜 좋은지·사진.
     * 어느 순간에 있었는지는 이어 둔 것과 다른 글에 나온 이름으로 봅니다([RecordConnections]).
     */
    LIKE;

    /** 글귀 목록과 알림에서 다시 보여 줄 종류. 미분류 글과 개인 메모는 따로 둡니다. */
    val isReadingContent: Boolean
        get() = this in readingTypes

    /** 읽음·알림·위젯·AI 추천 원문에서 빼는 종류. 남의 좋은 말이 아니라 내가 적어 둔 것입니다. */
    val isPersonalRecord: Boolean
        get() = this in personalTypes

    /** 목표 탭에 모이는 종류(이상향·목표·롤모델). */
    val isGoal: Boolean
        get() = this in goalTypes

    /** 보관함 "행복" 칸에 모이는 종류(행복한 순간·좋아하는 것). */
    val isHappy: Boolean
        get() = this in happyTypes

    /** 화면에 보이는 이름. 상세·카드·이어진 기록이 같은 이름을 씁니다. */
    val label: String
        get() = when (this) {
            QUOTE -> "글귀"
            LINK -> "링크"
            VIDEO -> "영상"
            IDEA -> "아이디어"
            INBOX -> "임시저장소"
            MEMO -> "메모"
            NOT_TO_DO -> "금지"
            CONCEPT -> "공부"
            PRINCIPLE -> "원칙"
            VISION -> "이상향"
            GOAL -> "목표"
            ROLE_MODEL -> "롤모델"
            HAPPY_MOMENT -> "행복한 순간"
            LIKE -> "좋아하는 것"
        }

    companion object {
        val readingTypes = listOf(QUOTE, LINK, VIDEO)

        /**
         * 읽음으로 세지 않는 종류.
         *
         * 한곳에 모아 둡니다. 예전에는 이 목록이 여러 군데에 따로 적혀 있어서, 종류를 늘릴 때
         * 한 곳만 빠뜨리면 그 종류가 "오늘의 글귀"라며 알림에 뜨거나 읽음 횟수로 세어졌습니다.
         */
        val personalTypes = listOf(INBOX, MEMO, NOT_TO_DO, CONCEPT, PRINCIPLE, VISION, GOAL, ROLE_MODEL, HAPPY_MOMENT, LIKE)

        /** 목표 탭의 칸. 적어 둔 차례가 칸의 차례입니다. */
        val goalTypes = listOf(VISION, GOAL, ROLE_MODEL)

        /** 보관함 "행복" 칸의 알약. 적어 둔 차례가 알약의 차례입니다. */
        val happyTypes = listOf(HAPPY_MOMENT, LIKE)
    }
}
