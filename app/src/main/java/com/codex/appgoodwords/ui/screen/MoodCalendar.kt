package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.DiaryMood
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

internal const val moodCalendarTag = "mood_calendar"
internal const val moodCalendarMonthTag = "mood_calendar_month"
internal const val moodCalendarPrevTag = "mood_calendar_prev"
internal const val moodCalendarNextTag = "mood_calendar_next"
internal fun moodCalendarDayTag(date: LocalDate): String = "mood_calendar_day_$date"

/**
 * 기분 달력(사용자가 고름, 2026-12-10 — 기분 지도 화면 맨 위). 한 달을 칸으로 놓고, 칸마다 그날 **가장 많이 찍은 기분**
 * ([com.codex.appgoodwords.data.DayMood.mostFeltByDate])을 이모지로 칠합니다. 기분은 없고 행복한 순간만 있는 날은 ♡입니다.
 *
 * 아래 칩에서 고른 것의 날([highlighted])은 테두리로 짚습니다 — 슬픔을 고르면 슬픔이 *있었던* 날이 보입니다(칸의 이모지는
 * 그날 가장 많던 기분이라 다를 수 있습니다). 기록이 있는 날을 누르면 그날 요약이 뜹니다. 오지 않은 달로는 넘기지 않습니다.
 */
@Composable
internal fun MoodCalendar(
    moods: Map<LocalDate, DiaryMood>,
    momentDays: Set<LocalDate>,
    highlighted: Set<LocalDate>,
    today: LocalDate,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val thisMonth = YearMonth.from(today)
    var monthText by rememberSaveable { mutableStateOf(thisMonth.toString()) }
    val month = runCatching { YearMonth.parse(monthText) }.getOrDefault(thisMonth)

    HappySection(title = "기분 달력", modifier = modifier.testTag(moodCalendarTag)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { monthText = month.minusMonths(1).toString() },
                modifier = Modifier.testTag(moodCalendarPrevTag).semantics { contentDescription = "앞 달" }
            ) { Text("‹") }
            Text(
                text = "${month.year}년 ${month.monthValue}월",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).testTag(moodCalendarMonthTag)
            )
            TextButton(
                onClick = { monthText = month.plusMonths(1).toString() },
                enabled = month < thisMonth,
                modifier = Modifier.testTag(moodCalendarNextTag).semantics { contentDescription = "다음 달" }
            ) { Text("›") }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayLabels.forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        // 월요일부터 — 루틴의 요일 줄과 같은 차례입니다.
        val leading = month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value
        val cells: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            cells.chunked(7).forEach { week ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            DayCell(
                                date = date,
                                mood = moods[date],
                                moment = date in momentDays,
                                highlighted = date in highlighted,
                                future = date.isAfter(today),
                                onOpenDay = onOpenDay,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    repeat(7 - week.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
        Text(
            text = "칸마다 그날 가장 많이 찍은 기분입니다(♡는 행복한 순간만 남긴 날). 테두리는 아래에서 고른 것이 있었던 날입니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    mood: DiaryMood?,
    moment: Boolean,
    highlighted: Boolean,
    future: Boolean,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    val hasRecord = mood != null || moment
    val label = when {
        mood != null -> "${date.dayOfMonth}일 ${mood.label}"
        moment -> "${date.dayOfMonth}일 행복한 순간"
        else -> "${date.dayOfMonth}일"
    } + if (highlighted) ", 고른 날" else ""
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .then(if (highlighted) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .then(if (hasRecord && !future) Modifier.clickable { onOpenDay(date) } else Modifier)
            .testTag(moodCalendarDayTag(date))
            .semantics { contentDescription = label }
    ) {
        when {
            mood != null -> Text(text = mood.emoji, style = MaterialTheme.typography.titleMedium)
            moment -> Text(text = "♡", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            else -> Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (future) 0.35f else 0.7f),
                modifier = Modifier.padding(2.dp)
            )
        }
    }
}

private val weekdayLabels = listOf("월", "화", "수", "목", "금", "토", "일")
