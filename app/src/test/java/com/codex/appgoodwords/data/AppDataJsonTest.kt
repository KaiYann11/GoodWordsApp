package com.codex.appgoodwords.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AppDataJson은 파일 내보내기/가져오기와 서버 동기화가 공유하는 전송 포맷입니다.
 * 여기서 깨지면 동기화가 데이터를 조용히 잃으므로 왕복 보존과 방어적 파싱을 함께 확인합니다.
 */
class AppDataJsonTest {
    @Test
    fun roundTrip_preservesEveryField() {
        val original = fullSnapshot()

        val restored = AppDataJson.fromJsonText(AppDataJson.toJson(original).toString())

        assertEquals(original.items, restored.items)
        assertEquals(original.events, restored.events)
        assertEquals(original.routines, restored.routines)
        assertEquals(original.routineChecks, restored.routineChecks)
        assertEquals(original.routineMemos, restored.routineMemos)
        assertEquals(original.contentMemos, restored.contentMemos)
        assertEquals(original.settings, restored.settings)
    }

    @Test
    fun aGoalKeepsItsKindAndLinkedRoutines() {
        // 이어 둔 루틴이 오가며 빠지면 목표 카드의 실천이 다른 기기에서 통째로 사라집니다.
        val goal = ContentItemEntity(
            id = 12L, syncId = "goal-sync-1", updatedAt = 1_700_000_600_000L, type = ContentType.GOAL,
            title = "올해 마라톤 완주", body = "몸이 먼저 지치지 않게", linkedRoutineSyncIds = listOf("routine-a", "routine-b"),
            createdAt = 1_700_000_100_000L
        )
        val snapshot = fullSnapshot().let { it.copy(items = it.items + goal) }

        val restored = AppDataJson.fromJsonText(AppDataJson.toJson(snapshot).toString())

        assertEquals(goal, restored.items.single { it.syncId == "goal-sync-1" })
    }

    @Test
    fun anOlderFileWithoutLinkedRoutinesReadsAsNone() {
        val restored = AppDataJson.fromJsonText(
            """{"schemaVersion":22,"items":[{"id":1,"syncId":"v-1","type":"VISION","title":"아침을 지배하는 사람","body":""}]}"""
        )

        assertEquals(ContentType.VISION, restored.items.single().type)
        assertEquals(emptyList<String>(), restored.items.single().linkedRoutineSyncIds)
    }

    @Test
    fun anOlderFileWithoutRotationReadsAsNormalAndUnknownValuesToo() {
        // 30까지의 파일·서버에는 빈도 칸이 없습니다. 다음 판이 값을 더해도 옛 판은 글귀를 버리지 않고 보통으로 읽습니다.
        val restored = AppDataJson.fromJsonText(
            """{"schemaVersion":30,"items":[{"id":1,"syncId":"q-1","type":"QUOTE","title":"t","body":"b"},""" +
                """{"id":2,"syncId":"q-2","type":"QUOTE","title":"t2","body":"b2","rotation":"SOMETIMES"},""" +
                """{"id":3,"syncId":"q-3","type":"QUOTE","title":"t3","body":"b3","rotation":"OFF"}]}"""
        )

        assertEquals(
            listOf(QuoteRotation.NORMAL, QuoteRotation.NORMAL, QuoteRotation.OFF),
            restored.items.sortedBy { it.id }.map { it.rotation }
        )
        assertEquals("LESS", AppDataJson.toJson(fullSnapshot()).getJSONArray("items").getJSONObject(0).getString("rotation"))
    }

    @Test
    fun aRoutineGoesOutWithIsoDaysAndAClock() {
        // 서버·웹이 읽는 꼴입니다(요일은 월=1 … 일=7, 시각은 HH:mm, 상시는 빈 글자).
        val payload = AppDataJson.toJson(fullSnapshot())
        val routine = payload.getJSONArray("routines").getJSONObject(0)

        assertEquals("[1,3,5]", routine.getJSONArray("weekdays").toString())
        assertEquals("19:30", routine.getString("time"))

        val anytime = AppDataJson.toJson(
            fullSnapshot().let { it.copy(routines = it.routines.map { routine -> routine.copy(timeOfDay = null, weekdays = RoutineSchedule.EVERY_DAY) }) }
        ).getJSONArray("routines").getJSONObject(0)
        assertEquals("", anytime.getString("time"))
        assertEquals("[1,2,3,4,5,6,7]", anytime.getJSONArray("weekdays").toString())
    }

    @Test
    fun aRoutineFromAnOlderFileOrServerIsEveryDayAndAnytime() {
        // 요일·시각이 생기기 전의 루틴, 하나도 고르지 않은 요일, 틀린 시각은 모두 매일·상시입니다.
        val restored = AppDataJson.fromJsonText(
            """{"schemaVersion":28,"routines":[
                {"id":1,"syncId":"old","title":"옛 루틴"},
                {"id":2,"syncId":"empty","title":"빈 요일","weekdays":[],"time":"25:00"},
                {"id":3,"syncId":"null","title":"빈 시각","weekdays":[0,9],"time":null},
                {"id":4,"syncId":"sun","title":"일요일 아침","weekdays":[7],"time":"7:05"}
            ]}"""
        )
        val bySync = restored.routines.associateBy { it.syncId }

        for (syncId in listOf("old", "empty", "null")) {
            assertEquals(syncId, RoutineSchedule.EVERY_DAY, bySync.getValue(syncId).weekdays)
            assertNull(syncId, bySync.getValue(syncId).timeOfDay)
        }
        assertEquals(RoutineSchedule.maskOf(listOf(7)), bySync.getValue("sun").weekdays)
        assertEquals(7 * 60 + 5, bySync.getValue("sun").timeOfDay)
    }

    @Test
    fun roundTrip_keepsNullLastShownAtNull() {
        val snapshot = fullSnapshot().let { base ->
            base.copy(items = listOf(base.items.first().copy(lastShownAt = null)))
        }

        val restored = AppDataJson.fromJsonText(AppDataJson.toJson(snapshot).toString())

        assertNull(restored.items.single().lastShownAt)
    }

    @Test
    fun roundTrip_keepsKoreanTextAndControlCharacters() {
        val snapshot = fullSnapshot().let { base ->
            base.copy(
                items = listOf(
                    base.items.first().copy(
                        title = "따옴표 \" 와 역슬래시 \\ 그리고 줄바꿈",
                        body = "첫 줄\n둘째 줄\t탭",
                        tags = listOf("한글 태그", "emoji 🌱")
                    )
                )
            )
        }

        val restored = AppDataJson.fromJsonText(AppDataJson.toJson(snapshot).toString())

        assertEquals(snapshot.items.single(), restored.items.single())
    }

    @Test
    fun roundTrip_handlesEmptySnapshot() {
        val empty = AppDataSnapshot(
            items = emptyList(),
            events = emptyList(),
            routines = emptyList(),
            routineChecks = emptyList(),
            routineMemos = emptyList(),
            settings = ReminderSettings()
        )

        val restored = AppDataJson.fromJsonText(AppDataJson.toJson(empty).toString())

        assertEquals(empty, restored)
    }

    @Test
    fun roundTrip_preservesSyncFieldsAndDeletions() {
        val snapshot = fullSnapshot().copy(
            settingsUpdatedAt = 1_700_001_000_000L,
            deletions = listOf(
                DeletionEntity("gone-1", SyncEntityType.CONTENT_ITEM, 1_700_001_100_000L),
                DeletionEntity("gone-2", SyncEntityType.ROUTINE_MEMO, 1_700_001_200_000L)
            )
        )

        val restored = AppDataJson.fromJsonText(AppDataJson.toJson(snapshot).toString())

        assertEquals("item-sync-1", restored.items.single().syncId)
        assertEquals(1_700_000_400_000L, restored.items.single().updatedAt)
        assertEquals(1_700_000_450_000L, restored.items.single().lastSurfacedAt)
        assertEquals("event-sync-1", restored.events.single().syncId)
        assertEquals("routine-sync-1", restored.routines.single().syncId)
        assertEquals("check-sync-1", restored.routineChecks.single().syncId)
        assertEquals("memo-sync-1", restored.routineMemos.single().syncId)
        assertEquals("content-memo-sync-1", restored.contentMemos.single().syncId)
        assertEquals(snapshot.settingsUpdatedAt, restored.settingsUpdatedAt)
        assertEquals(snapshot.deletions, restored.deletions)
    }

    @Test
    fun fromJsonText_legacyRecordsGetSyncIdsAndFallBackToCreatedAt() {
        // 구버전 내보내기 파일에는 syncId와 updatedAt이 없다.
        val json = """
            {"items": [{"id": 1, "type": "QUOTE", "title": "t", "body": "b", "createdAt": 1700000000000}]}
        """.trimIndent()

        val restored = AppDataJson.fromJsonText(json)

        val item = restored.items.single()
        assertTrue("syncId가 새로 부여되어야 합니다.", item.syncId.isNotBlank())
        assertEquals(1_700_000_000_000L, item.updatedAt)
        assertNull(item.lastSurfacedAt)
    }

    @Test
    fun fromJsonText_skipsDeletionsMissingIdOrType() {
        val json = """
            {"deletions": [
              {"syncId": "ok", "entityType": "CONTENT_ITEM", "deletedAt": 10},
              {"syncId": "", "entityType": "CONTENT_ITEM", "deletedAt": 11},
              {"syncId": "bad-type", "entityType": "WHAT_IS_THIS", "deletedAt": 12}
            ]}
        """.trimIndent()

        val restored = AppDataJson.fromJsonText(json)

        assertEquals(listOf("ok"), restored.deletions.map { it.syncId })
    }

    @Test
    fun toJson_writesSchemaVersionAndCounts() {
        val snapshot = fullSnapshot()

        val payload = AppDataJson.toJson(snapshot)

        assertEquals(AppDataJson.schemaVersion, payload.getInt("schemaVersion"))
        assertEquals(snapshot.items.size, payload.getInt("itemCount"))
        assertEquals(snapshot.events.size, payload.getInt("eventCount"))
        assertEquals(snapshot.routines.size, payload.getInt("routineCount"))
        assertEquals(snapshot.routineChecks.size, payload.getInt("routineCheckCount"))
        assertEquals(snapshot.routineMemos.size, payload.getInt("routineMemoCount"))
        assertEquals(snapshot.contentMemos.size, payload.getInt("contentMemoCount"))
    }

    @Test
    fun fromJsonText_dropsContentMemoThatPointsAtNothing() {
        // 어느 쪽으로도 글귀를 가리키지 못하면 화면에 붙을 곳이 없다.
        val json = """
            {"contentMemos": [
              {"id": 1, "contentItemId": 3, "contentItemSyncId": "i", "body": "메모"},
              {"id": 2, "contentItemId": 0, "contentItemSyncId": "", "body": "떠도는 메모"},
              {"id": 3, "contentItemId": 3, "contentItemSyncId": "i", "body": "   "}
            ]}
        """.trimIndent()

        val restored = AppDataJson.fromJsonText(json)

        assertEquals(listOf(1L), restored.contentMemos.map { it.id })
    }

    @Test
    fun fromJsonText_missingSectionsBecomeEmptyWithDefaultSettings() {
        val restored = AppDataJson.fromJsonText("""{"schemaVersion":7}""")

        assertTrue(restored.items.isEmpty())
        assertTrue(restored.events.isEmpty())
        assertTrue(restored.routines.isEmpty())
        assertTrue(restored.routineChecks.isEmpty())
        assertTrue(restored.routineMemos.isEmpty())
        assertEquals(ReminderSettings(), restored.settings)
    }

    @Test
    fun fromJsonText_unknownEnumValuesFallBackToDefaults() {
        val json = """
            {
              "items": [{"id": 1, "type": "SOMETHING_NEW", "title": "t", "body": "b"}],
              "exposureEvents": [{
                "id": 1, "contentItemId": 1, "contentTitle": "t",
                "contentType": "?", "eventType": "?", "trigger": "?", "occurredAt": 10
              }]
            }
        """.trimIndent()

        val restored = AppDataJson.fromJsonText(json)

        assertEquals(ContentType.QUOTE, restored.items.single().type)
        val event = restored.events.single()
        assertEquals(ContentType.QUOTE, event.contentType)
        assertEquals(ExposureEventType.SHOWN, event.eventType)
        assertEquals(ExposureTrigger.MANUAL_REFRESH, event.trigger)
    }

    @Test
    fun fromJsonText_dropsBlankTagEntries() {
        val json = """
            {"items": [{"id": 1, "type": "QUOTE", "title": "t", "body": "b", "tags": ["보관", "", "  "]}]}
        """.trimIndent()

        val restored = AppDataJson.fromJsonText(json)

        assertEquals(listOf("보관"), restored.items.single().tags)
    }

    @Test
    fun fromJsonText_dropsMemosWithoutRoutineOrBody() {
        val json = """
            {"routineMemos": [
              {"id": 1, "routineId": 7, "routineTitle": "r", "body": "남길 메모", "createdAt": 10},
              {"id": 2, "routineId": 0, "routineTitle": "r", "body": "루틴 없음", "createdAt": 11},
              {"id": 3, "routineId": 7, "routineTitle": "r", "body": "   ", "createdAt": 12}
            ]}
        """.trimIndent()

        val restored = AppDataJson.fromJsonText(json)

        assertEquals(listOf(1L), restored.routineMemos.map { it.id })
    }

    @Test
    fun fromJsonText_coercesIntervalBelowMinimum() {
        val json = """{"settings": {"intervalMinutes": 1}}"""

        val restored = AppDataJson.fromJsonText(json)

        assertEquals(ReminderSettings.MIN_INTERVAL_MINUTES, restored.settings.intervalMinutes)
    }

    @Test
    fun fromJsonText_acceptsPayloadProducedByServerFieldOrder() {
        // 서버는 같은 스키마를 직접 만들어 내려주므로 키 순서나 추가 키가 달라도 읽혀야 한다.
        val payload = JSONObject(AppDataJson.toJson(fullSnapshot()).toString())
            .put("appName", "오늘의 글귀")
            .put("serverOnlyField", "무시되어야 함")

        val restored = AppDataJson.fromJsonText(payload.toString())

        assertEquals(fullSnapshot().items, restored.items)
    }

    private fun fullSnapshot(): AppDataSnapshot = AppDataSnapshot(
        items = listOf(
            ContentItemEntity(
                id = 11L,
                // syncId/updatedAt 기본값은 랜덤·현재시각이라 픽스처에서는 고정해야 비교가 성립한다.
                syncId = "item-sync-1",
                updatedAt = 1_700_000_400_000L,
                lastSurfacedAt = 1_700_000_450_000L,
                type = ContentType.LINK,
                title = "기록하는 습관",
                body = "매일 한 문장씩 남긴다.",
                author = "작자 미상",
                sourceUrl = "https://example.com/a?b=1&c=2",
                thumbnailUrl = "https://example.com/thumb.png",
                category = "동기부여",
                tags = listOf("습관", "기록"),
                imageUris = listOf("content://images/1"),
                videoUris = listOf("content://videos/1"),
                createdAt = 1_700_000_000_000L,
                lastShownAt = 1_700_000_500_000L,
                showCount = 3,
                isFavorite = true,
                // 빈도도 기본값(보통)이 아닌 것으로 채운다(사용자가 정함, 2026-12-09). 빠지면 동기화마다 "그만 보기"가 풀린다.
                rotation = QuoteRotation.LESS
            )
        ),
        events = listOf(
            ExposureEventEntity(
                id = 21L,
                syncId = "event-sync-1",
                contentItemId = 11L,
                contentItemSyncId = "item-sync-1",
                contentTitle = "기록하는 습관",
                contentType = ContentType.LINK,
                eventType = ExposureEventType.CONFIRMED,
                trigger = ExposureTrigger.NOTIFICATION_TAP,
                occurredAt = 1_700_000_600_000L
            )
        ),
        routines = listOf(
            RoutineEntity(
                id = 31L,
                syncId = "routine-sync-1",
                updatedAt = 1_700_000_750_000L,
                title = "아침 스트레칭",
                note = "10분",
                category = "건강",
                // 기본값을 쓰면 차례가 빠져도 왕복 시험이 통과해 버린다. 출처도 같은 이유로 채운다.
                orderIndex = 2,
                sourceContentSyncId = "item-sync-1",
                reminderEnabled = false,
                createdAt = 1_700_000_700_000L,
                // 요일·시각도 기본값(매일·상시)이 아닌 것으로 채운다(사용자가 정함, 2026-11-17).
                weekdays = RoutineSchedule.maskOf(listOf(1, 3, 5)),
                timeOfDay = 19 * 60 + 30
            )
        ),
        routineChecks = listOf(
            RoutineCheckEntity(
                id = 41L,
                syncId = "check-sync-1",
                routineId = 31L,
                routineSyncId = "routine-sync-1",
                routineTitle = "아침 스트레칭",
                checkedAt = 1_700_000_800_000L
            )
        ),
        routineMemos = listOf(
            RoutineMemoEntity(
                id = 51L,
                syncId = "memo-sync-1",
                updatedAt = 1_700_000_950_000L,
                routineId = 31L,
                routineSyncId = "routine-sync-1",
                routineTitle = "아침 스트레칭",
                body = "허리가 한결 편해졌다.",
                createdAt = 1_700_000_900_000L
            )
        ),
        contentMemos = listOf(
            ContentMemoEntity(
                id = 61L,
                syncId = "content-memo-sync-1",
                updatedAt = 1_700_001_050_000L,
                contentItemId = 11L,
                contentItemSyncId = "item-sync-1",
                contentTitle = "기록하는 습관",
                body = "세 번째 읽으니 다르게 들린다.",
                createdAt = 1_700_001_000_000L
            )
        ),
        settings = ReminderSettings(
            remindersEnabled = false,
            intervalMinutes = 90,
            preferredHour = 7,
            preferredMinute = 30,
            repeatEndHour = 23,
            repeatEndMinute = 15,
            categoryFilter = "동기부여",
            showOnLaunch = false,
            lockScreenVisible = false,
            notificationSoundEnabled = false,
            dailySummaryEnabled = false,
            summaryHour = 20,
            summaryMinute = 45
        )
    )
}
