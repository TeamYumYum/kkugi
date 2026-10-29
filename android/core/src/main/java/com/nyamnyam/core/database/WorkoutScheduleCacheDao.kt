package com.nyamnyam.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/**
 * 일정 사본 DAO. feature의 Repository 구현만 받는다(규칙 viewmodel-repository-only·feature-no-room).
 * 읽기는 소유 회원 ID로 거른다(요구사항 2.9장, 리뷰 A). 기간 조회 결과 전체를 [replaceAll]로 바꾼다(D32).
 * 목록은 서버와 같은 예정일·일정 ID 오름차순이다.
 */
@Dao
interface WorkoutScheduleCacheDao {
    /** 그 회원의, 양 끝을 포함한 기간의 일정. 날짜는 ISO 문자열이다 */
    @Query(
        "SELECT * FROM workout_schedule_cache WHERE memberId = :memberId AND scheduledDate BETWEEN :from AND :to " +
            "ORDER BY scheduledDate, id",
    )
    suspend fun getBetween(
        memberId: Long,
        from: String,
        to: String,
    ): List<WorkoutScheduleCacheEntity>

    @Query("SELECT * FROM workout_schedule_cache WHERE memberId = :memberId AND id = :id")
    suspend fun getById(
        memberId: Long,
        id: Long,
    ): WorkoutScheduleCacheEntity?

    /**
     * 한 트랜잭션에서 기존 사본을 모두 지우고 [schedules]를 넣는다. 다른 회원이 남긴 사본도 이때 지워진다.
     * 중간에 실패하면 기존 사본이 남는다
     */
    @Transaction
    suspend fun replaceAll(schedules: List<WorkoutScheduleCacheEntity>) {
        deleteAll()
        insertAll(schedules)
    }

    @Query("DELETE FROM workout_schedule_cache")
    suspend fun deleteAll()

    @Insert
    suspend fun insertAll(schedules: List<WorkoutScheduleCacheEntity>)

    /** 일정 쓰기(예약·이동) 응답 한 행을 넣거나 같은 ID의 행을 덮어쓴다(플랜 S15P31E101-332 결정 2) */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(schedule: WorkoutScheduleCacheEntity)

    /** 그 회원의 일정 하나를 지운다. 다른 회원의 행은 남긴다 */
    @Query("DELETE FROM workout_schedule_cache WHERE memberId = :memberId AND id = :id")
    suspend fun deleteById(
        memberId: Long,
        id: Long,
    )
}
