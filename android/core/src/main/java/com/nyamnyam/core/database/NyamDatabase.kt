package com.nyamnyam.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * 폰·워치가 각자 기기에 두는 로컬 DB(ADR-02·ADR-03). 테이블은 Workout만 둔다.
 * 스키마는 core/schemas/에 버전별 JSON으로 내보낸다. 버전과 마이그레이션 규칙은 android/core/AGENTS.md 5장에 있다.
 */
@Database(
    entities = [WorkoutSessionEntity::class, ExerciseCatalogEntity::class, RoutineCacheEntity::class],
    version = 3,
    exportSchema = true,
)
abstract class NyamDatabase : RoomDatabase() {
    abstract fun workoutSessionDao(): WorkoutSessionDao

    abstract fun exerciseCatalogDao(): ExerciseCatalogDao

    abstract fun routineCacheDao(): RoutineCacheDao

    companion object {
        const val DATABASE_NAME: String = "nyamnyam.db"
    }
}
