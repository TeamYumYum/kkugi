package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutScheduleCacheDao
import com.nyamnyam.core.database.WorkoutScheduleCacheEntity

/** 메모리 맵으로 동작하는 일정 사본 DAO 대역. SQL 조건은 :core의 WorkoutScheduleCacheDaoTest가 실제 Room으로 검사한다 */
class FakeWorkoutScheduleCacheDao : WorkoutScheduleCacheDao {
    val rows: MutableMap<Long, WorkoutScheduleCacheEntity> = linkedMapOf()

    override suspend fun getBetween(
        memberId: Long,
        from: String,
        to: String,
    ) = rows.values
        .filter { it.memberId == memberId && it.scheduledDate in from..to }
        .sortedWith(compareBy({ it.scheduledDate }, { it.id }))

    override suspend fun getById(
        memberId: Long,
        id: Long,
    ) = rows[id]?.takeIf { it.memberId == memberId }

    override suspend fun deleteAll() {
        rows.clear()
    }

    override suspend fun upsert(schedule: WorkoutScheduleCacheEntity) {
        rows[schedule.id] = schedule
    }

    override suspend fun deleteById(
        memberId: Long,
        id: Long,
    ) {
        if (rows[id]?.memberId == memberId) rows.remove(id)
    }

    override suspend fun insertAll(schedules: List<WorkoutScheduleCacheEntity>) {
        schedules.forEach { rows[it.id] = it }
    }
}
