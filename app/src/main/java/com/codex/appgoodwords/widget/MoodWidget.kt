package com.codex.appgoodwords.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.codex.appgoodwords.AppGoodWordsApplication
import com.codex.appgoodwords.MainActivity
import com.codex.appgoodwords.data.AppContainer
import com.codex.appgoodwords.data.DayMood
import com.codex.appgoodwords.data.DiaryMood
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 홈 화면에서 지금 기분을 찍는 위젯(사용자가 고름, 2026-12-10 — 글귀 위젯과 따로 놓는 작은 위젯).
 *
 * 기분은 3초짜리인데 앱을 여는 데 그보다 오래 걸립니다. 이모지를 누르면 홈의 기분 카드와 같은 길
 * ([com.codex.appgoodwords.data.AppRepository.saveMoodLog])로 그 시각의 기분이 하나 쌓이고, 곧바로 같은 기분을 거듭 누른 것은
 * 거기서 거릅니다. 덮어쓸지 묻지 않습니다 — 기분은 누를 때마다 한 기록입니다.
 */
class MoodWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as AppGoodWordsApplication).container
        val state = loadState(container)
        provideContent {
            GlanceTheme {
                MoodWidgetContent(state)
            }
        }
    }

    companion object {
        suspend fun loadState(container: AppContainer, now: Long = System.currentTimeMillis()): MoodWidgetState {
            val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            val last = DayMood.logOn(container.database.moodLogDao().getOnDate(today.toString()), today)
            return MoodWidgetState(
                lastMood = last?.moodOption,
                lastTime = last?.let { DayMood.timeLabel(it) }.orEmpty()
            )
        }
    }
}

/** 오늘 마지막으로 찍은 기분. 없으면 [lastMood]가 null입니다. */
data class MoodWidgetState(
    val lastMood: DiaryMood? = null,
    val lastTime: String = ""
)

/** 위젯에서 기분 하나를 찍고 다시 그립니다. */
class SaveMoodAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val mood = parameters[moodKey]?.let { DiaryMood.fromCode(it) } ?: return
        val container = (context.applicationContext as AppGoodWordsApplication).container
        // 누른 날과 시각으로 남깁니다 — 홈의 기분 카드([com.codex.appgoodwords.ui.MainViewModel.saveTodayMood])와 같습니다.
        val now = System.currentTimeMillis()
        val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        container.repository.saveMoodLog(date, mood, now)
        MoodWidget().update(context, glanceId)
    }

    companion object {
        val moodKey = ActionParameters.Key<String>("mood")
    }
}

class MoodWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoodWidget()
}

/** 위젯 머리의 한 줄. 시험이 같은 글을 봅니다. */
internal fun moodWidgetHeadline(state: MoodWidgetState): String =
    state.lastMood?.let { "오늘 ${it.emoji} ${it.label} · ${state.lastTime}" } ?: "오늘은 아직 없음"

@androidx.compose.runtime.Composable
internal fun MoodWidgetContent(state: MoodWidgetState) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(18.dp)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().clickable(actionStartActivity(openAppIntent())),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "지금 기분", style = TextStyle(color = GlanceTheme.colors.onSurface))
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = moodWidgetHeadline(state),
                maxLines = 1,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant)
            )
        }
        Spacer(modifier = GlanceModifier.height(8.dp))
        // 일곱 칸을 고르게 나눕니다. 이모지가 단추 자체라 작은 칸에서도 겨냥할 수 있게 칸 전체가 눌립니다.
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DiaryMood.entries.forEach { mood ->
                Text(
                    text = mood.emoji,
                    modifier = GlanceModifier
                        .defaultWeight()
                        .padding(vertical = 6.dp)
                        .clickable(actionRunCallback<SaveMoodAction>(actionParametersOf(SaveMoodAction.moodKey to mood.name))),
                    style = TextStyle(fontSize = 22.sp, textAlign = TextAlign.Center)
                )
            }
        }
    }
}

private fun openAppIntent(): Intent = Intent().apply {
    setClassName("com.codex.appgoodwords", MainActivity::class.java.name)
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
}
