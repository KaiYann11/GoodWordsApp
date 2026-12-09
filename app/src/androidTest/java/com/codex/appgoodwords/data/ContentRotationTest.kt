package com.codex.appgoodwords.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 노출 순환 쿼리는 손으로 쓴 SQL이라 실제 SQLite에서만 검증됩니다.
 * 여기가 깨지면 어떤 항목은 영영 노출되지 않으므로 순환 보장을 직접 확인합니다.
 */
class ContentRotationTest {
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AppRepository(
            database = database,
            contentItemDao = database.contentItemDao(),
            exposureEventDao = database.exposureEventDao(),
            routineDao = database.routineDao(),
            routineCheckDao = database.routineCheckDao(),
            routineMemoDao = database.routineMemoDao(),
            contentMemoDao = database.contentMemoDao(),
            linkMetadataFetcher = LinkMetadataFetcher(),
            deletionDao = database.deletionDao()
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun privateCollectionsAreNeverSurfacedAsQuotes() = runBlocking {
        for (type in listOf(ContentType.INBOX, ContentType.MEMO, ContentType.IDEA, ContentType.CONCEPT)) {
            database.contentItemDao().insert(ContentItemEntity(type = type, title = type.name, body = "내용"))
        }
        assertNull(pick(poolSize = 5))
        val quote = insertItem("정리한 글귀")
        assertEquals(quote, pick(poolSize = 5)?.id)
    }

    @Test
    fun pick_prefersNeverSurfacedItem() = runBlocking {
        val shown = insertItem("이미 노출됨", lastSurfacedAt = 1_000L)
        val neverShown = insertItem("한 번도 노출 안 됨")

        val picked = pick(poolSize = 1)

        assertEquals(neverShown, picked?.id)
    }

    @Test
    fun pick_prefersOldestSurfacedWhenAllSeen() = runBlocking {
        val oldest = insertItem("가장 오래됨", lastSurfacedAt = 1_000L)
        insertItem("중간", lastSurfacedAt = 2_000L)
        insertItem("가장 최근", lastSurfacedAt = 3_000L)

        val picked = pick(poolSize = 1)

        assertEquals(oldest, picked?.id)
    }

    @Test
    fun recordContentSurfaced_updatesRotationMarker() = runBlocking {
        val id = insertItem("항목")
        val item = database.contentItemDao().getById(id)!!

        repository.recordContentSurfaced(item, ExposureTrigger.MANUAL_REFRESH)

        val updated = database.contentItemDao().getById(id)!!
        assertNotNull("노출 시각이 항목에 기록되어야 합니다.", updated.lastSurfacedAt)
    }

    @Test
    fun rotation_survivesHistoryDeletion() = runBlocking {
        // 이력 조인으로 순환을 판단하면 사용자가 이력을 지웠을 때 순환이 초기화된다.
        val first = insertItem("먼저 노출")
        val second = insertItem("나중 노출")
        // 어느 항목이 뽑히는지에 기대지 않도록 두 항목을 직접 노출시킨다.
        listOf(first, second).forEach { id ->
            repository.recordContentSurfaced(
                item = database.contentItemDao().getById(id)!!,
                trigger = ExposureTrigger.MANUAL_REFRESH
            )
        }

        val eventIds = database.exposureEventDao().getAll().map { it.id }
        repository.deleteExposureEvents(eventIds)

        assertTrue("이력이 지워져야 합니다.", database.exposureEventDao().getAll().isEmpty())
        val firstItem = database.contentItemDao().getById(first)!!
        val secondItem = database.contentItemDao().getById(second)!!
        assertNotNull("이력을 지워도 순환 기준은 남아야 합니다.", firstItem.lastSurfacedAt)
        assertNotNull("이력을 지워도 순환 기준은 남아야 합니다.", secondItem.lastSurfacedAt)
    }

    @Test
    fun pick_respectsCategoryFilter() = runBlocking {
        insertItem("다른 카테고리", category = "건강")
        val target = insertItem("맞는 카테고리", category = "동기부여")

        val picked = database.contentItemDao().pickLeastRecentlySurfaced(category = "동기부여", poolSize = 5)

        assertEquals(target, picked?.id)
    }

    @Test
    fun pick_returnsNullWhenNoItemMatches() = runBlocking {
        insertItem("항목", category = "건강")

        val picked = database.contentItemDao().pickLeastRecentlySurfaced(category = "없는카테고리", poolSize = 5)

        assertNull(picked)
    }

    @Test
    fun pick_staysWithinCandidatePool() = runBlocking {
        // 오래된 순으로 5개까지만 후보에 들어가므로 6번째로 오래된 항목은 뽑히면 안 된다.
        val ids = (1..6).map { index -> insertItem("항목 $index", lastSurfacedAt = index * 1_000L) }
        val excluded = ids.last()

        repeat(40) {
            val picked = pick(poolSize = AppRepository.SURFACE_POOL_SIZE)
            assertNotNull(picked)
            assertTrue("후보 밖 항목이 뽑혔습니다.", picked!!.id != excluded)
        }
    }

    @Test
    fun repeatedPicks_withPoolSizeOne_cycleThroughEveryItemExactlyOnce() = runBlocking {
        val ids = (1..8).map { index -> insertItem("항목 $index") }.toSet()

        // 후보를 1개로 좁히면 무작위 요소가 사라져 순환이 그대로 드러난다.
        val seen = mutableSetOf<Long>()
        var surfacedAt = 10_000L
        repeat(ids.size) {
            val picked = pick(poolSize = 1)
            assertNotNull(picked)
            val pickedId = picked!!.id
            seen += pickedId
            database.contentItemDao().markSurfaced(pickedId, surfacedAt)
            surfacedAt += 1_000L
        }

        assertEquals("한 바퀴에 모든 항목이 정확히 한 번씩 노출되어야 합니다.", ids, seen)
    }

    @Test
    fun repeatedPicks_eventuallySurfaceEveryItem() = runBlocking {
        val ids = (1..8).map { index -> insertItem("항목 $index") }.toSet()

        // 실제 후보 수에서는 무작위가 섞이지만, 오래 안 나온 항목은 계속 후보에 남으므로
        // 굶는 항목 없이 전부 노출되어야 한다.
        val seen = mutableSetOf<Long>()
        repeat(80) {
            val item = repository.pickFeaturedContent(
                category = "",
                trigger = ExposureTrigger.MANUAL_REFRESH
            )
            assertNotNull(item)
            seen += item!!.id
        }

        assertEquals("반복 노출에서 빠지는 항목이 없어야 합니다.", ids, seen)
    }

    @Test
    fun nextNeverRepeatsTheQuoteOnScreenWhenThereAreOthers() = runBlocking {
        // 글귀가 후보 수보다 적으면 방금 본 것도 후보에 듭니다. "다음 글귀"를 눌렀는데 같은 것이 나오면 안 됩니다.
        val shown = insertItem("지금 보는 것")
        val others = setOf(insertItem("다른 것 1"), insertItem("다른 것 2"))

        repeat(30) {
            val item = repository.pickFeaturedContent(
                category = "",
                trigger = ExposureTrigger.MANUAL_REFRESH,
                excludedId = shown
            )
            assertTrue("지금 보는 글귀가 다시 뽑혔습니다.", item!!.id in others)
        }
    }

    @Test
    fun aSingleQuoteIsStillShown() = runBlocking {
        // 하나뿐이면 그것이라도 보여 줍니다. 빼고 나니 없다고 빈 칸을 두지 않습니다.
        val only = insertItem("하나뿐")

        val item = repository.pickFeaturedContent(
            category = "",
            trigger = ExposureTrigger.MANUAL_REFRESH,
            excludedId = only
        )

        assertEquals(only, item?.id)
    }

    @Test
    fun aQuoteSetToStopIsNeverSurfacedButStaysInTheLibrary() = runBlocking {
        // 그만 보기(사용자가 정함, 2026-12-09)는 홈·위젯·알림이 함께 쓰는 이 고르기에서 빠집니다. 보관함에서는 지우지 않습니다.
        val stopped = insertItem("그만 볼 글귀", rotation = QuoteRotation.OFF)
        val kept = insertItem("계속 볼 글귀", lastSurfacedAt = 5_000L)

        repeat(30) {
            assertEquals(kept, repository.pickFeaturedContent(category = "", trigger = ExposureTrigger.MANUAL_REFRESH)?.id)
        }
        assertNotNull(database.contentItemDao().getById(stopped))
        // 그만 본 것뿐이면 아무것도 고르지 않습니다(빈 카드) — "하나뿐이면 그것이라도"에 걸려 다시 나오면 안 됩니다.
        database.contentItemDao().updateRotation(kept, QuoteRotation.OFF, 6_000L)
        assertNull(repository.pickFeaturedContent(category = "", trigger = ExposureTrigger.MANUAL_REFRESH, excludedId = kept))
    }

    @Test
    fun moreComesAboutTwiceAsOftenAndLessAboutHalf() = runBlocking {
        // 후보를 하나로 좁혀 무작위를 빼고, 고른 때를 기준 시각으로 넘겨 한 줄씩 돌립니다. 보통 넷·더 자주 하나·덜 자주 하나.
        val normal = (1..4).map { index -> insertItem("보통 $index") }
        val more = insertItem("더 자주", rotation = QuoteRotation.MORE)
        val less = insertItem("덜 자주", rotation = QuoteRotation.LESS)
        val stopped = insertItem("그만 보기", rotation = QuoteRotation.OFF)
        val counts = mutableMapOf<Long, Int>()
        var now = 10_000L
        repeat(120) {
            now += 1_000L
            val picked = database.contentItemDao().pickLeastRecentlySurfaced(category = "", poolSize = 1, now = now)!!
            counts[picked.id] = (counts[picked.id] ?: 0) + 1
            database.contentItemDao().markSurfaced(picked.id, now)
        }
        val normalAverage = normal.sumOf { counts[it] ?: 0 } / normal.size.toDouble()
        val moreCount = counts[more] ?: 0
        val lessCount = counts[less] ?: 0
        assertTrue("더 자주가 보통의 두 배쯤이어야 합니다: $moreCount vs $normalAverage", moreCount >= normalAverage * 1.7)
        assertTrue("덜 자주가 보통의 절반쯤이어야 합니다: $lessCount vs $normalAverage", lessCount in 1..(normalAverage * 0.65).toInt())
        assertNull("그만 보기는 한 번도 나오면 안 됩니다.", counts[stopped])
    }

    @Test
    fun changingTheRotationIsASyncedEdit() = runBlocking {
        // 바꾼 것이 다음 동기화에 실리려면 updatedAt이 올라야 합니다(빠지면 다른 기기의 옛 사본이 이깁니다).
        val id = insertItem("글귀")
        val before = database.contentItemDao().getById(id)!!.updatedAt

        repository.setQuoteRotation(id, QuoteRotation.LESS)

        val after = database.contentItemDao().getById(id)!!
        assertEquals(QuoteRotation.LESS, after.rotation)
        assertTrue(after.updatedAt > before)
    }

    @Test
    fun editingAQuoteKeepsItsRotation() = runBlocking {
        // 고치기 화면은 빈도 칸을 모릅니다. 저장할 때 있던 값을 지켜야 고칠 때마다 "그만 보기"가 풀리지 않습니다.
        val id = insertItem("고칠 글귀", rotation = QuoteRotation.OFF)
        val item = database.contentItemDao().getById(id)!!

        repository.saveContent(
            ContentDraft(id = id, type = item.type, title = "고친 제목", body = item.body)
        )

        assertEquals(QuoteRotation.OFF, database.contentItemDao().getById(id)!!.rotation)
    }

    /** 위젯·알림이 주기적으로 고르는 글귀는 오늘 읽음 기록이 없는 것부터(사용자가 정함, 2026-12-09). */
    @Test
    fun quotesReadTodayWaitWhileUnreadOnesRemain() = runBlocking {
        val readA = insertItem("오늘 읽음 1")
        val readB = insertItem("오늘 읽음 2")
        val unread = insertItem("오늘 안 읽음", lastSurfacedAt = 9_000_000_000_000L)
        assertTrue(repository.markContentConfirmed(readA, ExposureTrigger.MANUAL_REFRESH))
        assertTrue(repository.markContentConfirmed(readB, ExposureTrigger.MANUAL_REFRESH))

        // 안 읽은 것은 방금 보인 것처럼 가장 늦은 차례지만, 오늘 읽은 둘보다 먼저 옵니다.
        repeat(6) {
            assertEquals(unread, repository.getRandomContent(category = "")?.id)
            assertEquals(unread, repository.pickFeaturedContent(category = "", trigger = ExposureTrigger.WIDGET_REFRESH)?.id)
        }
    }

    @Test
    fun whenEverythingIsReadTodayTheWidgetStillMovesOn() = runBlocking {
        val first = insertItem("첫째")
        val second = insertItem("둘째")
        assertTrue(repository.markContentConfirmed(first, ExposureTrigger.MANUAL_REFRESH))
        assertTrue(repository.markContentConfirmed(second, ExposureTrigger.MANUAL_REFRESH))

        assertEquals(second, repository.pickFeaturedContent(category = "", trigger = ExposureTrigger.WIDGET_REFRESH, excludedId = first)?.id)
        assertEquals(first, repository.pickFeaturedContent(category = "", trigger = ExposureTrigger.WIDGET_REFRESH, excludedId = second)?.id)
    }

    @Test
    fun theOnlyUnreadQuoteOnScreenGivesWayToAnotherOnNext() = runBlocking {
        val onScreen = insertItem("지금 보이는 것, 안 읽음")
        val read = insertItem("오늘 읽음")
        assertTrue(repository.markContentConfirmed(read, ExposureTrigger.MANUAL_REFRESH))

        // "다음 글귀"는 같은 글귀를 다시 보여 주지 않는다는 약속이 먼저입니다.
        assertEquals(read, repository.pickFeaturedContent(category = "", trigger = ExposureTrigger.MANUAL_REFRESH, excludedId = onScreen)?.id)
    }

    @Test
    fun yesterdaysReadsDoNotHoldAQuoteBack() = runBlocking {
        val readYesterday = insertItem("어제 읽음")
        val readToday = insertItem("오늘 읽음", lastSurfacedAt = 1_000L)
        database.exposureEventDao().insert(
            ExposureEventEntity(
                contentItemId = readYesterday,
                contentTitle = "어제 읽음",
                contentType = ContentType.QUOTE,
                eventType = ExposureEventType.CONFIRMED,
                trigger = ExposureTrigger.MANUAL_REFRESH,
                occurredAt = repository.todayRangeMillis().first - 60_000L
            )
        )
        assertTrue(repository.markContentConfirmed(readToday, ExposureTrigger.MANUAL_REFRESH))

        assertEquals(readYesterday, repository.getRandomContent(category = "")?.id)
    }

    private suspend fun pick(poolSize: Int): ContentItemEntity? =
        database.contentItemDao().pickLeastRecentlySurfaced(category = "", poolSize = poolSize)

    private suspend fun insertItem(
        title: String,
        category: String = "",
        lastSurfacedAt: Long? = null,
        rotation: QuoteRotation = QuoteRotation.NORMAL
    ): Long = database.contentItemDao().insert(
        ContentItemEntity(
            type = ContentType.QUOTE,
            title = title,
            body = "본문 $title",
            category = category,
            createdAt = 1_600_000_000_000L,
            updatedAt = 1_600_000_000_000L,
            lastSurfacedAt = lastSurfacedAt,
            rotation = rotation
        )
    )
}
