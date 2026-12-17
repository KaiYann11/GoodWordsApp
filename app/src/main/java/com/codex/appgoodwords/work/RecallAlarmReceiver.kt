package com.codex.appgoodwords.work

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.codex.appgoodwords.AppGoodWordsApplication
import com.codex.appgoodwords.data.AppContainer
import com.codex.appgoodwords.data.Recall
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 되새김 알람이 울릴 때와, 알람을 다시 걸어야 할 때 불립니다.
 *
 * - **울리면**: 다음 차례를 먼저 걸어 두고, 원칙·금지·행복한 순간·목표 가운데 하나를 골라 알립니다([Recall.pick]).
 *   AI도 인터넷도 쓰지 않고 기기의 기록만 읽어서 받는 자리 안에서 끝납니다.
 * - **기기를 다시 켜거나 앱이 새로 깔리면**: AlarmManager 예약은 그때 사라지므로 다시 겁니다.
 * - **정확한 알람 권한을 켜면**: 그때부터 정확한 시각으로 다시 겁니다.
 */
class RecallAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val application = context.applicationContext as? AppGoodWordsApplication ?: return
        val action = intent.action
        if (action != ACTION_RECALL && action !in RESYNC_ACTIONS) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = application.container
                val settings = container.settingsStore.getRecallSettings()
                container.recallAlarm.sync(settings)
                if (action == ACTION_RECALL && settings.active) {
                    showNext(container)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_RECALL = "com.codex.appgoodwords.action.RECALL"

        private val RESYNC_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )

        /**
         * 하나 골라 알립니다. 알릴 것이 없거나 알림 권한이 없으면 아무것도 하지 않고 false입니다 —
         * 보내지 못한 것을 최근 목록에 넣으면 다음에 그것을 건너뜁니다. 설정의 "지금 하나 받아 보기"도 이것을 씁니다.
         */
        suspend fun showNext(container: AppContainer): Boolean {
            if (!AppNotifications.canPostNotifications(container.appContext)) return false
            val settings = container.settingsStore.getRecallSettings()
            val item = Recall.pick(
                items = container.database.contentItemDao().getAll(),
                kinds = settings.kinds,
                recent = container.settingsStore.getRecallRecent()
            ) ?: return false
            AppNotifications.showRecallNotification(
                context = container.appContext,
                item = item,
                message = Recall.message(item, LocalDate.now()),
                soundEnabled = container.settingsStore.getSettings().notificationSoundEnabled
            )
            container.settingsStore.rememberRecall(item.syncId)
            return true
        }
    }
}
