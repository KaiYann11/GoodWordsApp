package com.codex.appgoodwords.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.AttachmentCheckResult
import com.codex.appgoodwords.data.AttachmentProblem
import com.codex.appgoodwords.data.AttachmentShot
import com.codex.appgoodwords.data.SearchKind
import java.time.LocalDate
import kotlinx.coroutines.launch

internal const val attachmentCheckButtonTag = "attachment_check_button"
internal const val attachmentCheckSummaryTag = "attachment_check_summary"
internal fun attachmentCheckGroupTag(problem: AttachmentProblem) = "attachment_check_group_${problem.name}"
internal fun attachmentCheckRowTag(uri: String) = "attachment_check_row_$uri"

/** 까닭마다 몇 줄까지 늘어놓을지. 넘치면 "외 N개"로 줄입니다. */
private const val ROWS_PER_PROBLEM = 8

/**
 * 설정 → 사진 점검(사용자가 정함, 2026-12-14). 붙여 둔 첨부를 모두 열어 보고, 열리지 않는 것을 까닭별로 묶어 보여 줍니다.
 * 줄을 누르면 그 첨부가 붙은 기록으로 갑니다(사진 모아 보기와 같은 길).
 *
 * @param onCheck 점검. 넘기지 않으면 카드를 그리지 않습니다.
 * @param diaryLocked 일기가 잠겨 있으면 일기 제목을 보이지 않습니다.
 */
@Composable
internal fun AttachmentCheckCard(
    onCheck: (suspend () -> Result<AttachmentCheckResult>)?,
    onOpenSource: (AttachmentShot) -> Unit,
    diaryLocked: Boolean,
    modifier: Modifier = Modifier
) {
    if (onCheck == null) return
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AttachmentCheckResult?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("사진 점검", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "일기와 기록에 붙여 둔 사진·영상·소리가 이 휴대폰에서 열리는지 하나씩 확인합니다. 파일을 받거나 고치지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = {
                    running = true
                    failure = null
                    scope.launch {
                        val outcome = onCheck()
                        result = outcome.getOrNull()
                        failure = outcome.exceptionOrNull()?.let { it.message ?: "점검하지 못했습니다." }
                        running = false
                    }
                },
                enabled = !running,
                modifier = Modifier.testTag(attachmentCheckButtonTag)
            ) {
                if (running) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("  점검 중…")
                } else {
                    Text(if (result == null) "점검하기" else "다시 점검하기")
                }
            }
            failure?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            result?.let { checked ->
                AttachmentCheckResultView(result = checked, onOpenSource = onOpenSource, diaryLocked = diaryLocked)
            }
        }
    }
}

@Composable
private fun AttachmentCheckResultView(
    result: AttachmentCheckResult,
    onOpenSource: (AttachmentShot) -> Unit,
    diaryLocked: Boolean
) {
    Text(
        text = when {
            result.total == 0 -> "붙여 둔 첨부가 없습니다."
            result.problems.isEmpty() -> "첨부 ${result.total}개가 모두 열립니다."
            else -> "첨부 ${result.total}개 중 ${result.problems.size}개가 열리지 않습니다."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (result.problems.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag(attachmentCheckSummaryTag)
    )
    result.byProblem().forEach { (problem, shots) ->
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.testTag(attachmentCheckGroupTag(problem))
        ) {
            Text(
                text = "${problem.short} · ${shots.size}개",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error
            )
            Text(
                text = problem.detail + if (problem == AttachmentProblem.UNREACHABLE && result.skippedAfterUnreachable > 0) {
                    " (한 번 닿지 못해 나머지 ${result.skippedAfterUnreachable}개는 묻지 않았습니다.)"
                } else {
                    ""
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            shots.take(ROWS_PER_PROBLEM).forEach { shot ->
                Text(
                    text = "· ${attachmentCheckRowText(shot, diaryLocked)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenSource(shot) }
                        .padding(vertical = 4.dp)
                        .testTag(attachmentCheckRowTag(shot.uri))
                )
            }
            if (shots.size > ROWS_PER_PROBLEM) {
                Text(
                    text = "외 ${shots.size - ROWS_PER_PROBLEM}개",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** "11월 2일 일기 · 제목 (사진)". 올해가 아니면 해를 붙이고, 잠긴 일기는 제목을 숨깁니다. */
internal fun attachmentCheckRowText(shot: AttachmentShot, diaryLocked: Boolean, thisYear: Int = LocalDate.now().year): String {
    val where = when (shot.source) {
        SearchKind.DIARY -> "일기"
        SearchKind.TODO -> "할 일"
        SearchKind.HAPPY_MOMENT -> "행복한 순간"
        SearchKind.LIKE -> "좋아하는 것"
        else -> "보관함"
    }
    val label = if (shot.source == SearchKind.DIARY && diaryLocked) "잠긴 일기" else shot.label
    val year = if (shot.date.year != thisYear) "${shot.date.year}년 " else ""
    return "$year${shot.date.monthValue}월 ${shot.date.dayOfMonth}일 $where · $label (${shot.kind.label})"
}
