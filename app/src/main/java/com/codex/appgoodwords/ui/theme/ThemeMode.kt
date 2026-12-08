package com.codex.appgoodwords.ui.theme

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 화면을 밝게 그릴지 어둡게 그릴지(사용자가 정함, 2026-12-09). 설정 → 화면에서 고르고, 처음에는 휴대폰을 따라갑니다.
 *
 * 이 기기에만 둡니다(`SettingsStore.themeModeFlow`) — 다른 기기는 그 기기의 밝기를 따르는 편이 맞습니다.
 */
enum class ThemeMode(val label: String) {
    SYSTEM("시스템 따라가기"),
    LIGHT("밝게"),
    DARK("어둡게");

    companion object {
        /** 모르는 값이나 빈 값은 휴대폰을 따릅니다. */
        fun fromCode(code: String?): ThemeMode = entries.firstOrNull { it.name == code } ?: SYSTEM
    }
}

/**
 * 지금 고른 밝기. 앱이 켜질 때 저장된 값을 먼저 읽어 두고(`AppGoodWordsApplication`), 바뀌면 곧바로 따라갑니다.
 *
 * 모든 창(본 화면·AI 정리 시트·AI에게 말하기·권한 안내)이 같은 값을 보게 한곳에 둡니다. 창마다 저장소를 따로 읽으면
 * 시트가 잠깐 밝게 떴다가 어두워집니다.
 */
object AppThemeState {
    val mode = MutableStateFlow(ThemeMode.SYSTEM)
}
