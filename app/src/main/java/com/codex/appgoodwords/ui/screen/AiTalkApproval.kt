package com.codex.appgoodwords.ui.screen

/** 잠금 함수는 실행과 분리해 가짜 인증으로 순서·취소를 시험합니다. */
internal object AiTalkApproval {
    fun request(needsDiaryLock: Boolean, authenticate: (onSuccess: () -> Unit, onFailure: () -> Unit) -> Unit,
        execute: (diaryUnlocked: Boolean) -> Unit, offerWithoutDiary: () -> Unit) {
        if (needsDiaryLock) authenticate({ execute(true) }, offerWithoutDiary)
        else execute(false)
    }
}
