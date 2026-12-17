package com.codex.appgoodwords

import android.app.Application
import com.codex.appgoodwords.data.AppContainer
import com.codex.appgoodwords.ui.theme.AppThemeState
import com.codex.appgoodwords.ui.theme.ThemeMode
import com.codex.appgoodwords.ui.theme.ThemePalette
import com.codex.appgoodwords.widget.WidgetRefresher
import com.codex.appgoodwords.work.AppNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

class AppGoodWordsApplication : Application() {
    val container: AppContainer by lazy {
        AppContainer(this)
    }

    /**
     * 화면보다 오래 사는 일에 씁니다.
     *
     * 공유로 바로 담는 [ShareTargetActivity]는 곧바로 사라지므로, 화면에 매인 코루틴에 걸면
     * 저장이 도중에 끊깁니다.
     */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * 앱 화면이 지금 사람 앞에 떠 있는지. [MainActivity]가 앞으로 나오고 물러날 때 적습니다.
     *
     * 배경 일꾼이 알림을 띄울지 정할 때 봅니다([com.codex.appgoodwords.work.DailyCoachWorker]) —
     * 보고 있는 화면 위에 알림까지 겹치면 같은 말을 두 번 듣습니다.
     */
    @Volatile
    var mainScreenVisible: Boolean = false

    override fun onCreate() {
        super.onCreate()
        AppNotifications.createNotificationChannels(this)

        // 고른 밝기와 색을 첫 화면보다 먼저 읽어 둡니다(사용자가 정함, 2026-12-09·12-17). 나중에 읽으면 어둡게 고른 사람에게
        // 첫 화면이 한 번 밝게 번쩍이고, 해를 고른 사람에게는 파랗게 번쩍입니다. 설정 파일 하나를 읽는 일이라 짧습니다.
        runBlocking {
            AppThemeState.mode.value = ThemeMode.fromCode(container.settingsStore.themeModeFlow.first())
            AppThemeState.palette.value = ThemePalette.fromCode(container.settingsStore.themePaletteFlow.first())
        }
        applicationScope.launch {
            container.settingsStore.themeModeFlow
                .map(ThemeMode::fromCode)
                .collectLatest { AppThemeState.mode.value = it }
        }
        applicationScope.launch {
            container.settingsStore.themePaletteFlow
                .map(ThemePalette::fromCode)
                .collectLatest { AppThemeState.palette.value = it }
        }

        applicationScope.launch {
            container.repository.seedDefaultsIfNeeded()
            container.reminderScheduler.sync(container.settingsStore.getSettings())
        }

        applicationScope.launch {
            container.repository.observeAllContent()
                .map { items -> items.filter { it.type == com.codex.appgoodwords.data.ContentType.INBOX }.map { it.syncId }.toSet() }
                .distinctUntilChanged()
                .collectLatest { container.aiSort.prune() }
        }

        // 되새김 알림(1.43.0)의 알람. 앱이 켜질 때와 설정이 바뀔 때 한자리에서 다시 겁니다 — 다음 차례는 늘 같은 셈이라 덮어써도 됩니다.
        applicationScope.launch {
            container.settingsStore.recallSettingsFlow
                .distinctUntilChanged()
                .collectLatest { container.recallAlarm.sync(it) }
        }

        // 시각을 정한 루틴의 알람(사용자가 정함, 2026-11-17). 앱이 떠 있는 동안 루틴·체크가 바뀔 때마다 다시 겁니다 —
        // 앱·위젯·알림에서 체크해도, 동기화·가져오기로 루틴이 바뀌어도 같은 자리에서 잡습니다.
        applicationScope.launch {
            container.routineAlarm.watch(container.database)
        }

        // 기분·루틴 위젯도 같은 자리에서 잡습니다(2026-12-10). 'AI에게 말하기'·알림·동기화로 바뀐 것이 위젯의 30분 갱신을 기다리지 않게.
        applicationScope.launch {
            WidgetRefresher.watch(this@AppGoodWordsApplication, container.database)
        }
    }
}

