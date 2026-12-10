package com.codex.appgoodwords.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.codex.appgoodwords.data.AppDatabase
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 기분·루틴 위젯을 기록이 바뀌는 대로 다시 그립니다(2026-12-10, 1.37.2).
 *
 * 전에는 앱의 기분 카드로 찍을 때만 기분 위젯을 다시 그렸고, 루틴 위젯은 위젯에서 누를 때만 다시 그렸습니다. 'AI에게 말하기'로
 * 찍은 기분, 앱·알림에서 한 루틴 체크, 동기화로 들어온 기록은 위젯의 30분 갱신(`updatePeriodMillis`)까지 늦게 보였습니다.
 * 이제는 표를 지켜봅니다 — 어느 길로 바뀌었든 한자리에서 잡습니다(루틴 알람 [com.codex.appgoodwords.work.RoutineAlarm.watch]와
 * 같은 방식).
 *
 * 앱이 떠 있는 동안만 지켜봅니다(앱 프로세스의 `applicationScope`). 배경 동기화도 같은 프로세스에서 돌아 함께 잡힙니다.
 * 위젯을 놓지 않았으면 `updateAll`은 할 일이 없어 곧바로 끝납니다. 처음 한 번은 앱이 뜰 때 그려, 자정을 넘긴 위젯도 맞춥니다.
 */
object WidgetRefresher {
    private const val TAG = "WidgetRefresher"

    /** 쓰기가 몰려도(동기화 병합) 한 번만 그리도록 잠깐 기다립니다. */
    internal const val SETTLE_MILLIS = 400L

    suspend fun watch(context: Context, database: AppDatabase) {
        watch(
            database = database,
            refreshMood = { MoodWidget().updateAll(context) },
            refreshRoutine = { RoutineWidget().updateAll(context) }
        )
    }

    /** 다시 그리는 일을 바깥에서 받습니다. 시험은 위젯 없이 몇 번 불렸는지만 셉니다. */
    internal suspend fun watch(
        database: AppDatabase,
        refreshMood: suspend () -> Unit,
        refreshRoutine: suspend () -> Unit,
        settleMillis: Long = SETTLE_MILLIS
    ) = coroutineScope {
        // 오늘 것만 그리지만 하루 넉넉히 앞에서부터 봅니다(앱이 자정을 넘겨 떠 있어도 오늘이 빠지지 않게).
        val since = LocalDate.now().minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        launch {
            database.moodLogDao().observeAll().refreshOnChange("기분", settleMillis, refreshMood)
        }
        launch {
            combine(database.routineDao().observeAll(), database.routineCheckDao().observeSince(since)) { routines, checks ->
                routines to checks
            }.refreshOnChange("루틴", settleMillis, refreshRoutine)
        }
    }

    private suspend fun <T> Flow<T>.refreshOnChange(name: String, settleMillis: Long, refresh: suspend () -> Unit) {
        distinctUntilChanged()
            // 앱 전체에 걸린 흐름이라 여기서 던지면 앱이 죽습니다. 위젯이 30분 늦는 편이 낫습니다.
            .catch { error -> Log.w(TAG, "$name 위젯을 지켜보지 못했습니다.", error) }
            .collectLatest {
                delay(settleMillis)
                try {
                    refresh()
                } catch (error: CancellationException) {
                    throw error // 새 기록이 들어와 다시 그리러 갑니다.
                } catch (error: Exception) {
                    Log.w(TAG, "$name 위젯을 다시 그리지 못했습니다.", error)
                }
            }
    }
}
