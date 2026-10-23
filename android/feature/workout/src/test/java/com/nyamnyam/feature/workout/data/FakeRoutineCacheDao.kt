package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.RoutineCacheDao
import com.nyamnyam.core.database.RoutineCacheEntity

/** 메모리 맵으로 동작하는 루틴 사본 DAO 대역. Repository 단위 테스트에서 Room 대신 쓴다 */
class FakeRoutineCacheDao : RoutineCacheDao {
    var rows: MutableMap<Long, RoutineCacheEntity> = linkedMapOf()
    var replaceCount = 0
    var upsertCount = 0

    override suspend fun getAll(): List<RoutineCacheEntity> = rows.values.sortedBy { it.id }

    override suspend fun getById(id: Long): RoutineCacheEntity? = rows[id]

    override suspend fun count(): Int = rows.size

    override suspend fun replaceAll(routines: List<RoutineCacheEntity>) {
        replaceCount++
        deleteAll()
        insertAll(routines)
    }

    override suspend fun deleteAll() {
        rows.clear()
    }

    override suspend fun insertAll(routines: List<RoutineCacheEntity>) {
        routines.forEach { rows[it.id] = it }
    }

    override suspend fun upsert(routine: RoutineCacheEntity) {
        upsertCount++
        rows[routine.id] = routine
    }

    override suspend fun deleteById(id: Long) {
        rows.remove(id)
    }
}
