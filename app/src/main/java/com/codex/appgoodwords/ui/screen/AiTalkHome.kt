package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codex.appgoodwords.AppGoodWordsApplication
import com.codex.appgoodwords.AiTalkActivity
import com.codex.appgoodwords.data.AiTalkStatus

/** 날짜 줄 안에 넣어 홈 목록의 줄 번호를 유지합니다. */
@Composable
fun AiTalkHome() {
    val context = LocalContext.current
    val container = (context.applicationContext as? AppGoodWordsApplication)?.container ?: return
    val states by container.settingsStore.aiTalkStatesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val pending = states.count { it.status == AiTalkStatus.READY || it.status == AiTalkStatus.FAILED }
    // 실행 뒤 '되돌리기' 스낵바는 앱 아래 스낵바 자리에서 띄웁니다(`AppGoodWordsApp`) — 목록 맨 위 줄 안에 두면 내려 본 동안 보이지 않습니다.
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        OutlinedButton(onClick = { context.startActivity(AiTalkActivity.openIntent(context)) },
            modifier = Modifier.fillMaxWidth().testTag("ai_talk_home")) {
            Text("AI에게 말하기" + if (pending > 0) " · 답 ${pending}개 기다림" else "")
        }
    }
}
