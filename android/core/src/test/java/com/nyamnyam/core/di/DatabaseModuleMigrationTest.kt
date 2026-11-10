package com.nyamnyam.core.di

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.nyamnyam.core.database.NyamDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * debug 자동 삭제 범위(플랜 S15P31E101-177 T1-T5). 옛 버전 파일을 만든 뒤 앱과 같은 [withNyamMigrations] 설정으로 연다.
 * 스키마 JSON은 테스트 assets로 읽는다(core/build.gradle.kts).
 */
@RunWith(RobolectricTestRunner::class)
class DatabaseModuleMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NyamDatabase::class.java)

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    // Windows에서 Room 드라이버가 역슬래시 경로를 거절하므로 절대 경로를 넘긴다(NyamDatabaseMigrationTest와 같다)
    private val dbPath: String = context.getDatabasePath("fallback-test.db").absolutePath

    private var database: NyamDatabase? = null

    @After
    fun tearDown() {
        database?.close()
    }

    /** [destructiveFrom]가 null이면 제품 기본값을 쓴다. 정책을 일부러 바꾸는 테스트만 넘긴다 */
    private fun open(
        debug: Boolean,
        destructiveFrom: IntArray? = null,
    ): NyamDatabase =
        Room
            .databaseBuilder(context, NyamDatabase::class.java, dbPath)
            .run { if (destructiveFrom == null) withNyamMigrations(debug) else withNyamMigrations(debug, destructiveFrom) }
            .allowMainThreadQueries()
            .build()
            .also { database = it }

    private fun NyamDatabase.count(table: String): Int =
        openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test
    fun debugRecreatesPreDemoVersionWithoutPath() {
        helper.createDatabase(dbPath, 2).use { db ->
            db.execSQL(
                "INSERT INTO exercise_catalog (id, nameKo, nameEn, bodyPart, equipment, recordType, weightType, sortOrder) " +
                    "VALUES (42, '바벨 벤치프레스', 'Barbell Bench Press', 'CHEST', 'BARBELL', 'WEIGHT_REPS', 'EXTERNAL', 0)",
            )
        }

        open(debug = true).let { db ->
            assertEquals(9, db.openHelper.writableDatabase.version)
            assertEquals(0, db.count("exercise_catalog"))
            assertEquals(0, db.count("workout_schedule_cache"))
        }
    }

    @Test
    fun debugMigratesWhenPathExists() {
        helper.createDatabase(dbPath, 5).use { db ->
            db.execSQL(
                "INSERT INTO workout_session (clientId, memberId, state, startedAt, startExercises, performedExercises) " +
                    "VALUES ('a', 1, 'PENDING_UPLOAD', '2026-10-26T10:00:00+09:00', '[]', '[]')",
            )
        }

        open(debug = true).let { db ->
            assertEquals(9, db.openHelper.writableDatabase.version)
            db.openHelper.writableDatabase.query("SELECT state FROM workout_session WHERE clientId = 'a'").use {
                it.moveToFirst()
                assertEquals("PENDING_UPLOAD", it.getString(0))
            }
        }
    }

    /** 데모 이후 버전의 누락을 대신한다. v2를 자동 삭제 대상에서 빼면 2 → 9 경로가 없어 debug도 종료해야 한다. */
    @Test
    fun debugFailsWhenMigrationMissingAfterDemo() {
        helper.createDatabase(dbPath, 2).close()

        open(debug = true, destructiveFrom = intArrayOf(1)).let { db ->
            assertThrows(IllegalStateException::class.java) { db.openHelper.writableDatabase }
        }
    }

    @Test
    fun debugRecreatesOnDowngrade() {
        helper.createDatabase(dbPath, 9).use { db ->
            db.execSQL("INSERT INTO routine_cache (id, memberId, payload) VALUES (7, 1, '{\"id\":7}')")
            db.execSQL("PRAGMA user_version = 10")
        }

        open(debug = true).let { db ->
            assertEquals(9, db.openHelper.writableDatabase.version)
            assertEquals(0, db.count("routine_cache"))
        }
    }

    @Test
    fun releaseFailsWithoutPath() {
        helper.createDatabase(dbPath, 2).close()

        open(debug = false).let { db ->
            assertThrows(IllegalStateException::class.java) { db.openHelper.writableDatabase }
        }
    }
}
