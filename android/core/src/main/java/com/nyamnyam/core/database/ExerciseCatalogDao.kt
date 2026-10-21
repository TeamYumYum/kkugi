package com.nyamnyam.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

/**
 * 운동 카탈로그 사본 DAO. feature의 Repository 구현만 받는다(규칙 viewmodel-repository-only·feature-no-room).
 * 사본은 [replaceAll]로만 바꾼다. 전체 수신에 성공한 목록만 넘긴다(D31).
 */
@Dao
interface ExerciseCatalogDao {
    @Query("SELECT * FROM exercise_catalog ORDER BY sortOrder")
    suspend fun getAll(): List<ExerciseCatalogEntity>

    @Query("SELECT COUNT(*) FROM exercise_catalog")
    suspend fun count(): Int

    /** 한 트랜잭션에서 기존 사본을 지우고 새 목록을 넣는다. 중간에 실패하면 기존 사본이 남는다 */
    @Transaction
    suspend fun replaceAll(exercises: List<ExerciseCatalogEntity>) {
        deleteAll()
        insertAll(exercises)
    }

    @Query("DELETE FROM exercise_catalog")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAll(exercises: List<ExerciseCatalogEntity>)
}
