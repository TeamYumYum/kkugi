package com.nyamnyam.core.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 일정 사본 테이블을 실제 Room으로 검사한다. 플랜 S15P31E101-119 T2와 리뷰 A·E */
@RunWith(RobolectricTestRunner::class)
class WorkoutScheduleCacheDaoTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: NyamDatabase

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        database = Room.databaseBuilder(context, NyamDatabase::class.java, DB_NAME).build()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DB_NAME)
    }

    private val dao get() = database.workoutScheduleCacheDao()

    @Test
    fun replaceAllAndReadRange() =
        runBlocking {
            dao.replaceAll(
                listOf(
                    row(9, "2026-10-28"),
                    row(3, "2026-10-28", completedSessionId = 40),
                    row(5, "2026-10-26", routineId = null, completedSessionId = 41),
                    row(7, "2026-11-02"),
                    row(8, "2026-10-27", member = 2),
                ),
            )

            // 양 끝 포함, 예정일·ID 오름차순, 그 회원의 행만(리뷰 A)
            assertEquals(listOf(5L, 3L, 9L), dao.getBetween(1, "2026-10-26", "2026-10-28").map { it.id })
            assertEquals(row(5, "2026-10-26", routineId = null, completedSessionId = 41), dao.getById(1, 5))
            assertNull(dao.getById(1, 8))
            assertEquals(listOf(8L), dao.getBetween(2, "2026-10-01", "2026-10-31").map { it.id })

            dao.replaceAll(listOf(row(11, "2026-10-27")))

            assertEquals(listOf(11L), dao.getBetween(1, "2026-01-01", "2027-12-31").map { it.id })
            assertNull(dao.getById(1, 9))
            assertNull(dao.getById(2, 8))
        }

    /** 리뷰 E. 교체 중 삽입이 실패하면(중복 키) 지운 기존 행이 되살아나고 새 행은 남지 않는다 */
    @Test
    fun failedReplaceKeepsExistingRows() =
        runBlocking {
            dao.replaceAll(listOf(row(1, "2026-10-26"), row(2, "2026-10-27")))

            try {
                dao.replaceAll(listOf(row(3, "2026-10-28"), row(3, "2026-10-29")))
                fail("중복 키 삽입은 실패해야 한다")
            } catch (_: SQLiteConstraintException) {
            }

            assertEquals(listOf(1L, 2L), dao.getBetween(1, "2026-01-01", "2027-12-31").map { it.id })
        }

    /** 플랜 S15P31E101-332 대체 검증. 쓰기 응답 한 행을 넣거나 덮어쓴다 */
    @Test
    fun upsertInsertsOrReplacesById() =
        runBlocking {
            dao.replaceAll(listOf(row(1, "2026-10-26"), row(2, "2026-10-27")))

            dao.upsert(row(1, "2026-10-30"))
            dao.upsert(row(3, "2026-10-28"))

            assertEquals(listOf(2L, 3L, 1L), dao.getBetween(1, "2026-01-01", "2027-12-31").map { it.id })
            assertEquals(row(1, "2026-10-30"), dao.getById(1, 1))
        }

    /** 플랜 S15P31E101-332 대체 검증. 그 회원의 행만 지운다 */
    @Test
    fun deleteByIdOnlyTouchesThatMember() =
        runBlocking {
            dao.replaceAll(listOf(row(1, "2026-10-26"), row(2, "2026-10-27", member = 2)))

            dao.deleteById(1, 1)
            dao.deleteById(1, 2)

            assertNull(dao.getById(1, 1))
            assertEquals(row(2, "2026-10-27", member = 2), dao.getById(2, 2))
        }

    private fun row(
        id: Long,
        date: String,
        member: Long = 1,
        routineId: Long? = 1,
        completedSessionId: Long? = null,
    ) = WorkoutScheduleCacheEntity(id, member, routineId, date, completedSessionId)

    private companion object {
        const val DB_NAME = "workout-schedule-test.db"
    }
}
