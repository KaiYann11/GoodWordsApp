package com.codex.appgoodwords.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.codex.appgoodwords.data.RecallSettings
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 되새김 알림(원칙·금지·행복한 순간·목표, 1.43.0)을 정한 간격에 깨우는 알람.
 *
 * 사용자가 "알람으로"를 바랐습니다(2026-12-17). WorkManager의 반복 예약은 휴대폰을 내려놓으면 몇 시간씩 밀리므로
 * 오늘의 한마디([DailyCoachAlarm])처럼 AlarmManager에 겁니다. **알람은 하나뿐**이라 다시 걸면 앞의 것을 덮어씁니다.
 * 다음 차례는 늘 시작 시각에서 간격으로 셉니다([ReminderSchedule.nextRecallDelay]) — 앱을 몇 번 다시 켜도 같은 시각입니다.
 */
class RecallAlarm(
    private val context: Context
) {
    private val alarmManager: AlarmManager
        get() = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    /** 켜 두었으면 다음 차례에 겁니다. 껐거나 갈래를 하나도 고르지 않았으면 지웁니다. */
    fun sync(settings: RecallSettings, nowMillis: Long = System.currentTimeMillis()) {
        if (!settings.active) {
            alarmManager.cancel(pendingIntent())
            return
        }
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
        val delay = ReminderSchedule.nextRecallDelay(settings, now)
        set(nowMillis + delay.toMillis())
    }

    private fun set(triggerAtMillis: Long) {
        val operation = pendingIntent()
        if (canScheduleExact()) {
            // 확인한 뒤 걸기 전에 권한이 거둬질 수 있습니다. 그때는 늦어도 울리는 쪽으로 겁니다.
            val exact = runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
            }
            if (exact.isSuccess) return
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
    }

    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, RecallAlarmReceiver::class.java).setAction(RecallAlarmReceiver.ACTION_RECALL),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private companion object {
        const val REQUEST_CODE = 7_050
    }
}
