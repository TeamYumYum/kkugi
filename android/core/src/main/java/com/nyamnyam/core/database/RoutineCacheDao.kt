package com.nyamnyam.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/**
 * 루틴 사본 DAO. feature의 Repository 구현만 받는다(규칙 viewmodel-repository-only·feature-no-room).
 * 전체 수신은 [replaceAll]로, 본인 쓰기 응답은 [upsert]·[deleteById]로 반영한다(D32·D50). 목록은 서버와 같은 루틴 ID 오름차순이다.
 */
@Dao
interface RoutineCacheDao {
    @Query("SELECT * FROM routine_cache ORDER BY id")
    suspend fun getAll(): List<RoutineCacheEntity>

    @Query("SELECT * FROM routine_cache WHERE id = :id")
    suspend fun getById(id: Long): RoutineCacheEntity?

    @Query("SELECT COUNT(*) FROM routine_cache")
    suspend fun count(): Int

    /** 한 트랜잭션에서 기존 사본을 지우고 새 목록을 넣는다. 중간에 실패하면 기존 사본이 남는다 */
    @Transaction
    suspend fun replaceAll(routines: List<RoutineCacheEntity>) {
        deleteAll()
        insertAll(routines)
    }

    @Query("DELETE FROM routine_cache")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAll(routines: List<RoutineCacheEntity>)

    @Upsert
    suspend fun upsert(routine: RoutineCacheEntity)

    @Query("DELETE FROM routine_cache WHERE id = :id")
    suspend fun deleteById(id: Long)
}
