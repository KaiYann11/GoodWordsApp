package com.codex.appgoodwords.ui.screen

import android.app.TimePickerDialog
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codex.appgoodwords.data.RoutineCategories
import com.codex.appgoodwords.data.RoutineCheckEntity
import com.codex.appgoodwords.data.RoutineDays
import com.codex.appgoodwords.data.RoutineDraft
import com.codex.appgoodwords.data.RoutineEntity
import com.codex.appgoodwords.data.RoutineMergeChoice
import com.codex.appgoodwords.data.RoutineMergeText
import com.codex.appgoodwords.data.RoutineMemoEntity
import com.codex.appgoodwords.data.RoutineOrder
import com.codex.appgoodwords.data.RoutineSchedule
import com.codex.appgoodwords.data.RoutineStatsCalculator
import com.codex.appgoodwords.data.RoutineStatsReport
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** 차례 옮기기 대화상자에서 [step]번째 자리를 가리키는 줄. 카드에도 같은 이름이 있어 태그로 짚습니다. */
internal fun routineMoveTargetTag(step: Int): String = "routine_move_target_$step"

/** 오늘 무엇을 볼지 고르는 거르개. 개수가 같이 적혀서 글자만으로는 짚기 어렵습니다. */
internal fun routineFilterTag(name: String): String = "routine_filter_$name"

/** 갈래 알약. null은 전체, 빈 문자열은 갈래 없음입니다. 갈래 이름이 무엇이든 서로 겹치지 않게 앞을 나눕니다. */
internal fun routineCategoryTag(category: String?): String = when (category) {
    null -> "routine_category_all"
    RoutineCategories.NONE -> "routine_category_none"
    else -> "routine_category_name_$category"
}

/** 고치기 창에서 이미 쓰는 갈래를 눌러 채우는 알약. */
internal fun routineCategorySuggestionTag(category: String): String = "routine_category_suggestion_$category"

/** 요일 알약. null은 전체입니다. 개수와 "(오늘)"이 같이 적혀서 글자만으로는 짚기 어렵습니다. */
internal fun routineDayTag(day: DayOfWeek?): String = "routine_day_${day?.name ?: "ALL"}"

/** 요일 알약 줄. 옆으로 밀리는 줄이라 화면 밖 알약은 굴려서 짚습니다. */
internal const val routineDayRowTag = "routine_day_row"

/** 요일 줄 위의 주 넘기기(‹ ›)와 보이는 줄의 이름(사용자가 정함, 2026-11-19 — 2026-11-23부터 오늘 가운데 줄). */
internal const val routineWeekPrevTag = "routine_week_prev"
internal const val routineWeekNextTag = "routine_week_next"
internal const val routineWeekLabelTag = "routine_week_label"

/** 카드에 적힌 정해 둔 시각. */
internal fun routineTimeTag(routineId: Long): String = "routine_time_$routineId"

/** 고치기 창의 요일 칸 하나. */
internal fun routineEditDayTag(day: DayOfWeek): String = "routine_edit_day_${day.name}"

/** 고치기 창의 매일·평일·주말. [name]은 "EVERY_DAY"·"WEEKDAYS"·"WEEKEND"입니다. */
internal fun routineEditPresetTag(name: String): String = "routine_edit_preset_$name"

/** 고치기 창의 상시·지정 시간과 시각 단추. */
internal const val routineEditAnytimeTag = "routine_edit_anytime"
internal const val routineEditTimedTag = "routine_edit_timed"
internal const val routineEditTimeTag = "routine_edit_time"

/** 요일 알약의 "전체". 고른 요일 이름 대신 저장합니다. */
private const val ALL_DAYS = "ALL"

/** 지정 시간을 처음 고를 때의 시각. 시계 창에서 바꿉니다. */
private const val DEFAULT_TIME_OF_DAY = 9 * 60

/** 쌓인 기록으로 들어가는 줄. 카드마다 하나씩 있어 글자만으로는 짚기 어렵습니다. */
internal fun routineStatsOpenTag(routineId: Long): String = "routine_stats_open_$routineId"

/** 고치기 창의 "다른 루틴과 합치기". */
internal const val routineMergeStartTag = "routine_merge_start"

/** 합칠 루틴 고르기 창의 한 줄. */
internal fun routineMergeCandidateTag(routineId: Long): String = "routine_merge_candidate_$routineId"

/** 합치기 창의 이름·메모 칸. */
internal const val routineMergeTitleTag = "routine_merge_title"
internal const val routineMergeNoteTag = "routine_merge_note"
internal const val routineMergeConfirmTag = "routine_merge_confirm"

/** 합치기 창의 고르기 알약. [field]는 "title"이나 "note"입니다. */
internal fun routineMergeChoiceTag(field: String, choice: RoutineMergeChoice): String =
    "routine_merge_${field}_${choice.name.lowercase()}"

/**
 * 추가 버튼·진행 카드·거르개. 목록은 이 뒤부터 시작합니다.
 *
 * 거르개는 요일 줄·안 한 것 줄·갈래 줄 셋이지만 한 자리에 둡니다. 갈래 줄은 갈래가 있을 때만 생겨서, 따로 두면 이 수가
 * 그때그때 달라져 검색에서 고른 루틴으로 굴려 줄 자리가 어긋납니다.
 */
private const val HEADER_ITEM_COUNT = 3

/**
 * 고른 날 무엇을 볼지 고르는 거르개. 요일 알약이 고른 날의 체크로 거릅니다 — 전체면 오늘입니다.
 *
 * 루틴이 서른 개가 넘으면 다 끝낸 것까지 함께 굴려야 남은 것을 찾을 수 있습니다.
 */
private enum class RoutineFilter(val label: String) {
    ALL("전체"),
    UNDONE("안 한 것"),
    DONE("한 것");

    fun matches(dayCount: Int): Boolean = when (this) {
        ALL -> true
        UNDONE -> dayCount == 0
        DONE -> dayCount > 0
    }
}

/**
 * 화면에 놓을 루틴 한 줄.
 *
 * [step]은 걸러 내기 전 온전한 줄에서의 차례입니다. 걸러 놓고 다시 세면 "안 한 것"만 볼 때
 * 3번이던 루틴이 1번으로 보여, 옮기기가 엉뚱한 자리를 가리킵니다.
 */
private data class RoutineRow(
    val routine: RoutineEntity,
    val step: Int,
    val canMoveUp: Boolean,
    val canMoveDown: Boolean
)

@Composable
fun RoutineScreen(
    routines: List<RoutineEntity>,
    todayCounts: Map<Long, Int>,
    memos: List<RoutineMemoEntity>,
    onSaveRoutine: (RoutineDraft) -> Unit,
    onDeleteRoutine: (RoutineEntity) -> Unit,
    /** 메모를 남기고 그날 한 번 한 것으로 셉니다. 날은 요일 알약으로 고른 날입니다(전체면 오늘). */
    onSaveMemo: (RoutineEntity, String, LocalDate) -> Unit,
    onDeleteMemo: (RoutineMemoEntity) -> Unit,
    /** 그날 한 번 했다고 적습니다. 날은 요일 알약으로 고른 날입니다 — 지난날이면 그날로 적힙니다(사용자가 정함, 2026-11-18). */
    onCheckRoutine: (RoutineEntity, LocalDate) -> Unit,
    /** 루틴을 한 칸 위(up=true)나 아래로 옮깁니다. */
    onMoveRoutine: (RoutineEntity, Boolean) -> Unit,
    /** 루틴을 그 자리(0부터)로 한 번에 옮깁니다. */
    onMoveRoutineTo: (RoutineEntity, Int) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 루틴마다 지금까지 쌓인 것([RoutineStatsCalculator]). 저장하지 않고 체크 기록에서 셉니다.
     *
     * 비어 있으면 카드에 기록 줄을 두지 않습니다 — 미리 보기나 시험처럼 기록이 없는 자리입니다.
     */
    stats: Map<Long, RoutineStatsReport> = emptyMap(),
    /** 그 루틴의 요일별·연속 기록을 펼칩니다. */
    onOpenStats: (RoutineEntity) -> Unit = {},
    /** 검색에서 고른 루틴. 그 자리로 굴려 주고 잠깐 강조합니다. */
    focusId: Long? = null,
    /** [merge]를 [keep]에 합칩니다. 이름과 메모는 합치기 창에서 고르거나 고친 것입니다. */
    onMergeRoutines: (keep: RoutineEntity, merge: RoutineEntity, title: String, note: String) -> Unit = { _, _, _, _ -> },
    /** 오늘. 요일 알약이 처음 고르는 날이고, 진행·다음 차례가 이날의 루틴만 셉니다. */
    today: LocalDate = LocalDate.now(),
    /**
     * 체크 기록. 요일 알약으로 고른 지난날의 회수를 여기서 셉니다 — 오늘 것은 [todayCounts]를 씁니다.
     * 비어 있으면 지난날은 모두 0회로 보입니다(미리 보기·시험).
     */
    checks: List<RoutineCheckEntity> = emptyList(),
    /** [checks]의 시각을 날짜로 바꿀 때 쓰는 시간대. */
    zoneId: ZoneId = ZoneId.systemDefault()
) {
    var editingRoutineId by rememberSaveable { mutableStateOf<Long?>(null) }
    // 합치기(사용자가 정함, 2026-11-02): 고치던 루틴이 남습니다. 고치기 창에서 고치던 이름·메모를 이어받아, 합치기 창의
    // "이것"으로 씁니다 — 고치다가 합치기를 눌러도 고친 글을 잃지 않습니다.
    var mergeKeepId by rememberSaveable { mutableStateOf<Long?>(null) }
    var mergeKeepTitle by rememberSaveable { mutableStateOf("") }
    var mergeKeepNote by rememberSaveable { mutableStateOf("") }
    var mergePartnerId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showDeleteRoutineId by rememberSaveable { mutableStateOf<Long?>(null) }
    var memoRoutineId by rememberSaveable { mutableStateOf<Long?>(null) }
    var movingRoutineId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingRoutine = routines.firstOrNull { it.id == editingRoutineId }
    val deletingRoutine = routines.firstOrNull { it.id == showDeleteRoutineId }
    val memoRoutine = routines.firstOrNull { it.id == memoRoutineId }
    val movingRoutine = routines.firstOrNull { it.id == movingRoutineId }
    val mergeKeep = routines.firstOrNull { it.id == mergeKeepId }
    val mergePartner = routines.firstOrNull { it.id == mergePartnerId && it.id != mergeKeepId }
    val memosByRoutine = memos.groupBy { it.routineId }
    // 하루를 밟는 차례입니다. 수행한 것을 아래로 내리지 않습니다. 자리가 움직이면 어디까지 했는지
    // 눈으로 짚기 어렵고, 사용자가 정한 순서라는 약속도 깨집니다.
    val sortedRoutines = RoutineOrder.sorted(routines)

    // 요일 알약. null이면 오늘을 따릅니다 — 자정을 넘겨 열어 둬도 새 오늘로 넘어갑니다. [ALL_DAYS]면 전체입니다.
    var pickedDay by rememberSaveable { mutableStateOf<String?>(null) }
    // 요일 줄이 보이는 자리(사용자가 정함, 2026-11-19·23). 0이 오늘을 가운데 둔 줄, -1이 그보다 이레 앞 줄입니다. 0보다
    // 앞으로는 가지 않습니다.
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    val selectedDay: DayOfWeek? = when (pickedDay) {
        null -> today.dayOfWeek
        ALL_DAYS -> null
        else -> DayOfWeek.valueOf(pickedDay!!)
    }
    // 알약이 가리키는 날(사용자가 정함, 2026-11-23 — "오늘 기준으로 앞뒤 요일"): 보이는 줄(오늘 앞 사흘·오늘·뒤 사흘)의 그
    // 요일입니다. 오늘 앞 날은 그날 체크를 따르고 수행 +1이 그날로 적힙니다(2026-11-18). 오늘 뒤 날은 아직 오지 않은 날이라
    // 회수가 모두 0이고 적을 수 없습니다 — 지난주 같은 요일의 기록이 거기 비치지 않습니다(2026-11-19). 전체는 오늘입니다.
    val rowStart = RoutineDays.rowStart(today, weekOffset)
    fun dateOf(day: DayOfWeek?): LocalDate = day?.let { RoutineDays.dateIn(rowStart, it) } ?: today
    val viewDate = dateOf(selectedDay)
    val viewingPast = viewDate.isBefore(today)
    val viewingUpcoming = viewDate.isAfter(today)
    // 보이는 줄에서 오늘 앞의 날들. 오늘은 [todayCounts]를 쓰고, 앞날은 셀 것이 없습니다.
    val pastCounts = remember(checks, rowStart, today, zoneId) {
        val rowEnd = rowStart.plusDays(6)
        val lastPast = today.minusDays(1)
        RoutineDays.countsByDate(checks, rowStart, if (rowEnd.isBefore(lastPast)) rowEnd else lastPast, zoneId)
    }
    fun countsOn(date: LocalDate): Map<Long, Int> = when {
        date == today -> todayCounts
        date.isAfter(today) -> emptyMap()
        else -> pastCounts[date].orEmpty()
    }
    val viewCounts = countsOn(viewDate)
    // 줄을 넘겨도 고른 요일은 그대로 둡니다 — 목요일을 보다 ‹를 누르면 이레 앞 목요일입니다. 전체였으면 오늘 요일로 옮깁니다.
    fun moveWeek(delta: Int) {
        val keep = selectedDay ?: today.dayOfWeek
        val target = (weekOffset + delta).coerceAtMost(0)
        weekOffset = target
        pickedDay = if (target == 0 && keep == today.dayOfWeek) null else keep.name
    }
    fun onDay(routine: RoutineEntity, day: DayOfWeek?): Boolean = day == null || RoutineSchedule.isOn(routine.weekdays, day)

    // 그날 요일에 하는 루틴(사용자가 정함, 2026-11-17). 진행은 이 줄만 셉니다 — 오늘이면 홈·위젯과 같습니다.
    val dayRoutines = sortedRoutines.filter { RoutineSchedule.isOn(it, viewDate) }
    // 위에서부터 아직 오늘 하지 않은 첫 루틴이 지금 할 차례입니다. 지난날과 앞날에는 차례가 없습니다.
    val nextRoutine = if (viewDate != today) null else dayRoutines.firstOrNull { (viewCounts[it.id] ?: 0) == 0 }
    val nextRoutineId = nextRoutine?.id
    val doneCount = dayRoutines.count { (viewCounts[it.id] ?: 0) > 0 }

    var selectedFilter by rememberSaveable { mutableStateOf(RoutineFilter.ALL.name) }
    val currentFilter = RoutineFilter.valueOf(selectedFilter)
    val categories = remember(sortedRoutines) { RoutineCategories.ordered(sortedRoutines) }
    // null이면 전체입니다. 고른 갈래가 사라지면(이름을 바꾸거나 그 루틴을 지움) 전체로 봅니다.
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    val currentCategory = selectedCategory?.takeIf { it in categories }
    val rows = remember(sortedRoutines, viewCounts, currentFilter, currentCategory, selectedDay) {
        sortedRoutines
            .mapIndexed { index, routine ->
                RoutineRow(
                    routine = routine,
                    step = index + 1,
                    canMoveUp = index > 0,
                    canMoveDown = index < sortedRoutines.lastIndex
                )
            }
            .filter { row ->
                onDay(row.routine, selectedDay) &&
                    currentFilter.matches(viewCounts[row.routine.id] ?: 0) &&
                    RoutineCategories.matches(row.routine, currentCategory)
            }
    }

    // 검색이나 알람에서 고른 루틴이 지금 거르개에 걸려 안 보이면, 찾아 놓고도 빈 화면을 보게 됩니다.
    // 오늘 하는 루틴이면 오늘에 두고, 아니면 요일을 전체로 엽니다.
    LaunchedEffect(focusId, currentFilter, currentCategory, selectedDay, sortedRoutines) {
        val focused = sortedRoutines.firstOrNull { it.id == focusId }
        if (focused != null && rows.none { it.routine.id == focusId }) {
            selectedFilter = RoutineFilter.ALL.name
            selectedCategory = null
            weekOffset = 0
            pickedDay = if (RoutineSchedule.isOn(focused, today)) null else ALL_DAYS
        }
    }

    if (editingRoutineId != null) {
        RoutineEditorDialog(
            initialDraft = editingRoutine?.let(RoutineDraft::fromRoutine) ?: RoutineDraft(),
            knownCategories = RoutineCategories.names(sortedRoutines),
            onDismiss = { editingRoutineId = null },
            onSave = { draft ->
                onSaveRoutine(draft)
                editingRoutineId = null
            },
            // 있던 루틴을 고칠 때만, 합칠 다른 루틴이 있을 때만 둡니다.
            onMerge = editingRoutine?.takeIf { routines.size > 1 }?.let { routine ->
                { title, note ->
                    mergeKeepId = routine.id
                    mergeKeepTitle = title
                    mergeKeepNote = note
                    mergePartnerId = null
                    editingRoutineId = null
                }
            }
        )
    }

    if (mergeKeep != null && mergePartner == null) {
        RoutineMergePickerDialog(
            keepTitle = mergeKeepTitle.ifBlank { mergeKeep.title },
            candidates = sortedRoutines.filter { it.id != mergeKeep.id },
            stats = stats,
            onPick = { mergePartnerId = it.id },
            onDismiss = { mergeKeepId = null }
        )
    }

    if (mergeKeep != null && mergePartner != null) {
        RoutineMergeDialog(
            keepTitle = mergeKeepTitle.ifBlank { mergeKeep.title },
            keepNote = mergeKeepNote,
            partner = mergePartner,
            keepChecks = stats[mergeKeep.id]?.totalChecks ?: 0,
            partnerChecks = stats[mergePartner.id]?.totalChecks ?: 0,
            keepMemos = memosByRoutine[mergeKeep.id]?.size ?: 0,
            partnerMemos = memosByRoutine[mergePartner.id]?.size ?: 0,
            onDismiss = {
                mergeKeepId = null
                mergePartnerId = null
            },
            onMerge = { title, note ->
                onMergeRoutines(mergeKeep, mergePartner, title, note)
                mergeKeepId = null
                mergePartnerId = null
            }
        )
    }

    if (deletingRoutine != null) {
        AlertDialog(
            onDismissRequest = { showDeleteRoutineId = null },
            title = { Text("루틴 삭제") },
            text = { Text("'${deletingRoutine.title}' 루틴을 삭제할까요? 오늘까지의 수행 이력도 함께 삭제됩니다.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteRoutine(deletingRoutine)
                        showDeleteRoutineId = null
                    }
                ) {
                    Text("삭제")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteRoutineId = null }) {
                    Text("취소")
                }
            }
        )
    }

    if (movingRoutine != null) {
        RoutineMoveDialog(
            routine = movingRoutine,
            ordered = sortedRoutines,
            onDismiss = { movingRoutineId = null },
            onMoveTo = { targetIndex ->
                onMoveRoutineTo(movingRoutine, targetIndex)
                movingRoutineId = null
            }
        )
    }

    if (memoRoutine != null) {
        RoutineMemoDialog(
            routine = memoRoutine,
            memos = memosByRoutine[memoRoutine.id].orEmpty(),
            onDismiss = { memoRoutineId = null },
            onSaveMemo = { body -> onSaveMemo(memoRoutine, body, viewDate) },
            onDeleteMemo = onDeleteMemo,
            pastDay = viewDate.takeIf { viewingPast },
            upcomingDay = viewDate.takeIf { viewingUpcoming }
        )
    }

    val listState = rememberLazyListState()
    // 추가 버튼·진행 카드·거르개를 지나야 루틴 목록이 시작합니다.
    val focusIndex = remember(focusId, rows) {
        rows.indexOfFirst { it.routine.id == focusId }.takeIf { it >= 0 }?.plus(HEADER_ITEM_COUNT)
    }
    ScrollToFocus(listState = listState, index = focusIndex, key = focusId)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Button(
                onClick = { editingRoutineId = 0L },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = null
                )
                Text("루틴 추가")
            }
        }

        if (routines.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "등록된 루틴이 없습니다.",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "반복해서 수행할 일을 추가하면 오늘 수행 횟수를 누적할 수 있습니다. " +
                                "추가한 순서대로 위에서 아래로 밟고, 화살표로 차례를 바꿀 수 있습니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                RoutineProgressCard(
                    doneCount = doneCount,
                    totalCount = dayRoutines.size,
                    nextRoutine = nextRoutine,
                    restDay = dayRoutines.isEmpty(),
                    pastDay = viewDate.takeIf { viewingPast },
                    upcomingDay = viewDate.takeIf { viewingUpcoming }
                )
            }

            // 세 줄은 함께 걸립니다. 알약의 숫자는 눌렀을 때 보일 줄 수입니다 — 다른 줄에서 고른 것까지 셉니다.
            // 그러지 않으면 "공부 11"을 눌렀는데 셋만 보여, 나머지가 어디 갔는지 찾게 됩니다.
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // 주 넘기기(사용자가 정함, 2026-11-19). ‹는 줄을 이레 앞으로 옮기고, ›는 오늘 가운데 줄까지만 돌아옵니다 —
                    // 앞날은 오늘 뒤 사흘만 미리 봅니다(2026-11-23).
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { moveWeek(-1) },
                            modifier = Modifier.testTag(routineWeekPrevTag)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                contentDescription = "이전 주"
                            )
                        }
                        Text(
                            text = RoutineDays.rowLabel(rowStart, today),
                            modifier = Modifier
                                .weight(1f)
                                .testTag(routineWeekLabelTag),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        IconButton(
                            onClick = { moveWeek(1) },
                            enabled = weekOffset < 0,
                            modifier = Modifier.testTag(routineWeekNextTag)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                contentDescription = "다음 주"
                            )
                        }
                    }
                    // 요일 줄(사용자가 정함, 2026-11-17). 처음에는 오늘이 골라져 있습니다. 오늘을 가운데 두고 날짜 차례로
                    // 늘어놓습니다(2026-11-23) — 왼쪽 사흘은 지난날, 오른쪽 사흘은 아직 오지 않은 날이라 요일 차례가 날마다 한
                    // 칸씩 돕니다. 알약 아랫줄은 그 알약이 맡은 날입니다. 이레씩 넘긴 줄도 요일 차례는 같습니다.
                    val dayOptions: List<DayOfWeek?> =
                        listOf<DayOfWeek?>(null) + RoutineDays.rowDays(rowStart).map { it.dayOfWeek }
                    val dayRowState = rememberLazyListState(
                        initialFirstVisibleItemIndex = (dayOptions.indexOf(today.dayOfWeek) - 2).coerceAtLeast(0)
                    )
                    LazyRow(
                        state = dayRowState,
                        modifier = Modifier.testTag(routineDayRowTag),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(dayOptions) { day ->
                            val date = dateOf(day)
                            val dayCounts = countsOn(date)
                            CountFilterPill(
                                title = if (day == null) "전체" else RoutineSchedule.shortLabel(day),
                                subtitle = when {
                                    day == null -> "모든 요일"
                                    date == today -> "오늘"
                                    else -> "${date.dayOfMonth}일"
                                },
                                count = sortedRoutines.count { routine ->
                                    onDay(routine, day) &&
                                        RoutineCategories.matches(routine, currentCategory) &&
                                        currentFilter.matches(dayCounts[routine.id] ?: 0)
                                },
                                selected = selectedDay == day,
                                onClick = {
                                    if (day == null) {
                                        // 전체는 오늘로 셉니다. 다른 줄을 보고 있었으면 오늘 가운데 줄로 돌아옵니다.
                                        weekOffset = 0
                                        pickedDay = ALL_DAYS
                                    } else {
                                        pickedDay = if (weekOffset == 0 && day == today.dayOfWeek) null else day.name
                                    }
                                },
                                modifier = Modifier.testTag(routineDayTag(day))
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(RoutineFilter.entries) { filter ->
                            CountFilterPill(
                                title = filter.label,
                                count = sortedRoutines.count { routine ->
                                    onDay(routine, selectedDay) &&
                                        RoutineCategories.matches(routine, currentCategory) &&
                                        filter.matches(viewCounts[routine.id] ?: 0)
                                },
                                selected = currentFilter == filter,
                                onClick = { selectedFilter = filter.name },
                                modifier = Modifier.testTag(routineFilterTag(filter.name))
                            )
                        }
                    }
                    if (categories.isNotEmpty()) {
                        val inView = sortedRoutines.filter {
                            onDay(it, selectedDay) && currentFilter.matches(viewCounts[it.id] ?: 0)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            item {
                                CountFilterPill(
                                    title = "전체",
                                    count = inView.size,
                                    selected = currentCategory == null,
                                    onClick = { selectedCategory = null },
                                    modifier = Modifier.testTag(routineCategoryTag(null))
                                )
                            }
                            items(categories) { category ->
                                CountFilterPill(
                                    title = RoutineCategories.label(category),
                                    count = inView.count { RoutineCategories.matches(it, category) },
                                    selected = currentCategory == category,
                                    onClick = { selectedCategory = category },
                                    modifier = Modifier.testTag(routineCategoryTag(category))
                                )
                            }
                        }
                    }
                }
            }

            if (rows.isEmpty()) {
                // 갈래까지 골라 비었으면 어느 갈래 이야기인지 함께 적습니다.
                val scope = when (currentCategory) {
                    null -> ""
                    RoutineCategories.NONE -> "갈래 없는 "
                    else -> "'$currentCategory' "
                }
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 그 요일에 하는 루틴이 아예 없으면 거르개 이야기보다 먼저 그렇게 말합니다. 쉬는 날에 "안 한 것"을 골라
                            // 두었다고 "모두 밟았습니다"라고 하면 사실이 아닙니다.
                            val noneThatDay = sortedRoutines.none {
                                onDay(it, selectedDay) && RoutineCategories.matches(it, currentCategory)
                            }
                            Text(
                                text = when {
                                    noneThatDay && selectedDay != null && viewDate == today ->
                                        "오늘 하는 ${scope}루틴이 없습니다."
                                    noneThatDay && selectedDay != null ->
                                        "${RoutineSchedule.shortLabel(selectedDay)}요일에 하는 ${scope}루틴이 없습니다."
                                    noneThatDay -> "${scope}루틴이 없습니다."
                                    currentFilter == RoutineFilter.UNDONE ->
                                        "${RoutineDays.spoken(viewDate, today)} ${scope}루틴을 모두 밟았습니다."
                                    currentFilter == RoutineFilter.DONE && viewingUpcoming ->
                                        "아직 오지 않은 날이라 밟은 ${scope}루틴이 없습니다."
                                    currentFilter == RoutineFilter.DONE && viewingPast ->
                                        "${RoutineDays.label(viewDate)}에 밟은 ${scope}루틴이 없습니다."
                                    currentFilter == RoutineFilter.DONE -> "아직 밟은 ${scope}루틴이 없습니다."
                                    else -> "${scope}루틴이 없습니다."
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "전체를 누르면 다시 다 보입니다.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(rows, key = { row -> row.routine.id }) { row ->
                    RoutineCard(
                        routine = row.routine,
                        step = row.step,
                        isNext = row.routine.id == nextRoutineId,
                        canMoveUp = row.canMoveUp,
                        canMoveDown = row.canMoveDown,
                        focused = row.routine.id == focusId,
                        focusKey = focusId,
                        dayCount = viewCounts[row.routine.id] ?: 0,
                        dayLabel = if (viewDate == today) "오늘" else "${viewDate.dayOfMonth}일",
                        canCheck = !viewingUpcoming,
                        stats = stats[row.routine.id],
                        onOpenStats = { onOpenStats(row.routine) },
                        memoCount = memosByRoutine[row.routine.id]?.size ?: 0,
                        latestMemo = memosByRoutine[row.routine.id]?.maxByOrNull { it.createdAt },
                        onOpenMemos = { memoRoutineId = row.routine.id },
                        onCheckRoutine = { routine -> onCheckRoutine(routine, viewDate) },
                        onMoveRoutine = onMoveRoutine,
                        onOpenMove = { movingRoutineId = row.routine.id },
                        onEditRoutine = { editingRoutineId = row.routine.id },
                        onDeleteRoutine = { showDeleteRoutineId = row.routine.id }
                    )
                }
            }
        }
    }
}

/**
 * 오늘(또는 요일 알약으로 고른 날) 어디까지 왔는지.
 *
 * 개수만 적으면 "여덟 개 중 셋"이 얼마만큼인지 머리로 셈해야 합니다. 막대를 함께 둡니다.
 * 다 끝낸 날에는 남은 것을 세지 않고 끝났다고만 말합니다. 다그치지 않는 것이 이 앱의 규칙입니다.
 *
 * 지난날을 볼 때는 카드 빛깔과 제목("16일(월) 진행")을 바꿔, 수행 +1이 그날로 적힌다는 것을 눈에 띄게 합니다.
 * 오늘 뒤 날(사용자가 정함, 2026-11-19 — 요일 줄의 오른쪽 사흘)은 "20일(금) · 할 루틴 5개"만 적고 막대를 두지 않습니다 —
 * 아직 오지 않은 날의 0%는 못 한 날처럼 보입니다.
 */
@Composable
private fun RoutineProgressCard(
    doneCount: Int,
    totalCount: Int,
    nextRoutine: RoutineEntity?,
    /** 루틴은 있지만 그날 요일에 하는 것이 없는 날. */
    restDay: Boolean = false,
    /** 요일 알약으로 고른 지난날. 오늘이면 null입니다. */
    pastDay: LocalDate? = null,
    /** 요일 알약으로 고른 오늘 뒤 날. 오늘이나 지난날이면 null입니다. */
    upcomingDay: LocalDate? = null
) {
    val ratio = if (totalCount > 0) doneCount.toFloat() / totalCount else 0f
    val animatedRatio by animateFloatAsState(targetValue = ratio, label = "routineProgress")
    val percent = (ratio * 100).roundToInt()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = when {
            upcomingDay != null -> CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            pastDay != null -> CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            else -> CardDefaults.cardColors()
        }
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = when {
                        upcomingDay != null -> RoutineDays.label(upcomingDay)
                        pastDay != null -> "${RoutineDays.label(pastDay)} 진행"
                        else -> "오늘 진행"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (upcomingDay == null || !restDay) {
                    Text(
                        text = if (upcomingDay != null) "할 루틴 ${totalCount}개" else "$doneCount / $totalCount · $percent%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (upcomingDay == null) {
                LinearProgressIndicator(
                    progress = { animatedRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
            }

            Text(
                text = when {
                    restDay && (pastDay != null || upcomingDay != null) -> "그날 요일에 하는 루틴이 없습니다."
                    restDay -> "오늘 요일에 하는 루틴이 없습니다."
                    upcomingDay != null -> "아직 오지 않은 날 · 그날 와서 적습니다."
                    totalCount == 0 -> "루틴을 추가하면 여기에 오늘 진행이 보입니다."
                    pastDay != null -> "지난날 기록 중 · +1은 ${pastDay.dayOfMonth}일로 적힙니다."
                    nextRoutine == null -> "오늘 몫을 다 밟았습니다."
                    else -> "다음 차례: ${nextRoutine.title}"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun RoutineCalendarCard(
    routines: List<RoutineEntity>,
    checks: List<RoutineCheckEntity>,
    selectedMonthText: String,
    selectedDateText: String,
    onMonthChanged: (YearMonth, LocalDate) -> Unit,
    onDateSelected: (LocalDate) -> Unit
) {
    val today = LocalDate.now()
    val currentMonth = YearMonth.from(today)
    val selectedMonth = runCatching { YearMonth.parse(selectedMonthText) }.getOrDefault(currentMonth)
    val selectedDate = runCatching { LocalDate.parse(selectedDateText) }.getOrDefault(
        if (selectedMonth == currentMonth) today else selectedMonth.atDay(1)
    )
    val monthStats = buildRoutineMonthStats(
        routines = routines,
        checks = checks,
        month = selectedMonth
    )
    val selectedChecks = checksForDate(checks, selectedDate)
    val rateText = if (monthStats.totalSlots > 0) {
        "${monthStats.ratePercent}%"
    } else {
        "-"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val target = selectedMonth.minusMonths(1)
                        onMonthChanged(target, target.atDay(1))
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("이전")
                }
                Column(
                    modifier = Modifier.weight(1.8f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "${selectedMonth.year}년 ${selectedMonth.monthValue}월",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "달성률 $rateText (${monthStats.completedSlots}/${monthStats.totalSlots})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                OutlinedButton(
                    onClick = {
                        val target = selectedMonth.plusMonths(1)
                        val targetDate = if (target == currentMonth) today else target.atDay(1)
                        onMonthChanged(target, targetDate)
                    },
                    enabled = selectedMonth.isBefore(currentMonth),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("다음")
                }
            }

            RoutineCalendarGrid(
                days = monthStats.days,
                selectedDate = selectedDate,
                onDateSelected = onDateSelected
            )

            RoutineSelectedDayHistory(
                date = selectedDate,
                checks = selectedChecks
            )
        }
    }
}

@Composable
private fun RoutineCalendarGrid(
    days: List<RoutineCalendarDay>,
    selectedDate: LocalDate,
    onDateSelected: (LocalDate) -> Unit
) {
    // 첫날 앞의 빈칸도 머리글과 같은 차례(월요일부터, 2026-11-19)로 셉니다. 따로 셈하면 머리글과 날짜가 한 칸씩 어긋납니다.
    val firstOffset = days.firstOrNull()?.date?.dayOfWeek?.let { RoutineStatsCalculator.WEEK_ORDER.indexOf(it) } ?: 0
    val cells = List(firstOffset) { null } + days
    val paddedCells = cells + List((7 - cells.size % 7) % 7) { null }
    // 요일 이름과 차례는 한 곳에서 정합니다. 통계 화면의 막대와 달력 머리글이 어긋나면
    // 같은 요일을 두 화면에서 다른 자리로 보게 됩니다.
    val weekLabels = RoutineStatsCalculator.WEEK_ORDER.map(::weekdayLabel)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            weekLabels.forEach { label ->
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        paddedCells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 72.dp)
                        )
                    } else {
                        RoutineCalendarDayCell(
                            day = day,
                            selected = day.date == selectedDate,
                            onClick = { onDateSelected(day.date) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutineCalendarDayCell(
    day: RoutineCalendarDay,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val completedAll = day.total > 0 && day.completed >= day.total
    val completedSome = day.completed > 0
    val containerColor = when {
        completedAll -> MaterialTheme.colorScheme.primaryContainer
        completedSome -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.surface
    }
    val border = if (selected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }

    Card(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = day.date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (day.total > 0) "${day.completed}/${day.total}" else "-",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
            if (day.checkCount > day.completed) {
                Text(
                    text = "${day.checkCount}회",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun RoutineSelectedDayHistory(
    date: LocalDate,
    checks: List<RoutineCheckEntity>
) {
    val grouped = checks
        .groupBy { it.routineId }
        .values
        .sortedBy { group -> group.firstOrNull()?.routineTitle.orEmpty() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "${date.format(DateTimeFormatter.ofPattern("M월 d일"))} 기록",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        if (grouped.isEmpty()) {
            Text(
                text = "수행 기록이 없습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            grouped.forEach { group ->
                val title = group.firstOrNull()?.routineTitle.orEmpty().ifBlank { "삭제된 루틴" }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${group.size}회",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun RoutineCard(
    routine: RoutineEntity,
    /** 화면에 보이는 차례. 1부터 셉니다. */
    step: Int,
    /** 오늘 아직 하지 않은 것 중 맨 위인지. */
    isNext: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    /** 요일 알약으로 고른 날(전체면 오늘) 몇 번 했는지. */
    dayCount: Int,
    /** 그날을 부르는 말. "오늘"이나 "16일"입니다. */
    dayLabel: String,
    /** 지금까지 쌓인 것. 한 번도 밟지 않았거나 아직 셈하지 않았으면 null입니다. */
    stats: RoutineStatsReport?,
    onOpenStats: () -> Unit,
    memoCount: Int,
    latestMemo: RoutineMemoEntity?,
    onOpenMemos: () -> Unit,
    onCheckRoutine: (RoutineEntity) -> Unit,
    onMoveRoutine: (RoutineEntity, Boolean) -> Unit,
    /** 차례를 한 번에 옮기는 대화상자를 엽니다. */
    onOpenMove: () -> Unit,
    onEditRoutine: () -> Unit,
    onDeleteRoutine: () -> Unit,
    focused: Boolean = false,
    focusKey: Any? = null,
    /** 수행 +1을 누를 수 있는지. 요일 알약으로 고른 날이 아직 오지 않은 날이면 막습니다(사용자가 정함, 2026-11-19). */
    canCheck: Boolean = true
) {
    val checkedToday = dayCount > 0
    val haptics = rememberHaptics()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .focusHighlight(focused = focused, key = focusKey),
        colors = CardDefaults.cardColors(
            containerColor = if (checkedToday) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.62f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = if (checkedToday) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f))
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RoutineOrderControls(
                    step = step,
                    canMoveUp = canMoveUp,
                    canMoveDown = canMoveDown,
                    onMoveUp = { onMoveRoutine(routine, true) },
                    onMoveDown = { onMoveRoutine(routine, false) },
                    onOpenMove = onOpenMove
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isNext) {
                        Text(
                            text = "다음 차례",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = routine.title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (checkedToday) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        // 지정 시간 루틴만 시각을 적습니다. 상시는 적지 않습니다 — 대부분이 상시라 줄마다 같은 글자가 됩니다.
                        if (routine.timeOfDay != null) {
                            Text(
                                text = RoutineSchedule.clockText(routine.timeOfDay),
                                modifier = Modifier.testTag(routineTimeTag(routine.id)),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    // 매일 하는 루틴에는 적지 않습니다. 요일을 고른 것만 어느 날인지 보입니다.
                    if (RoutineSchedule.normalized(routine.weekdays) != RoutineSchedule.EVERY_DAY) {
                        Text(
                            text = RoutineSchedule.daysLabel(routine.weekdays),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (routine.note.isNotBlank()) {
                        Text(
                            text = routine.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (routine.category.isNotBlank()) {
                        Text(
                            text = routine.category,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (routine.sourceContentSyncId.isNotBlank()) {
                        // 어디서 비롯됐는지 적어 둡니다. 위의 메모가 그 글귀 본문입니다.
                        Text(
                            text = "글귀에서 뽑음",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (latestMemo != null) {
                        Text(
                            text = "최근 메모: ${latestMemo.body}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(onClick = onEditRoutine) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "루틴 수정"
                    )
                }
                IconButton(onClick = onDeleteRoutine) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "루틴 삭제"
                    )
                }
            }

            // 쌓인 것이 있을 때만 둡니다. 0만 적힌 줄은 알려 주는 것이 없습니다.
            if (stats != null && !stats.isEmpty) {
                RoutineStatsRow(report = stats, routineId = routine.id, onOpen = onOpenStats)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$dayLabel $dayCount 회",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (checkedToday) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = when {
                            checkedToday -> "$dayLabel 수행됨 · ${if (routine.reminderEnabled) "알림 포함" else "알림 제외"}"
                            routine.reminderEnabled -> "알림 포함"
                            else -> "알림 제외"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onOpenMemos,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("메모 $memoCount")
                }
                // 수행 +1을 누를 때마다 단추 자리에서 빛이 한 번 터집니다(은은한 빛과 깊이, 2026-11-27).
                var burstCount by remember { mutableIntStateOf(0) }
                Button(
                    // 기록이 남는 일이라 손에 한 번 닿게 합니다. 그날(보통 오늘) 한 일이 하나 늘어납니다.
                    onClick = {
                        haptics.commit()
                        burstCount += 1
                        onCheckRoutine(routine)
                    },
                    enabled = canCheck,
                    modifier = Modifier
                        .weight(1f)
                        .burst(trigger = burstCount, color = MaterialTheme.colorScheme.secondary)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null
                    )
                    Text("수행 +1")
                }
            }
        }
    }
}

/**
 * 쌓아 온 것을 카드 안에서 바로 보여 주는 줄.
 *
 * 며칠째 이어 오고 있는지가 보이지 않으면, 하루 거른 날 그만두기 쉽습니다. 줄을 그대로
 * 눌러 요일별 기록으로 들어갑니다 — 버튼을 또 늘리면 카드가 버튼밭이 되고 정작 자주 쓰는
 * "수행 +1"이 묻힙니다(책 카드의 진도 줄과 같은 방식).
 *
 * **한 번도 밟지 않은 루틴에는 이 줄을 두지 않습니다.** 0만 적힌 줄은 알려 주는 것이 없습니다.
 */
@Composable
private fun RoutineStatsRow(
    report: RoutineStatsReport,
    routineId: Long,
    onOpen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(role = Role.Button, onClick = onOpen)
            .testTag(routineStatsOpenTag(routineId))
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (report.currentStreakDays > 0) {
            Text(
                text = "${report.currentStreakDays}일 연속",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            // 끊긴 날수를 "0일 연속"이라고 적지 않습니다. 세어 보여 주면 다그치는 말이 됩니다.
            text = if (report.currentStreakDays > 0) {
                "· 모두 ${report.totalChecks}회"
            } else {
                "실천한 날 ${report.doneDays}일 · 모두 ${report.totalChecks}회"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "기록 보기",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * 차례 번호와 위·아래 화살표.
 *
 * 번호를 화살표 사이에 두어, 어느 쪽을 누르면 몇 번째가 되는지 눈으로 바로 잡히게 합니다.
 * 맨 위·맨 아래에서는 해당 화살표를 꺼 두어 눌러도 아무 일이 없는 상태를 만들지 않습니다.
 *
 * 번호 자체는 누를 수 있습니다. 화살표는 한 칸씩이라, 서른 번째를 맨 위로 올리려면
 * 스물아홉 번을 눌러야 하기 때문입니다.
 */
@Composable
private fun RoutineOrderControls(
    step: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onOpenMove: () -> Unit
) {
    // 화살표와 번호를 붙여 두어야 셋이 한 덩어리로 보입니다. 사이를 벌리면 번호가 따로 떠 보입니다.
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowUp,
                contentDescription = "$step 번째 루틴을 앞으로"
            )
        }
        // 눌러 볼 만한 것으로 보이도록 옅은 알약을 깔았습니다. 맨 숫자는 그냥 표시로 읽힙니다.
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            contentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clickable(onClick = onOpenMove)
                .semantics { contentDescription = "$step 번째. 차례 옮기기" }
        ) {
            Text(
                text = step.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = "$step 번째 루틴을 뒤로"
            )
        }
    }
}

/**
 * 차례를 한 번에 옮기는 대화상자.
 *
 * 화살표만으로는 먼 자리로 가기 어렵습니다. 맨 위·맨 아래는 버튼 하나로,
 * 그 사이는 지금 줄에서 자리를 짚어 고릅니다. 몇 번째가 될지 이름을 보며 고를 수 있어
 * 숫자만 적어 넣는 것보다 헷갈리지 않습니다.
 */
@Composable
private fun RoutineMoveDialog(
    routine: RoutineEntity,
    ordered: List<RoutineEntity>,
    onDismiss: () -> Unit,
    onMoveTo: (Int) -> Unit
) {
    val currentIndex = ordered.indexOfFirst { it.id == routine.id }
    // 지금 자리가 보이는 곳에서 목록을 엽니다. 서른 개가 넘으면 어디였는지 찾기부터 해야 합니다.
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("차례 옮기기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = routine.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onMoveTo(0) },
                        enabled = currentIndex > 0,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("맨 위로")
                    }
                    OutlinedButton(
                        onClick = { onMoveTo(RoutineOrder.LAST_INDEX) },
                        enabled = currentIndex >= 0 && currentIndex < ordered.lastIndex,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("맨 아래로")
                    }
                }
                Text(
                    text = "또는 옮길 자리를 누르세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = 300.dp)
                ) {
                    itemsIndexed(ordered, key = { _, item -> item.id }) { index, item ->
                        RoutineMoveTargetRow(
                            step = index + 1,
                            title = item.title,
                            isCurrent = item.id == routine.id,
                            onClick = { onMoveTo(index) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("닫기")
            }
        }
    )
}

@Composable
private fun RoutineMoveTargetRow(
    step: Int,
    title: String,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(routineMoveTargetTag(step))
            // 지금 자리를 눌러도 달라지는 것이 없어 눌리지 않게 둡니다.
            .clickable(enabled = !isCurrent, onClick = onClick)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = step.toString(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isCurrent) {
            Text(
                text = "지금 자리",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RoutineMemoDialog(
    routine: RoutineEntity,
    memos: List<RoutineMemoEntity>,
    onDismiss: () -> Unit,
    onSaveMemo: (String) -> Unit,
    onDeleteMemo: (RoutineMemoEntity) -> Unit,
    /** 요일 알약으로 고른 지난날. 메모를 남기면 그날 한 번 한 것으로 셉니다. */
    pastDay: LocalDate? = null,
    /**
     * 요일 알약으로 고른 오늘 뒤 날(사용자가 정함, 2026-11-19). 메모를 남기면 그날 한 번 한 것으로 세는데 그날이 아직
     * 오지 않았으므로, 쓰는 칸 없이 지난 메모만 보여 줍니다.
     */
    upcomingDay: LocalDate? = null
) {
    var memoText by rememberSaveable(routine.id) { mutableStateOf("") }
    val sortedMemos = memos.sortedByDescending { it.createdAt }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${routine.title} 메모") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (upcomingDay != null) {
                    Text(
                        text = "아직 오지 않은 날입니다. 메모는 그날 와서 남깁니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    if (pastDay != null) {
                        Text(
                            text = "저장하면 ${RoutineDays.label(pastDay)}에 한 번 한 것으로 셉니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedTextField(
                        value = memoText,
                        onValueChange = { memoText = it },
                        modifier = Modifier.fillMaxWidth().longTextBox(),
                        label = { Text("메모 기록") },
                        minLines = 3
                    )
                    Button(
                        onClick = {
                            onSaveMemo(memoText)
                            memoText = ""
                        },
                        enabled = memoText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("메모 저장")
                    }
                }

                if (sortedMemos.isEmpty()) {
                    Text(
                        text = "아직 메모가 없습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(sortedMemos, key = { it.id }) { memo ->
                            RoutineMemoRow(
                                memo = memo,
                                onDeleteMemo = onDeleteMemo
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("닫기")
            }
        }
    )
}

@Composable
private fun RoutineMemoRow(
    memo: RoutineMemoEntity,
    onDeleteMemo: (RoutineMemoEntity) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = memo.body,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = formatMemoTime(memo.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onDeleteMemo(memo) }) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "메모 삭제"
                )
            }
        }
    }
}

/**
 * 루틴을 만들고 고치는 창.
 *
 * [knownCategories]는 이미 쓰는 갈래입니다. 서른 개 넘는 루틴에 갈래를 붙일 때 매번 같은 말을 손으로 치면
 * 느리고, 한 글자만 달라도(`공부`/`공부하기`) 알약이 둘로 갈라집니다. 눌러서 채우게 둡니다.
 */
@Composable
private fun RoutineEditorDialog(
    initialDraft: RoutineDraft,
    knownCategories: List<String>,
    onDismiss: () -> Unit,
    onSave: (RoutineDraft) -> Unit,
    /** 고치던 이름·메모를 들고 합치기로 넘어갑니다. null이면 단추를 두지 않습니다. */
    onMerge: ((title: String, note: String) -> Unit)? = null
) {
    var title by rememberSaveable(initialDraft.id) { mutableStateOf(initialDraft.title) }
    var note by rememberSaveable(initialDraft.id) { mutableStateOf(initialDraft.note) }
    var category by rememberSaveable(initialDraft.id) { mutableStateOf(initialDraft.category) }
    var reminderEnabled by rememberSaveable(initialDraft.id) {
        mutableStateOf(initialDraft.reminderEnabled)
    }
    // 요일과 시각(사용자가 정함, 2026-11-17). 새 루틴은 매일·상시로 시작합니다.
    var weekdays by rememberSaveable(initialDraft.id) {
        mutableStateOf(initialDraft.weekdays and RoutineSchedule.EVERY_DAY)
    }
    var timeOfDay by rememberSaveable(initialDraft.id) { mutableStateOf(initialDraft.timeOfDay) }
    val context = LocalContext.current
    val noDay = weekdays == 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialDraft.id == 0L) "루틴 추가" else "루틴 수정")
        },
        text = {
            // 요일·시각이 더해져 작은 화면에서는 넘칩니다. 창 안에서 굴립니다.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("루틴 이름") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("메모") },
                    minLines = 2
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("카테고리") },
                    supportingText = { Text("루틴 탭에서 이 갈래끼리 묶어 볼 수 있습니다.") },
                    singleLine = true
                )
                if (knownCategories.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(knownCategories) { known ->
                            FilterChip(
                                selected = category.trim() == known,
                                onClick = { category = known },
                                label = { Text(known) },
                                modifier = Modifier.testTag(routineCategorySuggestionTag(known))
                            )
                        }
                    }
                }
                Text(text = "요일", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RoutineStatsCalculator.WEEK_ORDER.forEach { day ->
                        RoutineDayToggle(
                            label = RoutineSchedule.shortLabel(day),
                            checked = weekdays and RoutineSchedule.bit(day) != 0,
                            onToggle = { weekdays = RoutineSchedule.toggled(weekdays, day) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag(routineEditDayTag(day))
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple("EVERY_DAY", "매일", RoutineSchedule.EVERY_DAY),
                        Triple("WEEKDAYS", "평일", RoutineSchedule.WEEKDAYS),
                        Triple("WEEKEND", "주말", RoutineSchedule.WEEKEND)
                    ).forEach { (name, label, mask) ->
                        FilterChip(
                            selected = weekdays == mask,
                            onClick = { weekdays = mask },
                            label = { Text(label) },
                            modifier = Modifier.testTag(routineEditPresetTag(name))
                        )
                    }
                }
                if (noDay) {
                    Text(
                        text = "요일을 하나 이상 고르세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(text = "언제", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = timeOfDay == null,
                        onClick = { timeOfDay = null },
                        label = { Text("상시") },
                        modifier = Modifier.testTag(routineEditAnytimeTag)
                    )
                    FilterChip(
                        selected = timeOfDay != null,
                        onClick = { if (timeOfDay == null) timeOfDay = DEFAULT_TIME_OF_DAY },
                        label = { Text("지정 시간") },
                        modifier = Modifier.testTag(routineEditTimedTag)
                    )
                }
                val pickedTime = timeOfDay
                if (pickedTime != null) {
                    OutlinedButton(
                        onClick = {
                            // 할 일 알람과 같은 시계 창입니다(24시간).
                            TimePickerDialog(
                                context,
                                { _, hour, minute -> timeOfDay = hour * 60 + minute },
                                pickedTime / 60,
                                pickedTime % 60,
                                true
                            ).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(routineEditTimeTag)
                    ) {
                        Text("알람 ${RoutineSchedule.clockText(pickedTime)}")
                    }
                    Text(
                        text = "30분 전에 알리고, 시각이 지나도 안 했으면 1시간마다 세 번까지 다시 알립니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("주기 알림에 포함")
                    Switch(
                        checked = reminderEnabled,
                        onCheckedChange = { reminderEnabled = it }
                    )
                }
                if (onMerge != null) {
                    // 비슷한 루틴이 둘로 갈라져 기록도 둘로 나뉜 때 씁니다. 이 루틴이 남습니다.
                    TextButton(
                        onClick = { onMerge(title, note) },
                        modifier = Modifier.testTag(routineMergeStartTag)
                    ) {
                        Text("다른 루틴과 합치기")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initialDraft.copy(
                            title = title,
                            note = note,
                            category = category,
                            reminderEnabled = reminderEnabled,
                            weekdays = weekdays,
                            timeOfDay = timeOfDay
                        )
                    )
                },
                // 요일이 하나도 없으면 어느 날에도 보이지 않습니다. 저장하지 않습니다.
                enabled = title.isNotBlank() && !noDay
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        }
    )
}

/**
 * 고치기 창의 요일 한 칸. 켠 요일은 채워 보입니다.
 *
 * 일곱 칸이 창 너비를 나눠 가집니다 — 고정 크기로 두면 좁은 휴대폰에서 토요일이 창 밖으로 밀립니다.
 */
@Composable
private fun RoutineDayToggle(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
            )
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() }),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 합칠 루틴을 고릅니다. 고친 루틴(남는 쪽)은 빠져 있습니다.
 *
 * 서른 개 넘는 루틴에서 찾으려면 갈래로 거를 수 있어야 합니다(루틴 탭의 갈래 알약과 같은 규칙). 줄마다 쌓인 체크 수를
 * 함께 보여, 어느 쪽 기록이 많은지 보고 고르게 합니다.
 */
@Composable
private fun RoutineMergePickerDialog(
    keepTitle: String,
    candidates: List<RoutineEntity>,
    stats: Map<Long, RoutineStatsReport>,
    onPick: (RoutineEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val categories = RoutineCategories.ordered(candidates)
    val shown = candidates.filter { RoutineCategories.matches(it, category) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("어느 루틴을 합칠까요?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "고른 루틴의 체크와 메모를 '$keepTitle'에 모읍니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (categories.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = category == null, onClick = { category = null }, label = { Text("전체") })
                        }
                        items(categories) { name ->
                            FilterChip(
                                selected = category == name,
                                onClick = { category = name },
                                label = { Text(RoutineCategories.label(name)) }
                            )
                        }
                    }
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.id }) { routine ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onPick(routine) }
                                .testTag(routineMergeCandidateTag(routine.id))
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = routine.title,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "체크 ${stats[routine.id]?.totalChecks ?: 0}회",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

/**
 * 두 루틴을 합치는 창(사용자가 정함, 2026-11-02).
 *
 * 이름과 메모는 칸마다 이것(고치던 루틴)·그것(고른 루틴)·둘 다 중에 고르고, 고른 글을 그대로 고칠 수 있습니다. 손으로
 * 고치면 알약은 꺼집니다 — 어느 것도 아닌 글이기 때문입니다. 이름은 고치던 루틴의 것, 메모는 둘 다로 시작합니다(메모는
 * 이어 붙여도 잃는 것이 없습니다). 체크와 메모 이력은 모두 남는 루틴으로 모입니다.
 */
@Composable
private fun RoutineMergeDialog(
    keepTitle: String,
    keepNote: String,
    partner: RoutineEntity,
    keepChecks: Int,
    partnerChecks: Int,
    keepMemos: Int,
    partnerMemos: Int,
    onDismiss: () -> Unit,
    onMerge: (title: String, note: String) -> Unit
) {
    fun titleOf(choice: RoutineMergeChoice) = RoutineMergeText.title(choice, keepTitle, partner.title)
    fun noteOf(choice: RoutineMergeChoice) = RoutineMergeText.note(choice, keepNote, partner.note)

    var titleChoice by rememberSaveable(partner.id) { mutableStateOf<RoutineMergeChoice?>(RoutineMergeChoice.THIS) }
    var title by rememberSaveable(partner.id) { mutableStateOf(titleOf(RoutineMergeChoice.THIS)) }
    var noteChoice by rememberSaveable(partner.id) { mutableStateOf<RoutineMergeChoice?>(RoutineMergeChoice.BOTH) }
    var note by rememberSaveable(partner.id) { mutableStateOf(noteOf(RoutineMergeChoice.BOTH)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("루틴 합치기") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "이것: $keepTitle\n그것: ${partner.title}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text("이름", style = MaterialTheme.typography.labelLarge)
                MergeChoiceRow(field = "title", selected = titleChoice) { choice ->
                    titleChoice = choice
                    title = titleOf(choice)
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { typed ->
                        title = typed
                        titleChoice = RoutineMergeChoice.entries.firstOrNull { titleOf(it) == typed.trim() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(routineMergeTitleTag),
                    label = { Text("합친 이름") },
                    singleLine = true
                )
                Text("메모", style = MaterialTheme.typography.labelLarge)
                MergeChoiceRow(field = "note", selected = noteChoice) { choice ->
                    noteChoice = choice
                    note = noteOf(choice)
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { typed ->
                        note = typed
                        noteChoice = RoutineMergeChoice.entries.firstOrNull { noteOf(it) == typed.trim() }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .longTextBox()
                        .testTag(routineMergeNoteTag),
                    label = { Text("합친 메모") },
                    minLines = 3
                )
                Text(
                    text = "체크 ${keepChecks + partnerChecks}회(${keepChecks}+${partnerChecks})·메모 ${keepMemos + partnerMemos}개를 " +
                        "한 루틴에 모읍니다. '${partner.title}' 루틴은 목록에서 사라지고 되돌릴 수 없습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onMerge(title, note) },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag(routineMergeConfirmTag)
            ) {
                Text("합치기")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
private fun MergeChoiceRow(field: String, selected: RoutineMergeChoice?, onSelect: (RoutineMergeChoice) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoutineMergeChoice.entries.forEach { choice ->
            FilterChip(
                selected = selected == choice,
                onClick = { onSelect(choice) },
                label = {
                    Text(
                        when (choice) {
                            RoutineMergeChoice.THIS -> "이것"
                            RoutineMergeChoice.THAT -> "그것"
                            RoutineMergeChoice.BOTH -> "둘 다"
                        }
                    )
                },
                modifier = Modifier.testTag(routineMergeChoiceTag(field, choice))
            )
        }
    }
}

private fun formatMemoTime(timestamp: Long): String {
    return Instant.ofEpochMilli(timestamp)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
}

private data class RoutineCalendarDay(
    val date: LocalDate,
    val completed: Int,
    val total: Int,
    val checkCount: Int
)

private data class RoutineMonthStats(
    val days: List<RoutineCalendarDay>,
    val completedSlots: Int,
    val totalSlots: Int
) {
    val ratePercent: Int
        get() = if (totalSlots == 0) 0 else ((completedSlots * 100.0) / totalSlots).toInt()
}

private fun buildRoutineMonthStats(
    routines: List<RoutineEntity>,
    checks: List<RoutineCheckEntity>,
    month: YearMonth
): RoutineMonthStats {
    val today = LocalDate.now()
    val days = (1..month.lengthOfMonth()).map { day ->
        val date = month.atDay(day)
        if (date.isAfter(today)) {
            RoutineCalendarDay(
                date = date,
                completed = 0,
                total = 0,
                checkCount = 0
            )
        } else {
            val checksForDay = checksForDate(checks, date)
            val checkedRoutineIds = checksForDay.map { it.routineId }.toSet()
            val activeRoutineIds = routines
                .filter { routine -> routine.createdAt <= endOfDayMillis(date) }
                .map { it.id }
                .toSet()
            val totalRoutineIds = activeRoutineIds + checkedRoutineIds

            RoutineCalendarDay(
                date = date,
                completed = checkedRoutineIds.size,
                total = totalRoutineIds.size,
                checkCount = checksForDay.size
            )
        }
    }

    return RoutineMonthStats(
        days = days,
        completedSlots = days.sumOf { it.completed },
        totalSlots = days.sumOf { it.total }
    )
}

private fun checksForDate(
    checks: List<RoutineCheckEntity>,
    date: LocalDate
): List<RoutineCheckEntity> {
    val start = startOfDayMillis(date)
    val end = endOfDayMillis(date)
    return checks.filter { it.checkedAt in start..end }
}

private fun startOfDayMillis(date: LocalDate): Long {
    return date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

private fun endOfDayMillis(date: LocalDate): Long {
    return date.plusDays(1)
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli() - 1
}
