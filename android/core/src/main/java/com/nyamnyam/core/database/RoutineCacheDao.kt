package com.nyamnyam.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

/**
 * 루틴 사본 DAO. feature의 Repository 구현만 받는다(규칙 viewmodel-repository-only·feature-no-room).
 * 읽기와 단건 삭제는 소유 회원 ID로 거른다(요구사항 2.9장, S15P31E101-393).
 * 전체 수신은 [replaceAll]로, 본인 쓰기 응답은 [upsert]·[deleteById]로 반영한다(D32·D50). 목록은 서버와 같은 루틴 ID 오름차순이다.
 */
@Dao
interface RoutineCacheDao {
    @Query("SELECT * FROM routine_cache WHERE memberId = :memberId ORDER BY id")
    suspend fun getAll(memberId: Long): List<RoutineCacheEntity>

    @Query("SELECT * FROM routine_cache WHERE memberId = :memberId AND id = :id")
    suspend fun getById(
        memberId: Long,
        id: Long,
    ): RoutineCacheEntity?

    /**
     * 한 트랜잭션에서 기존 사본을 모두 지우고 새 목록을 넣는다. 다른 회원이 남긴 사본도 이때 지워진다.
     * 중간에 실패하면 기존 사본이 남는다
     */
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

    /** 그 회원의 루틴 하나를 지운다. 다른 회원의 행은 남긴다 */
    @Query("DELETE FROM routine_cache WHERE memberId = :memberId AND id = :id")
    suspend fun deleteById(
        memberId: Long,
        id: Long,
    )
}
