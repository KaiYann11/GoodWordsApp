package com.codex.appgoodwords.data

/**
 * 두 스냅샷을 레코드 단위로 합칩니다.
 *
 * 기존 동기화는 한쪽을 통째로 교체해서 두 기기에서 각각 편집하면 한쪽 작업이 사라졌습니다.
 * 여기서는 syncId로 같은 레코드를 짝지어 updatedAt이 최신인 쪽을 남기고,
 * 삭제 표식이 그 레코드의 updatedAt보다 나중이면 삭제를 유지합니다.
 *
 * 순수 함수라 기기 없이 검증할 수 있습니다.
 */
object SyncMerger {
    /**
     * 서버 없이 파일로 합칠 때 이 경로를 씁니다.
     * 서버가 있을 때는 서버의 `mergeSnapshot`이 같은 규칙으로 처리합니다.
     */
    fun merge(local: AppDataSnapshot, remote: AppDataSnapshot): AppDataSnapshot =
        // 짝지은 뒤에 합칩니다. 먼저 합치면 아직 짝을 못 찾은 레코드가 남습니다.
        SyncDeduplicator.deduplicate(mergeBySyncId(local, remote))

    private fun mergeBySyncId(local: AppDataSnapshot, remote: AppDataSnapshot): AppDataSnapshot {
        val deletions = mergeDeletions(local.deletions, remote.deletions)
        val deletedAtBySyncId = deletions.associate { it.syncId to it.deletedAt }

        return AppDataSnapshot(
            items = mergeMutable(
                local = local.items,
                remote = remote.items,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            events = mergeAppendOnly(
                local = local.events,
                remote = remote.events,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId }
            ),
            routines = mergeMutable(
                local = local.routines,
                remote = remote.routines,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            routineChecks = mergeAppendOnly(
                local = local.routineChecks,
                remote = remote.routineChecks,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId }
            ),
            routineMemos = mergeMutable(
                local = local.routineMemos,
                remote = remote.routineMemos,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 글귀에 달아 둔 메모도 루틴 메모와 같은 규칙입니다.
            contentMemos = mergeMutable(
                local = local.contentMemos,
                remote = remote.contentMemos,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 설정은 레코드가 아니라 화면 전체가 하나라 최근에 손댄 쪽을 통째로 쓴다.
            settings = if (remote.settingsUpdatedAt > local.settingsUpdatedAt) remote.settings else local.settings,
            settingsUpdatedAt = maxOf(local.settingsUpdatedAt, remote.settingsUpdatedAt),
            deletions = deletions,
            // 일기와 할 일은 고칠 수 있으므로 최신 수정이 이긴다.
            // 특히 할 일의 완료 표시는 한쪽에서만 눌러도 양쪽에 반영되어야 한다.
            diaries = mergeMutable(
                local = local.diaries,
                remote = remote.diaries,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            todos = mergeMutable(
                local = local.todos,
                remote = remote.todos,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 책도 고칠 수 있습니다. 특히 읽은 쪽수는 기기마다 달라져서, 나중에 넘긴 쪽이 남아야 합니다.
            books = mergeMutable(
                local = local.books,
                remote = remote.books,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 받아 둔 피드백은 고칠 일이 거의 없지만, 지운 것이 되살아나면 안 되므로 같은 규칙을 씁니다.
            growthReports = mergeMutable(
                local = local.growthReports,
                remote = remote.growthReports,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 같은 날에도 서로 다른 누름은 모두 남깁니다. 같은 syncId의 옛 사본만 최신 것으로 맞춥니다.
            moodLogs = mergeMutable(
                local = local.moodLogs,
                remote = remote.moodLogs,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 같은 날 같은 책을 두 기기에서 각각 적을 수 있습니다. 나중에 적은 쪽이 그날 닿은 쪽입니다.
            bookReadingLogs = mergeMutable(
                local = local.bookReadingLogs,
                remote = remote.bookReadingLogs,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 같은 기록의 사본이면 나중에 읽은 쪽입니다 — 그날 걸음은 저녁까지 늘어납니다. 다른 기기가 읽은 같은 날은
            // 합치기에서 큰 쪽을 남깁니다(SyncDeduplicator.stepCountFingerprint).
            stepCounts = mergeMutable(
                local = local.stepCounts,
                remote = remote.stepCounts,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            walks = mergeMutable(
                local = local.walks,
                remote = remote.walks,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            goalTimeLogs = mergeMutable(
                local = local.goalTimeLogs,
                remote = remote.goalTimeLogs,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            recordLinks = mergeMutable(
                local = local.recordLinks,
                remote = remote.recordLinks,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            ),
            // 상자와 다음 볼 날도 카드의 일부입니다. 나중에 누른 쪽이 어디까지 외웠는지입니다.
            studyCards = mergeMutable(
                local = local.studyCards,
                remote = remote.studyCards,
                deletedAtBySyncId = deletedAtBySyncId,
                syncId = { it.syncId },
                updatedAt = { it.updatedAt }
            )
        )
    }

    /**
     * 수정 가능한 레코드: syncId로 짝지어 updatedAt이 최신인 쪽을 남긴다.
     * 같은 시각이면 로컬을 남겨 결과가 흔들리지 않게 한다.
     */
    private fun <T> mergeMutable(
        local: List<T>,
        remote: List<T>,
        deletedAtBySyncId: Map<String, Long>,
        syncId: (T) -> String,
        updatedAt: (T) -> Long
    ): List<T> {
        val merged = LinkedHashMap<String, T>()
        local.forEach { record -> merged[syncId(record)] = record }
        remote.forEach { record ->
            val key = syncId(record)
            val existing = merged[key]
            if (existing == null || updatedAt(record) > updatedAt(existing)) {
                merged[key] = record
            }
        }

        return merged.values.filterNot { record ->
            val deletedAt = deletedAtBySyncId[syncId(record)] ?: return@filterNot false
            // 지운 뒤에 다시 고쳤다면 그 수정이 이긴다.
            deletedAt >= updatedAt(record)
        }
    }

    /** 기록형 레코드: 바뀌지 않으므로 합집합을 만들고 삭제 표식만 걷어낸다. */
    private fun <T> mergeAppendOnly(
        local: List<T>,
        remote: List<T>,
        deletedAtBySyncId: Map<String, Long>,
        syncId: (T) -> String
    ): List<T> {
        val merged = LinkedHashMap<String, T>()
        local.forEach { record -> merged[syncId(record)] = record }
        remote.forEach { record -> merged.putIfAbsent(syncId(record), record) }

        return merged.values.filterNot { record -> deletedAtBySyncId.containsKey(syncId(record)) }
    }

    private fun mergeDeletions(
        local: List<DeletionEntity>,
        remote: List<DeletionEntity>
    ): List<DeletionEntity> {
        val merged = LinkedHashMap<String, DeletionEntity>()
        (local + remote).forEach { deletion ->
            val existing = merged[deletion.syncId]
            if (existing == null || deletion.deletedAt > existing.deletedAt) {
                merged[deletion.syncId] = deletion
            }
        }
        return merged.values.toList()
    }
}
