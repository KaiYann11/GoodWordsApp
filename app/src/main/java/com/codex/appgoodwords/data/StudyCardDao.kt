package com.codex.appgoodwords.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyCardDao {
    /** 먼저 만든 카드가 위입니다 — 노트에 적은 차례가 카드의 차례입니다. */
    @Query("SELECT * FROM study_cards ORDER BY createdAt ASC, id ASC")
    fun observeAll(): Flow<List<StudyCardEntity>>

    @Query("SELECT * FROM study_cards ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(): List<StudyCardEntity>

    @Query("SELECT * FROM study_cards WHERE id = :id")
    suspend fun getById(id: Long): StudyCardEntity?

    @Query("SELECT * FROM study_cards WHERE noteSyncId = :noteSyncId ORDER BY createdAt ASC, id ASC")
    suspend fun getByNoteSyncId(noteSyncId: String): List<StudyCardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(card: StudyCardEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(cards: List<StudyCardEntity>)

    @Query("DELETE FROM study_cards WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM study_cards WHERE syncId IN (:syncIds)")
    suspend fun deleteBySyncIds(syncIds: List<String>)

    @Query("DELETE FROM study_cards")
    suspend fun clearAll()
}
