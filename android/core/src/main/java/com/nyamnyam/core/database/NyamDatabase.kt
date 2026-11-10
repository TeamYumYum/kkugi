package com.nyamnyam.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 폰 기기에 두는 로컬 DB(ADR-0023). 테이블은 Workout만 둔다.
 * 스키마는 core/schemas/에 버전별 JSON으로 내보낸다. 버전과 마이그레이션 규칙은 android/core/AGENTS.md 5장에 있다.
 */
@Database(
    entities = [
        WorkoutSessionEntity::class,
        ExerciseCatalogEntity::class,
        RoutineCacheEntity::class,
        WorkoutScheduleCacheEntity::class,
    ],
    version = 9,
    exportSchema = true,
    // v5: 카탈로그 사본에 nullable 그림 URL 두 칸(S15P31E101-265). v6: 일정 사본 테이블(S15P31E101-119).
    // v7: 세션에 nullable 거절 코드 칸(S15P31E101-341). v8: 루틴 사본에 회원 ID 칸(S15P31E101-393, MIGRATION_7_8)
    // v9: 세션에 nullable 업로드 결과 JSON 두 칸을 더한다(S15P31E101-619).
    autoMigrations = [
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 8, to = 9),
    ],
)
abstract class NyamDatabase : RoomDatabase() {
    abstract fun workoutScheduleCacheDao(): WorkoutScheduleCacheDao

    abstract fun workoutSessionDao(): WorkoutSessionDao

    abstract fun exerciseCatalogDao(): ExerciseCatalogDao

    abstract fun routineCacheDao(): RoutineCacheDao

    companion object {
        const val DATABASE_NAME: String = "nyamnyam.db"

        /**
         * v3의 `workout_session`은 쓰는 코드가 없던 자리표시라 행이 없다. 지우고 새 구조로 만든다.
         * 카탈로그·루틴 사본은 건드리지 않는다(S15P31E101-112). SQL은 schemas/4.json의 createSql과 같다
         */
        val MIGRATION_3_4: Migration =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("DROP TABLE IF EXISTS `workout_session`")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `workout_session` (`clientId` TEXT NOT NULL, `memberId` INTEGER NOT NULL, " +
                            "`state` TEXT NOT NULL, `startedAt` TEXT NOT NULL, `endedAt` TEXT, " +
                            "`routineId` INTEGER, `scheduleId` INTEGER, `scheduledDate` TEXT, `routineName` TEXT, " +
                            "`startExercises` TEXT NOT NULL, `performedExercises` TEXT NOT NULL, `currentExerciseOrder` INTEGER, " +
                            "`currentSetNo` INTEGER, `restEndsAtEpochMillis` INTEGER, `restExerciseOrder` INTEGER, `restSetNo` INTEGER, " +
                            "PRIMARY KEY(`clientId`))",
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_workout_session_memberId_state` ON `workout_session` (`memberId`, `state`)",
                    )
                }
            }

        /**
         * v7의 루틴 사본 행은 어느 회원의 것인지 모른다. 테이블을 지우고 회원 ID 칸을 둔 구조로 다시 만들며, 다음 갱신이 서버에서
         * 다시 받는다(플랜 S15P31E101-393 Q1 A). 다른 테이블은 건드리지 않는다. SQL은 schemas/8.json의 createSql과 같다
         */
        val MIGRATION_7_8: Migration =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("DROP TABLE IF EXISTS `routine_cache`")
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `routine_cache` (`id` INTEGER NOT NULL, `memberId` INTEGER NOT NULL, " +
                            "`payload` TEXT NOT NULL, PRIMARY KEY(`id`))",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_routine_cache_memberId` ON `routine_cache` (`memberId`)")
                }
            }
    }
}
