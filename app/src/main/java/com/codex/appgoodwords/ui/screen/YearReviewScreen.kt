package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.MoodMap
import com.codex.appgoodwords.data.YearReview
import com.codex.appgoodwords.data.YearReviewSource
import com.codex.appgoodwords.data.YearReviewSummary
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.launch

internal const val yearReviewListTag = "year_review_list"
internal const val yearReviewYearTag = "year_review_year"
internal const val yearReviewPrevTag = "year_review_prev"
internal const val yearReviewNextTag = "year_review_next"
internal const val yearReviewEmptyTag = "year_review_empty"
internal fun yearReviewSectionTag(key: String): String = "year_review_section_$key"
internal const val yearReviewAskTag = "year_review_ask"
internal const val yearReviewAnswerTag = "year_review_answer"
internal const val yearReviewAiOffTag = "year_review_ai_off"

/**
 * 올해 돌아보기(사용자가 고름, 2026-12-10 — 숫자 카드 + AI 한 해 편지는 설정 스위치). 한 해를 갈래마다 숫자로 보여 줍니다.
 * 셈은 [YearReview]이고, 숫자가 없는 갈래는 카드를 두지 않습니다 — 안 쓴 기능이 "0"으로 줄지어 있으면 탓하는 화면이 됩니다.
 *
 * ‹ ›로 기록이 있는 해를 오갑니다. 1월에 열면 막 끝난 지난해부터 보입니다([YearReview.defaultYear]).
 */
@Composable
fun YearReviewScreen(
    source: YearReviewSource,
    aiEnabled: Boolean,
    onAsk: suspend (YearReviewSummary) -> Result<String>,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now()
) {
    val years = remember(source, today) { YearReview.years(source, today) }
    var year by rememberSaveable { mutableStateOf(YearReview.defaultYear(today)) }
    val summary = remember(source, year) { YearReview.of(source, year) }
    // 답은 저장하지 않습니다. 해가 같고 남긴 날 수가 같을 때만 그대로 둡니다.
    var answer by rememberSaveable(year, summary.activeDays) { mutableStateOf<String?>(null) }
    var asking by remember(year) { mutableStateOf(false) }
    var askError by rememberSaveable(year) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val number = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag(yearReviewListTag),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "year") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { year -= 1 },
                    enabled = years.isNotEmpty() && year > years.first(),
                    modifier = Modifier.testTag(yearReviewPrevTag).semantics { contentDescription = "앞 해" }
                ) { Text("‹") }
                Text(
                    text = "${year}년 돌아보기",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).testTag(yearReviewYearTag)
                )
                TextButton(
                    onClick = { year += 1 },
                    enabled = years.isNotEmpty() && year < years.last(),
                    modifier = Modifier.testTag(yearReviewNextTag).semantics { contentDescription = "다음 해" }
                ) { Text("›") }
            }
        }

        if (summary.isEmpty) {
            item(key = "empty") {
                Box(modifier = Modifier.testTag(yearReviewEmptyTag)) {
                    EmptyCard(
                        title = "${year}년에는 남긴 기록이 없습니다",
                        body = "글귀를 읽거나 루틴을 밟고, 기분을 찍으면 한 해가 여기에 모입니다."
                    )
                }
            }
            return@LazyColumn
        }

        item(key = "days") {
            YearSection("days", "한 해") {
                YearLine("무엇이든 남긴 날 ${summary.activeDays}일")
            }
        }
        if (summary.quoteReads > 0) {
            item(key = "quotes") {
                YearSection("quotes", "📖 글귀") {
                    YearLine("읽음 ${number.format(summary.quoteReads)}번 · 읽은 글귀 ${summary.quotesRead}개")
                    summary.topQuote?.let { YearLine("가장 많이 읽은 글귀 '${it.label}' ${it.count}번", muted = true) }
                }
            }
        }
        if (summary.routineChecks > 0) {
            item(key = "routines") {
                YearSection("routines", "✅ 루틴") {
                    YearLine("실천 ${number.format(summary.routineChecks)}번 · 실천한 날 ${summary.routineDays}일")
                    summary.topRoutine?.let { YearLine("가장 많이 한 루틴 '${it.label}' ${it.count}번", muted = true) }
                    summary.longestRoutine?.let { YearLine("가장 길게 이어 간 루틴 '${it.label}' ${it.count}일 연속", muted = true) }
                }
            }
        }
        if (summary.booksFinished.isNotEmpty() || summary.readingDays > 0) {
            item(key = "books") {
                YearSection("books", "📚 책") {
                    YearLine("다 읽은 책 ${summary.booksFinished.size}권 · 책을 읽은 날 ${summary.readingDays}일")
                    if (summary.booksFinished.isNotEmpty()) {
                        YearLine(summary.booksFinished.joinToString(" · "), muted = true)
                    }
                }
            }
        }
        if (summary.totalSteps > 0 || summary.walkedDays > 0) {
            item(key = "walk") {
                YearSection("walk", "🚶 걷기") {
                    YearLine("걸음 ${number.format(summary.totalSteps)} · 걸은 날 ${summary.walkedDays}일")
                }
            }
        }
        if (summary.moodDays > 0 || summary.diaries > 0) {
            item(key = "mood") {
                YearSection("mood", "🙂 기분과 일기") {
                    YearLine("기분을 남긴 날 ${summary.moodDays}일 · 일기 ${summary.diaries}편")
                    summary.topMood?.let {
                        YearLine(
                            "가장 많던 기분 ${it.emoji} ${it.label} ${summary.topMoodDays}일(${MoodMap.percent(summary.topMoodShare)})",
                            muted = true
                        )
                    }
                }
            }
        }
        if (summary.moments > 0) {
            item(key = "happy") {
                YearSection("happy", "♡ 행복한 순간") {
                    YearLine("행복한 순간 ${summary.moments}개")
                    summary.topLike?.let { YearLine("가장 자주 함께한 좋아하는 것 '${it.label}' ${it.count}일", muted = true) }
                }
            }
        }
        if (summary.todosDone > 0) {
            item(key = "todos") {
                YearSection("todos", "☑ 할 일") {
                    YearLine("끝낸 할 일 ${summary.todosDone}개")
                }
            }
        }

        item(key = "ai") {
            if (!aiEnabled) {
                Text(
                    text = "설정 → AI에서 '올해 돌아보기를 AI에게 묻기'를 켜면, 이 숫자를 보고 AI가 짧은 편지를 써 줍니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(yearReviewAiOffTag)
                )
            } else {
                HappySection(title = "AI가 쓴 한 해 편지") {
                    Text(
                        text = "누를 때만 묻습니다. 위의 숫자와 이름만 보내고, 일기·순간의 글과 날짜는 보내지 않습니다. 답은 저장하지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    answer?.let {
                        Text(text = it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(yearReviewAnswerTag))
                    }
                    askError?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Button(
                        onClick = {
                            asking = true
                            askError = null
                            scope.launch {
                                onAsk(summary)
                                    .onSuccess { answer = it }
                                    .onFailure { askError = it.message ?: "AI에게 묻지 못했습니다." }
                                asking = false
                            }
                        },
                        enabled = !asking,
                        modifier = Modifier.testTag(yearReviewAskTag)
                    ) {
                        if (asking) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(if (answer == null) "AI에게 한 해 편지 받기" else "다시 받기")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearSection(key: String, title: String, content: @Composable () -> Unit) {
    HappySection(title = title, modifier = Modifier.testTag(yearReviewSectionTag(key)), content = content)
}

@Composable
private fun YearLine(text: String, muted: Boolean = false) {
    Text(
        text = text,
        style = if (muted) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    )
}
