package com.codex.appgoodwords.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.codex.appgoodwords.data.AppDatabase
import com.codex.appgoodwords.data.DiaryMood
import com.codex.appgoodwords.data.MoodLogEntity
import com.codex.appgoodwords.data.RoutineCheckEntity
import com.codex.appgoodwords.data.RoutineEntity
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * 위젯이 기록을 지켜보는지(2026-12-10, 1.37.2). 'AI에게 말하기'·알림·동기화는 모두 표에 적으므로, 표가 바뀌면 다시 그리는지만
 * 보면 됩니다. 위젯 대신 몇 번 불렸는지를 셉니다. 메모리 DB만 씁니다.
 */
class WidgetRefresherTest {
    private lateinit var database: AppDatabase
    private val mood = AtomicInteger()
    private val routine = AtomicInteger()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun aMoodSavedAnywhereRedrawsTheMoodWidgetOnly() {
        runBlocking {
            val watching = launch(Dispatchers.Default) { watch() }
            // 앱이 뜰 때 한 번씩 그립니다(자정을 넘긴 위젯도 맞게).
            waitUntil { mood.get() == 1 && routine.get() == 1 }

            database.moodLogDao().insert(MoodLogEntity(entryDate = LocalDate.now().toString(), mood = DiaryMood.GOOD.name))

            waitUntil { mood.get() == 2 }
            delay(SETTLE * 4)
            assertEquals(1, routine.get())
            watching.cancel()
        }
    }

    @Test
    fun aRoutineCheckRedrawsTheRoutineWidget() {
        runBlocking {
            val watching = launch(Dispatchers.Default) { watch() }
            waitUntil { routine.get() == 1 }

            val id = database.routineDao().insert(RoutineEntity(title = "물 한 잔"))
            waitUntil { routine.get() == 2 }
            database.routineCheckDao().insert(RoutineCheckEntity(routineId = id, routineTitle = "물 한 잔"))

            waitUntil { routine.get() == 3 }
            delay(SETTLE * 4)
            assertEquals(1, mood.get())
            watching.cancel()
        }
    }

    @Test
    fun aBurstOfWritesRedrawsOnce() {
        runBlocking {
            val watching = launch(Dispatchers.Default) { watch() }
            waitUntil { mood.get() == 1 }

            // 동기화 병합처럼 잇달아 적어도 위젯은 한 번만 그립니다.
            repeat(5) { index ->
                database.moodLogDao().insert(
                    MoodLogEntity(entryDate = LocalDate.now().toString(), mood = DiaryMood.GOOD.name, createdAt = index.toLong())
                )
            }

            waitUntil { mood.get() >= 2 }
            delay(SETTLE * 4)
            assertEquals(2, mood.get())
            watching.cancel()
        }
    }

    private suspend fun watch() {
        WidgetRefresher.watch(
            database = database,
            refreshMood = { mood.incrementAndGet() },
            refreshRoutine = { routine.incrementAndGet() },
            settleMillis = SETTLE
        )
    }

    private suspend fun waitUntil(condition: () -> Boolean) {
        withTimeout(5_000) {
            while (!condition()) delay(20)
        }
    }

    private companion object {
        const val SETTLE = 150L
    }
}
