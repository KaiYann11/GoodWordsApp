package com.codex.appgoodwords.data

import java.time.LocalDate
import java.time.LocalTime

/**
 * AI 성장 피드백 설정.
 *
 * 열쇠는 이 기기에만 둡니다. 동기화 스냅샷과 백업 파일에는 넣지 않습니다.
 * 한 번 나가면 되돌릴 수 없고, 서버 DB나 백업 파일을 남에게 보여 줄 일이 생기기 때문입니다.
 */
data class AiFeedbackSettings(
    /** [AiProvider]의 이름. 모르는 값이 들어와도 버리지 않고 OpenAI로 읽습니다. */
    val provider: String = AiProvider.OPENAI.name,
    /** OpenAI 열쇠. 서버를 거쳐 부를 때는 비어 있어도 됩니다. */
    val openAiKey: String = "",
    /** Claude 열쇠. 공급자를 바꿔 볼 때 앞서 넣어 둔 열쇠가 지워지지 않게 따로 둡니다. */
    val anthropicKey: String = "",
    /**
     * 고른 모델: 빈 값(공급자 기본), `latest:<계열>`(그 계열의 최신), 또는 모델 이름 그대로([AiModels]).
     * [modelChoice]로 읽고, 보낼 이름은 [requestModel]이 정합니다.
     */
    val model: String = "",
    /** 생각 깊이 [AiEffort]의 이름. 빈 값·모르는 값은 기본(공급자에 맡김)입니다. 이 기기에만 둡니다. */
    val effort: String = "",
    /** [ReportPeriod]의 이름, 또는 꺼짐을 뜻하는 빈 문자열. */
    val schedule: String = "",
    /** 주기가 돌아온 날 이 시각에 만듭니다. */
    val hour: Int = DEFAULT_HOUR,
    val minute: Int = 0,
    /**
     * 일기 본문까지 보낼지.
     *
     * 기본은 꺼짐입니다. 일기는 앱에서 가장 사적인 기록이라, 켜는 것은 사용자가 직접 정해야 합니다.
     */
    val includeDiaryBody: Boolean = false,
    /**
     * 이상향·목표·롤모델을 함께 보낼지([GrowthPrompt.directionLines]).
     *
     * 기본은 꺼짐입니다(사용자가 정함, 2026-10-29). 되고 싶은 모습은 일기만큼 사적인 글이라, 내보낼지는 사용자가
     * 정합니다. 켜면 한마디와 돌아보기가 오늘 한 것을 그 방향과 이어 봅니다.
     */
    val includeGoals: Boolean = false,
    /**
     * 기분 지도에서 AI에게 물어볼 수 있게 할지([MoodMapPrompt]).
     *
     * 기본은 꺼짐입니다(사용자가 고름, 2026-12-09). 켜야 지도에 *AI에게 물어보기*가 보이고, 누를 때만 묻습니다.
     */
    val moodMapAi: Boolean = false,
    /**
     * 올해 돌아보기에서 AI에게 한 해 편지를 받을 수 있게 할지([YearReviewPrompt]). 기본은 꺼짐입니다(2026-12-10 — 기분 지도와 같은 길).
     */
    val yearReviewAi: Boolean = false,
    /** 마지막으로 피드백을 만든 시각. 주기가 돌아왔는지 볼 때 씁니다. */
    val lastRunAt: Long = 0L,
    /** 마지막 실패 사유. 배경에서 돌다 실패하면 화면에 뜨지 않아 따로 남깁니다. */
    val lastError: String = "",
    /**
     * 오래 돌아보지 않았을 때 알릴지.
     *
     * 주기 자동 실행([schedule])과 별개입니다. 자동 실행은 값이 드는 요청을 저절로 보내는 것이고,
     * 이쪽은 "직접 한번 돌아보라"고 알리기만 합니다. 자동을 꺼 둔 사람에게 더 필요합니다.
     */
    val nudgeEnabled: Boolean = true,
    /** 마지막으로 알린 시각. 뜸해진 뒤 매일 알리면 잔소리가 되므로 이만큼 쉽니다. */
    val lastNudgedAt: Long = 0L,
    /**
     * 오늘 하루를 보고 한마디를 받을지([DailyCoachCoordinator]).
     *
     * **기본은 꺼짐입니다.** 하루에 여러 번 물을 수 있는 길이라, 켜는 것은 사용자가 정해야
     * 합니다. 돌아보기 주기([schedule])와 따로 둡니다 — 한 달에 한 번 돌아보면서도
     * 오늘은 곁에 두고 싶을 수 있고, 그 반대도 마찬가지입니다.
     */
    val coachEnabled: Boolean = false,
    /**
     * 하루에 **저절로** 물을 횟수. 0이면 저절로는 묻지 않습니다.
     *
     * 사용자가 직접 "다시 받기"를 누르는 것은 여기 세지 않습니다 — 자기가 눌러 자기 몫을
     * 쓰는 것이라 앱이 말릴 일이 아닙니다. 0으로 두면 **가벼운 알림만** 받는 셈이 됩니다.
     */
    val coachAskLimit: Int = DEFAULT_ASK_LIMIT,
    /**
     * 저절로 다시 묻는 주기(분). 10분부터 하루까지 고릅니다([gapMinutes]).
     *
     * **주기가 돌아오면 오늘 기록이 그대로여도 다시 묻습니다** — 사용자가 정한 것입니다(2026-10-19).
     * 그래서 이 주기와 하루 횟수([coachAskLimit])가 값이 드는 정도를 정합니다.
     */
    val coachGapMinutes: Int = DEFAULT_GAP_MINUTES,
    /**
     * 아직 안 밟은 루틴을 한 줄로 알려 줄지([RoutineNudge]).
     *
     * **기본은 켜짐입니다.** AI를 부르지 않고 기기에서 세는 것이라 값이 들지 않고,
     * 연결이 없어도 뜹니다. 끄면 오늘의 한마디 카드에는 AI가 써 준 것만 남습니다.
     */
    val coachNudgeEnabled: Boolean = true,
    /**
     * 앱을 닫아 두어도 주기마다 받아 알림으로 알릴지([com.codex.appgoodwords.work.DailyCoachWorker]).
     *
     * 오늘의 한마디를 켠 사람이 앱을 열지 않으면 한마디가 쌓이지도, 눈에 띄지도 않았습니다. 사용자가 정해
     * 켜 두었습니다(2026-10-19). **설정에 스위치로 보입니다** — 값이 드는 일이 몰래 돌면 안 됩니다.
     */
    val coachBackground: Boolean = true
) {
    val activeProvider: AiProvider
        get() = AiProvider.of(provider)

    val activeEffort: AiEffort
        get() = AiEffort.of(effort)

    /** 지금 고른 공급자의 열쇠. 서버가 대신 묻는 공급자(CLI·Ollama)에는 열쇠가 없습니다. */
    val activeKey: String
        get() = when (activeProvider) {
            AiProvider.OPENAI -> openAiKey
            AiProvider.ANTHROPIC -> anthropicKey
            AiProvider.CLAUDE_CLI, AiProvider.CODEX_CLI, AiProvider.OLLAMA -> ""
        }

    /**
     * 지금 고른 것. 빈 값이면 공급자 기본입니다 — 열쇠로 부르는 곳은 기본 계열의 최신(`latest:opus`), CLI·Ollama는 빈 값
     * 그대로(서버 쪽 기본)입니다.
     */
    val modelChoice: String
        get() = model.trim().ifBlank { activeProvider.defaultFamily?.let(AiModels::latest).orEmpty() }

    /**
     * 실제로 보낼 모델 이름.
     *
     * 계열을 골랐으면 [models](받아 둔 목록)에서 그 계열의 가장 새 것을 고릅니다. 받아 둔 목록에 그 계열이 없으면 앱에 든
     * 목록에서, 거기에도 없으면 공급자 기본 계열에서 고릅니다 — 고른 계열이 사라졌다고 돌아보기·한마디가 멈추지 않게
     * (예전 판의 "목록에서 빠지면 기본으로"와 같은 뜻). Claude CLI는 계열 이름(별칭)을 그대로 넘기고 CLI가 가장 새 것을
     * 고릅니다. 빈 값은 CLI·Ollama에서 "서버 쪽 기본"이라 그대로 갑니다.
     */
    fun requestModel(models: List<AiModelInfo>): String {
        val provider = activeProvider
        val choice = modelChoice
        val family = AiModels.familyOfChoice(choice) ?: return choice
        if (provider.familyAliases) return family
        fun newest(of: String) = AiModels.newestIn(of, models) ?: AiModels.newestIn(of, provider.builtInModels)
        return (newest(family) ?: provider.defaultFamily?.let(::newest))?.id.orEmpty()
    }

    /**
     * 돌아보기·한마디에 적어 둘 "누가 썼는지".
     *
     * 답한 쪽이 알려 준 이름([answered] — 서버·API가 답과 함께 보냅니다)이 먼저입니다. "Sonnet 최신"이나 CLI 기본으로
     * 물으면 보낸 이름에는 세대가 없습니다. 아무것도 모르면 공급자 이름을 적습니다.
     */
    fun reportModel(answered: String, requested: String): String =
        answered.trim().ifBlank { requested.trim() }.ifBlank { activeProvider.label }

    /** 모델만 바꿉니다. 빈 값은 공급자 기본입니다. */
    fun withModel(choice: String): AiFeedbackSettings = copy(model = choice.trim())

    /** 서버가 있어야만 부를 수 있는지. CLI와 Ollama는 서버 PC에 있고 이 기기에는 없습니다. */
    val requiresServer: Boolean
        get() = activeProvider.serverOnly

    val scheduledPeriod: ReportPeriod?
        get() = ReportPeriod.entries.firstOrNull { it.name == schedule && it != ReportPeriod.MANUAL }

    val isScheduled: Boolean
        get() = scheduledPeriod != null

    val runTime: LocalTime
        get() = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    /**
     * 서버를 거치지 않고 이 기기가 바로 부를 수 있는지.
     *
     * 서버 주소가 있으면 서버를 먼저 씁니다. 열쇠가 한 곳에만 있으면 기기를 새로 붙일 때마다
     * 다시 넣지 않아도 되기 때문입니다. CLI·Ollama는 이 기기에서 부를 길이 없습니다.
     */
    val canCallDirectly: Boolean
        get() = !requiresServer && activeKey.isNotBlank()

    /**
     * 지금 설정으로 AI에 닿을 수 있는지.
     *
     * [AiFeedbackClient.ask]가 길을 고르는 규칙과 같아야 합니다. 어긋나면 "받을 수 있다"고
     * 해 놓고 부를 때마다 실패하거나, 부를 수 있는데도 조용히 아무것도 하지 않습니다.
     */
    fun canAsk(hasServer: Boolean): Boolean =
        if (requiresServer) hasServer else hasServer || canCallDirectly

    /** 저장된 값이 어떻든 셈에 쓸 수 있는 횟수. 옛 설정이나 손으로 고친 값이 들어와도 섭니다. */
    val askLimit: Int
        get() = coachAskLimit.coerceIn(0, MAX_ASK_LIMIT)

    /**
     * 저절로 다시 묻는 주기.
     *
     * **바닥과 천장을 둡니다.** 바닥이 없으면 주기마다 묻는 길이 그대로 요금이 되고, 하루보다 길면
     * 날마다 비우는 한마디가 영영 오지 않습니다.
     */
    val gapMinutes: Long
        get() = coachGapMinutes.coerceIn(MIN_GAP_MINUTES, MAX_GAP_MINUTES).toLong()

    /**
     * 앱을 닫아 두어도 도는지. 한마디를 켜야 하고, 배경 스위치도 켜져 있어야 합니다.
     * 하루 횟수를 "안 함"으로 두었으면 저절로 묻지 않으므로 깨울 일도 없습니다.
     */
    val coachRunsInBackground: Boolean
        get() = coachEnabled && coachBackground && askLimit > 0

    /** 저절로 묻는 길을 아예 닫아 두었는지. 눌러서 받는 길은 그대로 있습니다. */
    val asksOnlyWhenAsked: Boolean
        get() = askLimit == 0

    /** 오늘 만들 차례인지. [lastRunAt]이 오늘 안이면 다시 만들지 않습니다. */
    fun isDue(now: Long, today: LocalDate, zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean {
        val period = scheduledPeriod ?: return false
        if (lastRunAt <= 0L) return true
        val last = java.time.Instant.ofEpochMilli(lastRunAt).atZone(zoneId).toLocalDate()
        return last.plusDays(period.days.toLong()) <= today
    }

    /**
     * 열쇠는 그대로 두고 공급자만 바꿉니다. 다른 공급자로 옮기면 모델은 그 공급자의 기본으로 돌아갑니다 — 앞서 고른 것은
     * 다른 곳의 이름입니다. **이미 고른 공급자를 다시 고르면 고른 모델을 그대로 둡니다**(2026-12-10, 칩을 한 번 더 눌렀다고
     * *Sonnet 최신*이 *CLI 기본*으로 풀리던 것).
     */
    fun withProvider(provider: AiProvider): AiFeedbackSettings =
        if (provider == activeProvider) copy(provider = provider.name) else copy(provider = provider.name, model = "")

    /** 지금 고른 공급자의 열쇠 자리에만 넣습니다. 서버가 대신 묻는 공급자에는 넣을 자리가 없어 그대로 둡니다. */
    fun withKey(key: String): AiFeedbackSettings = when (activeProvider) {
        AiProvider.OPENAI -> copy(openAiKey = key.trim())
        AiProvider.ANTHROPIC -> copy(anthropicKey = key.trim())
        AiProvider.CLAUDE_CLI, AiProvider.CODEX_CLI, AiProvider.OLLAMA -> this
    }

    companion object {
        const val DEFAULT_HOUR = 21

        /**
         * 하루에 저절로 묻는 횟수의 기본값.
         *
         * 아침·낮·오후·저녁·밤이면 하루를 따라가기에 넉넉합니다.
         */
        const val DEFAULT_ASK_LIMIT = 5

        /** 더 크게 고를 수 없게 하는 천장. 없으면 설정 한 번으로 하루 요금이 끝없이 커집니다. */
        const val MAX_ASK_LIMIT = 20

        const val DEFAULT_GAP_MINUTES = 90

        /** 아무리 짧게 잡아도 이만큼은 비웁니다. 사용자가 정한 바닥입니다(10분). */
        const val MIN_GAP_MINUTES = 10

        /** 아무리 길게 잡아도 하루에 한 번은 묻습니다. 한마디는 자정이면 비우는 것이라 그보다 길면 의미가 없습니다. */
        const val MAX_GAP_MINUTES = 1440

        /** 설정 화면에서 고를 수 있는 것들. 0은 "저절로는 묻지 않음"입니다. */
        val ASK_LIMIT_CHOICES = listOf(0, 1, 3, 5, 10)

        val GAP_MINUTE_CHOICES = listOf(10, 30, 60, 90, 180, 360, 720, 1440)
    }
}
