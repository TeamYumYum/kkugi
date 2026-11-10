package com.nyamnyam.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * v3 → v4 마이그레이션(플랜 S15P31E101-112 T6). 스키마는 schemas/의 JSON을 테스트 assets로 읽는다(core/build.gradle.kts).
 * `MigrationTestHelper`가 마이그레이션 뒤 구조를 4.json과 비교하므로 직접 쓴 SQL이 어긋나면 실패한다.
 */
@RunWith(RobolectricTestRunner::class)
class NyamDatabaseMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NyamDatabase::class.java)

    // 이름만 넘기면 Windows에서 Room 드라이버가 역슬래시 경로를 다른 DB로 보고 거절한다. 절대 경로를 넘긴다
    private val dbPath: String =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext
            .getDatabasePath("migration-test.db")
            .absolutePath

    /** 플랜 S15P31E101-619. 자동 마이그레이션은 기존 행을 보존하고 결과 칸 두 개를 null로 둔다. */
    @Test
    fun migrate8To9AddsUploadResult() {
        helper.createDatabase(dbPath, 8).use { db ->
            db.execSQL(
                "INSERT INTO workout_session (clientId, memberId, state, startedAt, endedAt, startExercises, performedExercises) " +
                    "VALUES ('a', 1, 'PENDING_UPLOAD', '2026-10-26T10:00:00+09:00', '2026-10-26T11:00:00+09:00', '[]', '[]')",
            )
        }

        helper.runMigrationsAndValidate(dbPath, 9, true).use { db ->
            db
                .query(
                    "SELECT memberId, state, endedAt, startExercises, performedExercises, newRecords, newBadges FROM workout_session",
                ).use {
                    assertEquals(1, it.count)
                    assertTrue(it.moveToFirst())
                    assertEquals(1L, it.getLong(0))
                    assertEquals("PENDING_UPLOAD", it.getString(1))
                    assertEquals("2026-10-26T11:00:00+09:00", it.getString(2))
                    assertEquals("[]", it.getString(3))
                    assertEquals("[]", it.getString(4))
                    assertTrue(it.isNull(5))
                    assertTrue(it.isNull(6))
                }
        }
    }

    @Test
    fun migrate3To4KeepsCaches() {
        helper.createDatabase(dbPath, 3).use { db ->
            db.execSQL("INSERT INTO routine_cache (id, payload) VALUES (7, '{\"id\":7}')")
            db.execSQL(
                "INSERT INTO exercise_catalog (id, nameKo, nameEn, bodyPart, equipment, recordType, weightType, sortOrder) " +
                    "VALUES (42, '바벨 벤치프레스', 'Barbell Bench Press', 'CHEST', 'BARBELL', 'WEIGHT_REPS', 'EXTERNAL', 0)",
            )
        }

        helper.runMigrationsAndValidate(dbPath, 4, true, NyamDatabase.MIGRATION_3_4).use { db ->
            db.query("SELECT payload FROM routine_cache WHERE id = 7").use {
                it.moveToFirst()
                assertEquals("{\"id\":7}", it.getString(0))
            }
            db.query("SELECT nameKo FROM exercise_catalog WHERE id = 42").use {
                it.moveToFirst()
                assertEquals("바벨 벤치프레스", it.getString(0))
            }
            db.query("SELECT COUNT(*) FROM workout_session").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
            // 검증 도우미는 색인 이름이 달라도 통과시키므로 직접 확인한다
            db
                .query(
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'workout_session' AND name NOT LIKE 'sqlite_%'",
                ).use {
                    it.moveToFirst()
                    assertEquals(1, it.count)
                    assertEquals("index_workout_session_memberId_state", it.getString(0))
                }
        }
    }

    /** 플랜 S15P31E101-119 T1. 자동 마이그레이션 5 → 6은 일정 사본 테이블만 더하고 기존 행을 남긴다. 구조는 6.json과 비교된다 */
    @Test
    fun migrate5To6AddsScheduleCache() {
        helper.createDatabase(dbPath, 5).use { db ->
            db.execSQL("INSERT INTO routine_cache (id, payload) VALUES (7, '{\"id\":7}')")
            db.execSQL(
                "INSERT INTO workout_session (clientId, memberId, state, startedAt, startExercises, performedExercises) " +
                    "VALUES ('a', 1, 'PENDING_UPLOAD', '2026-10-26T10:00:00+09:00', '[]', '[]')",
            )
        }

        helper.runMigrationsAndValidate(dbPath, 6, true).use { db ->
            db.query("SELECT payload FROM routine_cache WHERE id = 7").use {
                it.moveToFirst()
                assertEquals("{\"id\":7}", it.getString(0))
            }
            db.query("SELECT state FROM workout_session WHERE clientId = 'a'").use {
                it.moveToFirst()
                assertEquals("PENDING_UPLOAD", it.getString(0))
            }
            db.query("SELECT COUNT(*) FROM workout_schedule_cache").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
            db
                .query(
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'workout_schedule_cache' AND name NOT LIKE 'sqlite_%'",
                ).use {
                    it.moveToFirst()
                    assertEquals(1, it.count)
                    assertEquals("index_workout_schedule_cache_memberId_scheduledDate", it.getString(0))
                }
        }
    }

    /** 플랜 S15P31E101-341 T9. 자동 마이그레이션 6 → 7은 거절 코드 칸만 더하고 기존 행을 남긴다. 구조는 7.json과 비교된다 */
    @Test
    fun migrate6To7AddsRejectCode() {
        helper.createDatabase(dbPath, 6).use { db ->
            db.execSQL("INSERT INTO routine_cache (id, payload) VALUES (7, '{\"id\":7}')")
            db.execSQL(
                "INSERT INTO workout_session (clientId, memberId, state, startedAt, endedAt, startExercises, performedExercises) " +
                    "VALUES ('a', 1, 'NEEDS_ATTENTION', '2026-10-26T10:00:00+09:00', '2026-10-26T11:00:00+09:00', '[]', '[]')",
            )
            db.execSQL(
                "INSERT INTO workout_schedule_cache (id, memberId, routineId, scheduledDate) " +
                    "VALUES (3, 1, 7, '2026-10-30')",
            )
        }

        helper.runMigrationsAndValidate(dbPath, 7, true).use { db ->
            db.query("SELECT state, endedAt, rejectCode FROM workout_session WHERE clientId = 'a'").use {
                it.moveToFirst()
                assertEquals("NEEDS_ATTENTION", it.getString(0))
                assertEquals("2026-10-26T11:00:00+09:00", it.getString(1))
                assertTrue(it.isNull(2))
            }
            db.query("SELECT payload FROM routine_cache WHERE id = 7").use {
                it.moveToFirst()
                assertEquals("{\"id\":7}", it.getString(0))
            }
            db.query("SELECT COUNT(*) FROM workout_schedule_cache").use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
        }
    }

    /**
     * 플랜 S15P31E101-393 T1. MIGRATION_7_8은 회원을 모르는 루틴 사본을 지우고 회원 ID 칸을 둔 구조로 다시 만든다.
     * 운동 세션·카탈로그·일정 사본은 남긴다. 구조는 8.json과 비교된다
     */
    @Test
    fun migrate7To8ClearsRoutineCache() {
        helper.createDatabase(dbPath, 7).use { db ->
            db.execSQL("INSERT INTO routine_cache (id, payload) VALUES (7, '{\"id\":7}')")
            db.execSQL(
                "INSERT INTO workout_session (clientId, memberId, state, startedAt, startExercises, performedExercises) " +
                    "VALUES ('a', 1, 'PENDING_UPLOAD', '2026-10-26T10:00:00+09:00', '[]', '[]')",
            )
            db.execSQL(
                "INSERT INTO exercise_catalog (id, nameKo, nameEn, bodyPart, equipment, recordType, weightType, sortOrder) " +
                    "VALUES (42, '바벨 벤치프레스', 'Barbell Bench Press', 'CHEST', 'BARBELL', 'WEIGHT_REPS', 'EXTERNAL', 0)",
            )
            db.execSQL(
                "INSERT INTO workout_schedule_cache (id, memberId, routineId, scheduledDate) " +
                    "VALUES (3, 1, 7, '2026-10-30')",
            )
        }

        helper.runMigrationsAndValidate(dbPath, 8, true, NyamDatabase.MIGRATION_7_8).use { db ->
            for ((table, expected) in listOf(
                "routine_cache" to 0,
                "workout_session" to 1,
                "exercise_catalog" to 1,
                "workout_schedule_cache" to 1,
            )) {
                db.query("SELECT COUNT(*) FROM $table").use {
                    it.moveToFirst()
                    assertEquals(table, expected, it.getInt(0))
                }
            }
            // 검증 도우미는 색인 이름이 달라도 통과시키므로 직접 확인한다
            db
                .query(
                    "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'routine_cache' AND name NOT LIKE 'sqlite_%'",
                ).use {
                    it.moveToFirst()
                    assertEquals(1, it.count)
                    assertEquals("index_routine_cache_memberId", it.getString(0))
                }
        }
    }
}
