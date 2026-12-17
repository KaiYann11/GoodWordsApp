package com.codex.appgoodwords.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.codex.appgoodwords.MainActivity
import com.codex.appgoodwords.R
import com.codex.appgoodwords.data.ContentItemEntity
import com.codex.appgoodwords.data.DailyCoachLine
import com.codex.appgoodwords.data.DailyCoachTip
import com.codex.appgoodwords.data.GrowthReportEntity
import com.codex.appgoodwords.data.ReminderSettings
import com.codex.appgoodwords.data.ReportPeriod
import com.codex.appgoodwords.data.RoutineAlarms
import com.codex.appgoodwords.data.RoutineEntity
import com.codex.appgoodwords.data.Walking
import java.time.LocalDate

object AppNotifications {
    const val contentChannelId = "daily_good_words_sound"
    const val contentSilentChannelId = "daily_good_words_silent"
    const val summaryChannelId = "daily_good_words_summary_sound"
    const val summarySilentChannelId = "daily_good_words_summary_silent"
    const val todoChannelId = "good_words_todo_alarm"
    /** 시각을 정한 루틴의 알람(사용자가 정함, 2026-11-17). 할 일 알람처럼 따로 두어 휴대폰 설정에서 이것만 끌 수 있습니다. */
    const val routineAlarmChannelId = "good_words_routine_alarm"
    /** 루틴 알람은 모두 이 번호를 쓰고 태그(`routine_alarm:<루틴 id>:<그날>`)로 가립니다. */
    const val routineAlarmNotificationId = 9_030
    const val coachChannelId = "good_words_daily_coach"
    /** 걷기를 기록하는 동안 떠 있는 알림. 소리 없이 자리만 지킵니다. */
    const val walkChannelId = "good_words_walk"
    const val walkNotificationId = 9_010
    /** 하루 마무리 알림(사용자가 정함, 2026-11-19 — 예전 "일일 집계" 자리). 날마다 같은 자리에 덮어써서 어제 것이 쌓이지 않습니다. */
    const val dayCloseNotificationId = 9_002
    const val actionMarkRead = "com.codex.appgoodwords.action.MARK_READ"
    const val actionCheckRoutine = "com.codex.appgoodwords.action.CHECK_ROUTINE"
    const val extraContentId = "extra_content_id"
    const val extraRoutineId = "extra_routine_id"
    const val extraMarkConfirmed = "extra_mark_confirmed"
    const val extraRecordView = "extra_record_view"
    const val extraNotificationId = "extra_notification_id"
    /** 태그로 가리는 알림(루틴 알람). 수행을 누르면 이 태그와 번호로 거둡니다. */
    const val extraNotificationTag = "extra_notification_tag"
    /** 루틴 알람. 루틴 탭의 그 루틴으로 데려갑니다. */
    const val extraOpenRoutineId = "extra_open_routine_id"
    /** 할 일 알람. 루틴 탭 안의 할 일 칸, 그 할 일로 데려갑니다. */
    const val extraTodoId = "extra_todo_id"
    /** 위젯의 적기 버튼. 앱을 열자마자 번뜩인 것 담는 칸을 띄웁니다. */
    const val extraCaptureIdea = "extra_capture_idea"
    /** 오늘의 한마디 알림. 홈의 한마디 칸까지 데려갑니다. */
    const val extraOpenDailyCoach = "extra_open_daily_coach"
    /** 걷기 기록 알림. 걷기 화면으로 데려갑니다. */
    const val extraOpenWalk = "extra_open_walk"
    /** 내 말에 코치가 답한 알림. 그 대화 화면까지 데려갑니다. */
    const val extraOpenDailyCoachTalk = "extra_open_daily_coach_talk"
    /** 하루 마무리 화면을 엽니다(마무리 알림을 눌렀을 때). */
    const val extraOpenDayClose = "extra_open_day_close"
    /**
     * 되새김 알림(원칙·금지·행복한 순간·목표, 사용자가 정함, 2026-12-17). 따로 두어 휴대폰 설정에서 이것만 끄거나 조용히 할 수 있습니다.
     * 잠금 화면에는 무엇을 되새길 차례인지만 보이고 글은 폰을 풀어야 보입니다.
     */
    const val recallChannelId = "good_words_recall"
    /** 되새김 알림을 누르면 그 기록이 사는 화면(원칙·금지 칸의 그 줄, 행복한 순간, 목표)으로 데려갑니다. */
    const val extraOpenRecallId = "extra_open_recall_id"
    private const val RECALL_TAG = "recall"
    private const val recallNotificationId = 9_050

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(NotificationManager::class.java)

        val contentChannel = NotificationChannel(
            contentChannelId,
            "${context.getString(R.string.app_name)} 알림",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "명언과 저장한 링크를 주기적으로 보여주는 알림"
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val contentSilentChannel = NotificationChannel(
            contentSilentChannelId,
            "${context.getString(R.string.app_name)} 조용한 알림",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "소리 없이 표시만 하는 알림"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val summaryChannel = NotificationChannel(
            summaryChannelId,
            "${context.getString(R.string.app_name)} 하루 마무리",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "저녁에 오늘 한 것을 보고 하루를 마무리하는 알림"
        }

        val summarySilentChannel = NotificationChannel(
            summarySilentChannelId,
            "${context.getString(R.string.app_name)} 조용한 하루 마무리",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "소리 없이 표시만 하는 하루 마무리 알림"
            setSound(null, null)
            enableVibration(false)
        }

        // 할 일 알람은 사용자가 시각을 직접 정한 것이라 소리 설정과 무관하게 높게 둡니다.
        val todoChannel = NotificationChannel(
            todoChannelId,
            "${context.getString(R.string.app_name)} 할 일 알람",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "정한 시각에 할 일을 알려주는 알람"
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        // 오늘의 한마디는 앱을 열지 않아도 눈에 띄어야 합니다(사용자가 정함). 화면 위에 잠깐 떠오르게 높게 둡니다.
        // 채널을 따로 두어, 이것만 끄거나 조용히 하고 싶으면 휴대폰 설정에서 따로 고를 수 있게 합니다.
        val coachChannel = NotificationChannel(
            coachChannelId,
            "${context.getString(R.string.app_name)} 오늘의 한마디",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "오늘 한 것을 보고 AI가 건네는 한마디"
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        manager.createNotificationChannel(contentChannel)
        manager.createNotificationChannel(contentSilentChannel)
        manager.createNotificationChannel(summaryChannel)
        manager.createNotificationChannel(summarySilentChannel)
        manager.createNotificationChannel(todoChannel)
        manager.createNotificationChannel(coachChannel)

        // 루틴의 시각도 사용자가 직접 정한 것이라 할 일 알람처럼 높게 둡니다.
        manager.createNotificationChannel(
            NotificationChannel(
                routineAlarmChannelId,
                "${context.getString(R.string.app_name)} 루틴 알람",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "시각을 정한 루틴을 30분 전에, 지나도 안 했으면 1시간마다 세 번까지 알려 주는 알람"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
        )

        manager.createNotificationChannel(
            NotificationChannel(
                recallChannelId,
                "${context.getString(R.string.app_name)} 되새김",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "적어 둔 원칙·금지·행복한 순간·목표를 정한 간격마다 하나씩 다시 보여 주는 알림"
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
        )

        // 걷는 동안 내내 떠 있으므로 낮게 둡니다. 기록 중이라는 것과 끝내는 단추만 있으면 됩니다.
        manager.createNotificationChannel(
            NotificationChannel(
                walkChannelId,
                "${context.getString(R.string.app_name)} 걷기 기록",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "걷기를 기록하는 동안 거리와 시간을 보여 주는 알림"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
        )
    }

    /**
     * 걷기를 기록하는 동안의 알림. 기록 서비스가 앞에 띄워 두는 자리라([com.codex.appgoodwords.work.WalkRecordingService])
     * 지울 수 없고, 누르면 걷기 화면, **끝내기**로 기록을 마칩니다.
     */
    fun walkRecordingNotification(
        context: Context,
        distanceMeters: Int,
        elapsedMillis: Long,
        stopIntent: PendingIntent
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            9_011,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(extraOpenWalk, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, walkChannelId)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("걷기 기록 중")
            .setContentText("${Walking.formatDistance(distanceMeters)} · ${Walking.formatDuration(elapsedMillis)}")
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_media_pause, "끝내기", stopIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    /** 걷는 동안 알림의 거리·시간을 고칩니다. 알림 권한이 없으면 조용히 넘어갑니다(기록은 그대로 됩니다). */
    fun updateWalkRecordingNotification(context: Context, notification: Notification) {
        if (!hasNotificationPermission(context)) return
        NotificationManagerCompat.from(context).notify(walkNotificationId, notification)
    }

    /**
     * 새 한마디가 왔다고 알립니다. 앱을 닫아 둔 동안 배경 일꾼([DailyCoachWorker])이 받은 것입니다.
     *
     * 한마디 글을 펼쳐 보여 줍니다 — 열지 않고도 읽고 마는 말이라서입니다. 다만 잠금 화면에는
     * "잠금화면 알림 내용 공개"를 따릅니다(글귀 알림과 같은 스위치). 꺼 두었으면 잠금 화면에는
     * 왔다는 사실만 보입니다.
     */
    fun showDailyCoachNotification(
        context: Context,
        tip: DailyCoachTip,
        soundEnabled: Boolean,
        lockScreenVisible: Boolean
    ) {
        if (!hasNotificationPermission(context)) return

        val openAppIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(extraOpenDailyCoach, true)
        val pendingIntent = PendingIntent.getActivity(
            context,
            9_007,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = buildString {
            append(tip.message)
            if (tip.quote.isNotBlank()) append("\n\n“").append(tip.quote).append("”")
            if (tip.action.isNotBlank()) append("\n\n해 볼 만한 한 가지: ").append(tip.action)
        }
        val publicVersion = NotificationCompat.Builder(context, coachChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("오늘의 한마디")
            .setContentText("새 한마디가 도착했습니다")
            .build()

        val notification = NotificationCompat.Builder(context, coachChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("오늘의 한마디")
            .setContentText(tip.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(!soundEnabled)
            .setVisibility(
                if (lockScreenVisible) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE
            )
            .setPublicVersion(publicVersion)
            .concealed(!lockScreenVisible && lockScreenShowing(context), "오늘의 한마디", "새 한마디가 도착했습니다")
            .build()

        NotificationManagerCompat.from(context).notify(coachNotificationId, notification)
    }

    /**
     * 앱 밖에 있는 동안 내 말에 코치가 답했다고 알립니다 — 답을 기다리다 앱을 나갔거나, 끊긴 것을 배경 일꾼이 이어 받았을 때.
     *
     * **한마디 알림과 같은 자리에 띄웁니다.** 같은 대화의 다음 말이라, 알림이 두 개로 갈라지면 무엇이 최근 것인지 헷갈립니다.
     * 누르면 대화 화면으로 갑니다(한마디 알림은 홈 카드로). 잠금 화면 규칙은 한마디 알림과 같습니다.
     */
    fun showDailyCoachAnswerNotification(
        context: Context,
        reply: String,
        answer: DailyCoachLine,
        soundEnabled: Boolean,
        lockScreenVisible: Boolean
    ) {
        if (!hasNotificationPermission(context)) return

        val openTalkIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(extraOpenDailyCoachTalk, true)
        // 한마디 알림과 요청 번호를 나눕니다. 같으면 FLAG_UPDATE_CURRENT가 앞서 띄운 알림의 갈 곳까지 바꿉니다.
        val pendingIntent = PendingIntent.getActivity(
            context,
            9_010,
            openTalkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = buildString {
            if (reply.isNotBlank()) append("나: ").append(reply).append("\n\n")
            append(answer.text)
            if (answer.action.isNotBlank()) append("\n\n해 볼 만한 한 가지: ").append(answer.action)
        }
        val publicVersion = NotificationCompat.Builder(context, coachChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("오늘의 한마디")
            .setContentText("코치가 답했습니다")
            .build()

        val notification = NotificationCompat.Builder(context, coachChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("코치의 답")
            .setContentText(answer.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(!soundEnabled)
            .setVisibility(
                if (lockScreenVisible) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE
            )
            .setPublicVersion(publicVersion)
            .concealed(!lockScreenVisible && lockScreenShowing(context), "오늘의 한마디", "코치가 답했습니다")
            .build()

        NotificationManagerCompat.from(context).notify(coachNotificationId, notification)
    }

    /** 한마디와 코치의 답이 함께 쓰는 알림 자리. */
    private const val coachNotificationId = 9_008

    fun showTodoNotification(
        context: Context,
        todoId: Long,
        title: String,
        note: String
    ) {
        if (!canPostNotifications(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(extraTodoId, todoId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            todoNotificationId(todoId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, todoChannelId)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("할 일: $title")
            .setContentText(note.ifBlank { "정한 시각이 되었습니다." })
            .setStyle(NotificationCompat.BigTextStyle().bigText(note.ifBlank { title }))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        NotificationManagerCompat.from(context).notify(todoNotificationId(todoId), notification)
    }

    /** 글귀 알림은 항목 id를 그대로 쓰므로, 할 일과 겹치지 않게 따로 떨어뜨립니다. */
    private fun todoNotificationId(todoId: Long): Int = (todoId % 10_000L).toInt() + 20_000

    /**
     * 루틴 알람 하나([RoutineAlarms]). 같은 루틴·같은 날의 알림은 한 자리에 덮어써서 쌓이지 않습니다.
     *
     * 그날이 끝나면 저절로 거둡니다 — 자정을 넘겨 체크하면 다음 날 몫으로 적혀, 남은 알림이 가리키는 날과 어긋납니다.
     * [silent]는 여럿이 한꺼번에 울릴 때 둘째부터 소리를 내지 않게 합니다.
     */
    fun showRoutineAlarmNotification(
        context: Context,
        alarm: RoutineAlarms.Alarm,
        silent: Boolean,
        now: Long = System.currentTimeMillis()
    ) {
        if (!canPostNotifications(context)) return
        val routine = alarm.routine
        val tag = routineAlarmTag(routine.id, alarm.date)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(extraOpenRoutineId, routine.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            routineAlarmRequestCode(routine.id),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val checkIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = actionCheckRoutine
            putExtra(extraRoutineId, routine.id)
            putExtra(extraNotificationId, routineAlarmNotificationId)
            putExtra(extraNotificationTag, tag)
        }
        val checkPendingIntent = PendingIntent.getBroadcast(
            context,
            routineAlarmRequestCode(routine.id) + 1,
            checkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val message = RoutineAlarms.message(alarm)
        val notification = NotificationCompat.Builder(context, routineAlarmChannelId)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(routine.title)
            .setContentText(message)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(if (routine.note.isBlank()) message else "$message\n\n${routine.note}")
                    .setSummaryText("루틴")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(contentIntent)
            .addAction(android.R.drawable.checkbox_on_background, "수행", checkPendingIntent)
            .setAutoCancel(true)
            .setSilent(silent)
            .setTimeoutAfter((alarm.dayEndsAt - now).coerceAtLeast(1L))
            .build()

        NotificationManagerCompat.from(context).notify(tag, routineAlarmNotificationId, notification)
    }

    /**
     * 떠 있는 루틴 알람 가운데 [keep]이 거짓인 것을 거둡니다. 알림 목록을 한 번만 읽습니다 — 루틴마다 거두기를 부르면
     * 루틴이 마흔 개일 때 바뀔 때마다 마흔 번 시스템을 부릅니다.
     */
    fun clearRoutineAlarmNotifications(context: Context, keep: (routineId: Long, date: LocalDate) -> Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val active = runCatching { manager.activeNotifications }.getOrNull() ?: return
        for (status in active) {
            if (status.id != routineAlarmNotificationId) continue
            val tag = status.tag ?: continue
            val parts = tag.split(':')
            if (parts.size != 3 || parts[0] != ROUTINE_ALARM_TAG) continue
            val routineId = parts[1].toLongOrNull() ?: continue
            val date = runCatching { LocalDate.parse(parts[2]) }.getOrNull() ?: continue
            if (!keep(routineId, date)) manager.cancel(tag, routineAlarmNotificationId)
        }
    }

    private const val ROUTINE_ALARM_TAG = "routine_alarm"

    private fun routineAlarmTag(routineId: Long, date: LocalDate): String = "$ROUTINE_ALARM_TAG:$routineId:$date"

    /** 할 일(20_000~)·루틴 주기 알림(200_000~)과 겹치지 않게 떨어뜨립니다. 수행 단추는 그 다음 번호를 씁니다. */
    private fun routineAlarmRequestCode(routineId: Long): Int = ((routineId % 100_000L).toInt() * 2) + 400_000

    fun showContentNotification(
        context: Context,
        item: ContentItemEntity,
        settings: ReminderSettings,
        countedAsViewedInNotification: Boolean = false
    ) {
        if (!hasNotificationPermission(context)) return

        val notificationId = item.id.toInt().coerceAtLeast(1)
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(extraContentId, item.id)
            putExtra(extraMarkConfirmed, false)
            putExtra(extraRecordView, !countedAsViewedInNotification)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markReadIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = actionMarkRead
            putExtra(extraContentId, item.id)
            putExtra(extraRecordView, !countedAsViewedInNotification)
            putExtra(extraNotificationId, notificationId)
        }

        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 50_000,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = item.body.ifBlank {
            item.sourceUrl.ifBlank { "다시 확인할 내용을 준비해 두었어요." }
        }
        val title = item.title.ifBlank {
            if (item.author.isNotBlank()) "${item.author}의 글귀" else "오늘의 글귀"
        }
        val expandedText = buildString {
            append(contentText)
            if (item.author.isNotBlank()) {
                append("\n\n- ")
                append(item.author)
            }
            if (item.sourceUrl.isNotBlank()) {
                append("\n")
                append(item.sourceUrl)
            }
        }

        val notification = NotificationCompat.Builder(context, contentChannelFor(settings))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(expandedText)
                    .setSummaryText(item.category.ifBlank { item.author.ifBlank { "오늘의 글귀" } })
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(
                if (settings.lockScreenVisible) {
                    NotificationCompat.VISIBILITY_PUBLIC
                } else {
                    NotificationCompat.VISIBILITY_PRIVATE
                }
            )
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.checkbox_on_background,
                "읽음 처리",
                markReadPendingIntent
            )
            .setAutoCancel(true)
            .setSilent(!settings.notificationSoundEnabled)
            .concealed(!settings.lockScreenVisible && lockScreenShowing(context), "오늘의 글귀", "새 글귀가 왔어요")
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    fun showRoutineNotification(
        context: Context,
        routine: RoutineEntity,
        todayCount: Int,
        settings: ReminderSettings
    ) {
        if (!hasNotificationPermission(context)) return

        val notificationId = (routine.id.toInt() + 200_000).coerceAtLeast(200_001)
        val contentIntent = Intent(context, MainActivity::class.java)

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val checkIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = actionCheckRoutine
            putExtra(extraRoutineId, routine.id)
            putExtra(extraNotificationId, notificationId)
        }

        val checkPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 50_000,
            checkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = routine.note.ifBlank { "오늘 ${todayCount}회 수행했습니다." }
        val expandedText = buildString {
            append(contentText)
            append("\n\n오늘 수행: ")
            append(todayCount)
            append("회")
            if (routine.category.isNotBlank()) {
                append("\n")
                append(routine.category)
            }
        }

        val notification = NotificationCompat.Builder(context, contentChannelFor(settings))
            .setSmallIcon(android.R.drawable.checkbox_on_background)
            .setContentTitle(routine.title)
            .setContentText(contentText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(expandedText)
                    .setSummaryText("루틴")
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(
                if (settings.lockScreenVisible) {
                    NotificationCompat.VISIBILITY_PUBLIC
                } else {
                    NotificationCompat.VISIBILITY_PRIVATE
                }
            )
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.checkbox_on_background,
                "수행 +1",
                checkPendingIntent
            )
            .setAutoCancel(true)
            .setSilent(!settings.notificationSoundEnabled)
            .concealed(!settings.lockScreenVisible && lockScreenShowing(context), "루틴", "해 볼 루틴이 있어요")
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    /**
     * 하루 마무리 알림(사용자가 정함, 2026-11-19 — 일일 집계 알림을 바꿈). 오늘 한 것 한 줄을 보이고, 누르면 하루 마무리 화면이
     * 열립니다. 예전처럼 글귀 조회·읽음 수를 늘어놓지 않습니다 — 그 수는 오늘의 걸음과 이력에 있습니다.
     *
     * 그날 이미 마무리했으면 부르는 쪽([DailyAlarmReceiver])이 띄우지 않습니다.
     */
    fun showDayCloseNotification(
        context: Context,
        text: String,
        soundEnabled: Boolean
    ) {
        if (!hasNotificationPermission(context)) return

        val openIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(extraOpenDayClose, true)
        val pendingIntent = PendingIntent.getActivity(
            context,
            9_001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, summaryChannelFor(soundEnabled))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle("하루 마무리")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n눌러서 오늘을 마무리해요"))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(!soundEnabled)
            .build()

        NotificationManagerCompat.from(context).notify(dayCloseNotificationId, notification)
    }

    /**
     * AI가 새 피드백을 써 두었다고 알립니다.
     *
     * 글 전체를 알림에 담지 않습니다. 잘한 점 한 줄만 보이고, 나머지는 앱에서 봅니다.
     * 알림 그림자에 긴 글을 펼쳐 두면 잠금 화면에서 남에게 그대로 보입니다.
     */
    fun showGrowthFeedbackNotification(
        context: Context,
        report: GrowthReportEntity,
        soundEnabled: Boolean
    ) {
        if (!hasNotificationPermission(context)) return

        val openAppIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            9_003,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val headline = report.strengths.firstOrNull()
            ?: report.guide.takeIf { it.isNotBlank() }
            ?: "앱에서 확인해 보세요."

        val notification = NotificationCompat.Builder(context, summaryChannelFor(soundEnabled))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle("${ReportPeriod.of(report.period).label} 돌아보기가 도착했습니다")
            .setContentText(headline)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(!soundEnabled)
            .build()

        NotificationManagerCompat.from(context).notify(9_004, notification)
    }

    /**
     * 오래 돌아보지 않았다고 알립니다.
     *
     * 새 피드백이 도착했다는 알림과 다릅니다. 이쪽은 **아무것도 만들지 않고** 알리기만 합니다.
     * 값이 드는 요청을 사용자 몰래 보내면 안 되기 때문입니다. 누르면 앱이 열리고,
     * 돌아볼지는 거기서 정합니다.
     */
    fun showGrowthNudgeNotification(
        context: Context,
        daysSince: Long,
        soundEnabled: Boolean
    ) {
        if (!hasNotificationPermission(context)) return

        val openAppIntent = Intent(context, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            context,
            9_005,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, summaryChannelFor(soundEnabled))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentTitle("${daysSince}일째 돌아보지 않았습니다")
            .setContentText("그동안 쌓인 것을 한번 살펴볼까요?")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(!soundEnabled)
            .build()

        NotificationManagerCompat.from(context).notify(9_006, notification)
    }

    /**
     * 되새김 알림 하나. 새것이 오면 앞의 것을 덮어씁니다 — 하루에 여러 번 오는 것이라 쌓이면 알림 칸을 메웁니다.
     *
     * 잠금 화면에는 늘 [com.codex.appgoodwords.data.RecallMessage.publicText]만 보입니다(글귀 알림의 "잠금화면 알림 내용 공개"와
     * 상관없이 — 금지·행복한 순간은 사적인 글이라 사용자가 숨기기를 골랐습니다, 2026-12-17). 읽음·노출로 세지 않습니다.
     */
    fun showRecallNotification(
        context: Context,
        item: ContentItemEntity,
        message: com.codex.appgoodwords.data.RecallMessage,
        soundEnabled: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        val openIntent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(extraOpenRecallId, item.id)
        val pendingIntent = PendingIntent.getActivity(
            context,
            recallNotificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val publicVersion = NotificationCompat.Builder(context, recallChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("되새김")
            .setContentText(message.publicText)
            .build()
        val notification = NotificationCompat.Builder(context, recallChannelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(message.title)
            .setContentText(message.text.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setSilent(!soundEnabled)
            .concealed(lockScreenShowing(context), "되새김", message.publicText)
            .build()
        NotificationManagerCompat.from(context).notify(RECALL_TAG, recallNotificationId, notification)
    }

    /**
     * 잠금 화면이 떠 있는지(PIN이든 밀어서 열기든). 알림을 올리는 때에 잠겨 있으면 글을 싣지 않은 알림으로 올립니다.
     *
     * 휴대폰 기본 설정("잠금 화면에 민감한 내용 표시" 켜짐)은 앱이 붙인 VISIBILITY_PRIVATE와 publicVersion을 이깁니다 — 1.43.0
     * 에뮬레이터에서 PIN 잠금 화면에 되새김 알림 글이 그대로 보였고, 채널의 잠금 화면 표시도 앱이 정한 값은 쓰이지 않았습니다.
     * 그래서 숨겨야 할 때는 처음부터 글 없이 올립니다. 잠긴 채 온 알림은 풀어도 그대로이고, 누르면 그 글로 갑니다
     * (사용자가 정함, 2026-12-17 — 되새김은 늘, 글귀·루틴·한마디는 "잠금화면 알림 내용 공개"를 껐을 때).
     */
    internal fun lockScreenShowing(context: Context): Boolean =
        context.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true

    /** [conceal]이면 제목·글을 무엇이 왔는지만 말하는 것으로 바꾸고 펼친 글을 뺍니다. 빌더의 맨 끝에서 부릅니다. */
    private fun NotificationCompat.Builder.concealed(conceal: Boolean, title: String, text: String): NotificationCompat.Builder =
        if (!conceal) this else setContentTitle(title)
            .setContentText(text)
            .setStyle(null)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    private fun contentChannelFor(settings: ReminderSettings): String {
        return if (settings.notificationSoundEnabled) contentChannelId else contentSilentChannelId
    }

    fun showAiTalk(context: Context, id: String, soundEnabled: Boolean) {
        if (!hasNotificationPermission(context)) return
        val intent = com.codex.appgoodwords.AiTalkActivity.openIntent(context, id)
        val pending = PendingIntent.getActivity(context, 9_041, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, summaryChannelFor(soundEnabled))
            .setSmallIcon(android.R.drawable.ic_menu_agenda).setContentTitle("AI에게 말하기 · 확인할 답이 있습니다")
            .setContentText("앱에서 검토해 주세요. 확인하기 전에는 실행하지 않습니다.")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(pending)
            .setAutoCancel(true).setSilent(!soundEnabled).build()
        NotificationManagerCompat.from(context).notify("ai_talk:$id", 9_041, notification)
    }

    fun cancelAiTalk(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel("ai_talk:$id", 9_041)
    }

    fun showAiSort(context: Context, syncId: String, state: com.codex.appgoodwords.data.AiSortState,
                   preview: String, soundEnabled: Boolean, locked: Boolean) {
        if (!hasNotificationPermission(context)) return
        val failed = state.status == com.codex.appgoodwords.data.AiSortStatus.FAILED
        val title = if (failed) "AI로 정리하지 못했습니다 · 원문은 임시저장소에 있습니다"
            else "AI로 정리했습니다 · 제안 ${state.proposals.size}개"
        val intent = com.codex.appgoodwords.AiSortActivity.openIntent(context, syncId)
        val pending = PendingIntent.getActivity(context, 9_040, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, summaryChannelFor(soundEnabled))
            .setSmallIcon(android.R.drawable.ic_menu_agenda).setContentTitle(title)
            .setContentText(if (locked) "잠금을 풀고 제안을 확인해 주세요." else preview.take(100))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(pending)
            .setAutoCancel(true).setSilent(!soundEnabled).build()
        NotificationManagerCompat.from(context).notify("ai_sort:$syncId", 9_040, notification)
    }

    fun cancelAiSort(context: Context, syncId: String) {
        NotificationManagerCompat.from(context).cancel("ai_sort:$syncId", 9_040)
    }

    private fun summaryChannelFor(soundEnabled: Boolean): String {
        return if (soundEnabled) summaryChannelId else summarySilentChannelId
    }

    /**
     * 알림을 보낼 수 있는지 확인합니다.
     *
     * 권한이 없으면 알림 함수들은 조용히 돌아가므로, 부르는 쪽이 먼저 물어야
     * 보내지도 못한 알림을 보낸 것처럼 기록하지 않습니다.
     */
    fun canPostNotifications(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }

    internal fun hasNotificationPermission(context: Context): Boolean = canPostNotifications(context)

}
