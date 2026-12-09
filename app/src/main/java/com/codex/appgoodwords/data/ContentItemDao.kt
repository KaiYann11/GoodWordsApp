package com.codex.appgoodwords.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ContentItemDao {
    @Query("SELECT * FROM content_items ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ContentItemEntity>>

    @Query("SELECT * FROM content_items WHERE type = :type ORDER BY createdAt DESC")
    fun observeByType(type: ContentType): Flow<List<ContentItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ContentItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ContentItemEntity>)

    @Query("SELECT * FROM content_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ContentItemEntity?

    /** 기기 간 식별자로 하나를 찾습니다(AI 정리처럼 숫자 id가 아니라 syncId를 들고 다니는 곳). syncId에는 유일 색인이 있습니다. */
    @Query("SELECT * FROM content_items WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): ContentItemEntity?

    /** 같은 주소에서 가져온 서로 다른 문장은 각각 남깁니다. */
    @Query(
        "SELECT * FROM content_items WHERE type = :type AND title = :title " +
            "AND body = :body AND sourceUrl = :sourceUrl LIMIT 1"
    )
    suspend fun findInboxMatch(
        title: String,
        body: String,
        sourceUrl: String,
        type: ContentType = ContentType.INBOX
    ): ContentItemEntity?

    @Query("DELETE FROM content_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM content_items WHERE syncId IN (:syncIds)")
    suspend fun deleteBySyncIds(syncIds: List<String>)

    @Query("DELETE FROM content_items")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM content_items")
    suspend fun count(): Int

    /**
     * 노출 순환용 선택.
     *
     * 마지막으로 노출된 지 가장 오래된 후보 [poolSize]개를 추린 뒤 그 안에서 무작위로 하나를 고른다.
     * 순수 RANDOM()과 달리 항목이 늘어도 특정 항목이 영영 안 나오는 일이 없고,
     * 후보를 여러 개 두어 순서가 기계적으로 반복되지도 않는다.
     *
     * 기준은 항목의 lastSurfacedAt이다. 노출 이력 테이블을 조인하면 사용자가 이력을 지웠을 때
     * 순환이 초기화되므로 항목에 직접 기록한다. showCount는 "확인한 횟수"라 쓸 수 없다.
     * 한 번도 노출되지 않은 항목은 COALESCE로 0이 되어 가장 먼저 뽑힌다.
     *
     * 안 본 시간은 글귀마다 고른 빈도([QuoteRotation.weight])를 곱해 견준다(사용자가 정함, 2026-12-09). 더 자주(4)는 안 본 지
     * 절반만 지나도 보통(2)과 같은 차례가 되어 대략 두 배 자주, 덜 자주(1)는 두 배를 기다려 대략 절반만 돌아온다. 그만 보기는
     * 후보에서 뺀다 — 홈·위젯·알림 모두 이 고르기 하나를 거치므로 한곳에서 빠진다. 곱하는 값은 [QuoteRotation.weight]와 같아야 한다.
     *
     * 정리된 글귀·링크·영상만 고른다. 임시저장소·메모·아이디어를 포함하면
     * 아직 정리하지 않은 문장이나 개인 메모가 "오늘의 글귀" 알림에 나온다.
     *
     * [excludedId]는 지금 보여 주고 있는 것이다. 글귀가 [poolSize]개보다 적으면 방금 본 것도 후보에 들어,
     * "다음 글귀"를 눌렀는데 같은 글귀가 다시 나온다. 0이면 아무것도 빼지 않는다(id는 1부터).
     *
     * [skippedIds]는 이번에는 고르지 않을 것들이다 — 오늘 이미 읽은 글귀([AppRepository]가 넘김, 2026-12-09). 비면 아무것도
     * 빼지 않는다.
     */
    @Query(
        "SELECT * FROM (" +
            "SELECT * FROM content_items " +
            "WHERE (:category = '' OR category = :category) " +
            "AND type IN (:included) " +
            "AND rotation != 'OFF' " +
            "AND id != :excludedId " +
            "AND id NOT IN (:skippedIds) " +
            "ORDER BY (:now - COALESCE(lastSurfacedAt, 0)) * " +
            "(CASE rotation WHEN 'MORE' THEN 4 WHEN 'LESS' THEN 1 ELSE 2 END) DESC, showCount ASC " +
            "LIMIT :poolSize" +
            ") ORDER BY RANDOM() LIMIT 1"
    )
    suspend fun pickLeastRecentlySurfaced(
        category: String,
        poolSize: Int,
        /** 정리된 글귀·링크·영상만 알림과 위젯에 보여 줍니다. */
        included: List<ContentType> = ContentType.readingTypes,
        excludedId: Long = 0L,
        skippedIds: List<Long> = emptyList(),
        /** 안 본 시간을 셀 기준 시각. 시험이 정해 줄 수 있습니다. */
        now: Long = System.currentTimeMillis()
    ): ContentItemEntity?

    @Query("UPDATE content_items SET lastSurfacedAt = :surfacedAt WHERE id = :id")
    suspend fun markSurfaced(id: Long, surfacedAt: Long)

    // 아래 갱신들은 병합에서 최신 변경으로 인식되도록 updatedAt을 함께 올린다.
    // markSurfaced만 예외로 두는데, 노출 순환은 기기별 상태여서 매번 동기화를 흔들 이유가 없다.
    @Query(
        "UPDATE content_items SET lastShownAt = :readAt, showCount = showCount + 1, " +
            "updatedAt = :readAt WHERE id = :id"
    )
    suspend fun markRead(id: Long, readAt: Long)

    @Query("UPDATE content_items SET rotation = :rotation, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateRotation(id: Long, rotation: QuoteRotation, updatedAt: Long)

    @Query("UPDATE content_items SET isFavorite = :isFavorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean, updatedAt: Long)

    @Query("UPDATE content_items SET lastShownAt = NULL, showCount = 0, updatedAt = :updatedAt")
    suspend fun resetReadCounts(updatedAt: Long): Int

    /** [kept] 종류는 이름이 같아도 그대로 둡니다(좋아하는 것의 갈래는 글귀의 카테고리와 다른 것입니다). */
    @Query("UPDATE content_items SET category = '', updatedAt = :updatedAt WHERE category = :category AND type NOT IN (:kept)")
    suspend fun clearCategory(category: String, updatedAt: Long, kept: List<ContentType>): Int

    @Query("SELECT * FROM content_items")
    suspend fun getAll(): List<ContentItemEntity>
}
