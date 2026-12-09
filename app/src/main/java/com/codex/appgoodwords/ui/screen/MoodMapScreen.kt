package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.MoodMap
import com.codex.appgoodwords.data.MoodMapDays
import com.codex.appgoodwords.data.MoodMapFactor
import com.codex.appgoodwords.data.MoodMapPick
import com.codex.appgoodwords.data.MoodMapReport
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

internal const val moodMapListTag = "mood_map_list"
internal fun moodMapChipTag(key: String): String = "mood_map_chip_$key"
internal const val moodMapSummaryTag = "mood_map_summary"
internal const val moodMapFewDaysTag = "mood_map_few_days"
internal fun moodMapMoreTag(key: String): String = "mood_map_more_$key"
internal fun moodMapLessTag(key: String): String = "mood_map_less_$key"
internal const val moodMapLikesTag = "mood_map_likes"
internal const val moodMapAskTag = "mood_map_ask"
internal const val moodMapAnswerTag = "mood_map_answer"
internal const val moodMapAiOffTag = "mood_map_ai_off"
internal const val moodMapDaysToggleTag = "mood_map_days_toggle"
internal fun moodMapDayTag(date: LocalDate): String = "mood_map_day_$date"

/**
 * 기분 지도(기록 연결 3단계, 사용자가 고름, 2026-12-09). 행복한 순간이나 기분 하나를 고르면, 그런 날 **평소보다 자주 한 것**과
 * 덜 한 것, 그날 순간에 있었던 좋아하는 것, 그 날들을 보여 줍니다. 셈은 [MoodMap]입니다.
 *
 * 함께 있었던 것을 보여 줄 뿐 원인이라 하지 않습니다. AI에게 묻는 것은 설정의 스위치(기본 꺼짐)를 켰을 때만 보입니다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoodMapScreen(
    days: MoodMapDays,
    aiEnabled: Boolean,
    onAsk: suspend (MoodMapReport) -> Result<String>,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now()
) {
    var pickKey by rememberSaveable { mutableStateOf(MoodMapPick.Moment.key) }
    val pick = MoodMapPick.of(pickKey)
    val counts = remember(days) { MoodMap.counts(days) }
    val report = remember(days, pickKey) { MoodMap.report(days, pick) }
    var showDays by rememberSaveable(pickKey) { mutableStateOf(false) }
    // 답은 저장하지 않습니다. 고른 것과 날 수가 같을 때만 그대로 둡니다 — 기록이 바뀌면 지난 답이 다른 숫자를 말합니다.
    var answer by rememberSaveable(pickKey, report.dates.size, report.baseDayCount) { mutableStateOf<String?>(null) }
    var asking by remember(pickKey) { mutableStateOf(false) }
    var askError by rememberSaveable(pickKey) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag(moodMapListTag),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "intro") {
            Text(
                text = "행복한 순간이나 기분을 고르면, 그런 날 평소보다 자주 한 것과 덜 한 것을 보여 줍니다. " +
                    "함께 있었던 것일 뿐 원인은 아닙니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // 기분 달력 — 화면 맨 위(사용자가 고름, 2026-12-10). 아래 칩에서 고른 것의 날을 테두리로 짚습니다.
        if (!days.isEmpty) {
            item(key = "calendar") {
                MoodCalendar(
                    moods = days.calendar,
                    momentDays = days.momentDays,
                    highlighted = remember(days, pickKey) { days.daysOf(pick) },
                    today = today,
                    onOpenDay = onOpenDay
                )
            }
        }
        item(key = "chips") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoodMapPick.all.forEach { option ->
                    FilterChip(
                        selected = option.key == pickKey,
                        onClick = { pickKey = option.key },
                        label = { Text("${if (option == MoodMapPick.Moment) "♡ " else ""}${option.label} ${counts[option] ?: 0}") },
                        modifier = Modifier.testTag(moodMapChipTag(option.key))
                    )
                }
            }
        }

        if (days.isEmpty) {
            item(key = "empty") {
                EmptyCard(
                    title = "아직 견줄 날이 없습니다",
                    body = "홈에서 기분을 찍거나 보관함 행복 칸에 행복한 순간을 남기면, 그날들이 여기에 모입니다."
                )
            }
            return@LazyColumn
        }

        item(key = "summary") {
            HappySection(title = summaryTitle(report), modifier = Modifier.testTag(moodMapSummaryTag)) {
                Text(
                    text = "평소(기분이나 행복한 순간을 남긴 날) ${report.baseDayCount}일과 견줍니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!report.enoughDays) {
                    Text(
                        text = if (report.dates.size < MoodMap.MIN_DAYS) {
                            "아직 날이 적어요. 그런 날이 ${MoodMap.MIN_DAYS}일은 쌓여야 견줍니다."
                        } else {
                            "견줄 다른 날이 아직 적어요. 다른 날이 ${MoodMap.MIN_DAYS}일은 있어야 견줍니다."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag(moodMapFewDaysTag)
                    )
                } else if (report.more.isEmpty() && report.less.isEmpty()) {
                    Text("평소와 크게 다른 것은 없었습니다.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (report.more.isNotEmpty()) {
            item(key = "more") {
                HappySection(title = "그런 날 자주 한 것") {
                    FactorHeader()
                    report.more.forEach { FactorRow(it, up = true, modifier = Modifier.testTag(moodMapMoreTag(it.key))) }
                }
            }
        }
        if (report.less.isNotEmpty()) {
            item(key = "less") {
                HappySection(title = "그런 날 덜 한 것") {
                    FactorHeader()
                    report.less.forEach { FactorRow(it, up = false, modifier = Modifier.testTag(moodMapLessTag(it.key))) }
                }
            }
        }
        if (report.dates.isNotEmpty()) {
            item(key = "likes") {
                HappySection(title = "그날 순간에 있었던 좋아하는 것", modifier = Modifier.testTag(moodMapLikesTag)) {
                    if (report.likes.isEmpty()) {
                        Text(
                            text = "없음 — 행복한 순간에 좋아하는 것을 이어 두면 여기에 보입니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            report.likes.forEach { like ->
                                Text(
                                    text = "♡ ${like.name} ${like.days}일",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        if (report.enoughDays) {
            item(key = "ai") {
                if (aiEnabled) {
                    HappySection(title = "AI에게 물어보기") {
                        Text(
                            text = "지도에 보이는 이름과 숫자만 보냅니다. 날짜와 일기·순간의 글은 보내지 않고, 답은 저장하지 않습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        answer?.let { text ->
                            Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(moodMapAnswerTag))
                        }
                        askError?.let { text ->
                            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        Button(
                            onClick = {
                                asking = true
                                askError = null
                                scope.launch {
                                    onAsk(report)
                                        .onSuccess { answer = it }
                                        .onFailure { askError = it.message ?: "AI에게 묻지 못했습니다." }
                                    asking = false
                                }
                            },
                            enabled = !asking,
                            modifier = Modifier.testTag(moodMapAskTag)
                        ) {
                            if (asking) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Text(if (answer == null) "AI에게 물어보기" else "다시 묻기")
                            }
                        }
                    }
                } else {
                    Text(
                        text = "설정 → AI에서 '기분 지도를 AI에게 묻기'를 켜면 그런 날을 AI에게 짧게 물어볼 수 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(moodMapAiOffTag)
                    )
                }
            }
        }

        if (report.dates.isNotEmpty()) {
            item(key = "days-toggle") {
                TextButton(onClick = { showDays = !showDays }, modifier = Modifier.testTag(moodMapDaysToggleTag)) {
                    Text(if (showDays) "그 날들 접기 ▴" else "그 날들 보기 ▾ (${report.dates.size}일)")
                }
            }
            if (showDays) {
                item(key = "days") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        report.dates.take(DAYS_SHOWN).forEach { date ->
                            TextButton(onClick = { onOpenDay(date) }, modifier = Modifier.testTag(moodMapDayTag(date))) {
                                Text(date.format(DAY_FORMAT))
                            }
                        }
                    }
                    if (report.dates.size > DAYS_SHOWN) {
                        Text(
                            text = "앞선 ${report.dates.size - DAYS_SHOWN}일은 줄였습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun summaryTitle(report: MoodMapReport): String = when (report.pick) {
    MoodMapPick.Moment -> "♡ 행복한 순간을 남긴 날 · ${report.dates.size}일"
    is MoodMapPick.Mood -> "${report.pick.label}이 있었던 날 · ${report.dates.size}일"
}

@Composable
private fun FactorHeader() {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "",
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "그날 / 평소",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FactorRow(factor: MoodMapFactor, up: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = factor.label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${factor.days}일 ${MoodMap.percent(factor.rate)} / ${MoodMap.percent(factor.baseRate)} ${if (up) "↑" else "↓"}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (up) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { factor.rate.toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = if (up) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
    }
}

private const val DAYS_SHOWN = 60
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yy.M.d(E)", Locale.KOREAN)
