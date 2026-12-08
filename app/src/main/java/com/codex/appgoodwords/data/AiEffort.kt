package com.codex.appgoodwords.data

/**
 * 생각 깊이(effort). 설정 → AI에서 하나를 고르면 AI에게 묻는 모든 일(돌아보기·오늘의 한마디·AI에게 말하기·공유 분류 등)에
 * 쓰입니다. 공급자를 바꿔도 그대로입니다(사용자가 정함, 2026-12-09).
 *
 * OpenAI·Claude API·Claude CLI·Codex CLI가 모두 low·medium·high·xhigh·max 다섯 단계를 받습니다(2026-12-09 확인 —
 * `claude --help`의 `--effort`, Codex 모델 목록의 `supported_reasoning_levels`, Claude API의 `output_config.effort`).
 * [DEFAULT]는 아무것도 보내지 않아 공급자 기본을 따릅니다 — 1.34.0까지와 같습니다.
 *
 * Ollama는 단계가 없어 [MEDIUM] 이상이면 생각 모드를 켭니다(서버 `ollamaThinks`). PC 한 대에서는 몇 분이 더 걸립니다.
 */
enum class AiEffort(val label: String, val wire: String?) {
    DEFAULT("기본", null),
    LOW("낮게", "low"),
    MEDIUM("보통", "medium"),
    HIGH("높게", "high"),
    XHIGH("더 높게", "xhigh"),
    MAX("최대", "max");

    /** 기다리는 시간의 배수. 서버 `aiTimeoutFor`와 같아야 합니다 — 서버가 아직 기다리는데 앱이 먼저 끊으면 안 됩니다. */
    val timeoutFactor: Int
        get() = when (this) {
            MAX -> 3
            XHIGH -> 2
            else -> 1
        }

    /** Ollama가 생각 모드를 켜는지. 서버 `ollamaThinks`와 같아야 합니다. */
    val ollamaThinks: Boolean
        get() = this >= MEDIUM

    companion object {
        /** 저장된 이름. 모르는 값·빈 값은 [DEFAULT]입니다. */
        fun of(name: String?): AiEffort = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
