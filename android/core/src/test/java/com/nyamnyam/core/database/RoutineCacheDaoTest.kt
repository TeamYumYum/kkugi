package com.nyamnyam.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 루틴 사본 테이블의 회원 조건을 실제 Room으로 검사한다. 플랜 S15P31E101-393 T2·T3 */
@RunWith(RobolectricTestRunner::class)
class RoutineCacheDaoTest {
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

    private val dao get() = database.routineCacheDao()

    @Test
    fun readsAndDeletesOnlyMembersRows() =
        runBlocking {
            dao.insertAll(listOf(row(10, member = 1), row(20, member = 2)))

            assertEquals(listOf(10L), dao.getAll(1).map { it.id })
            assertEquals(row(10, member = 1), dao.getById(1, 10))
            assertNull(dao.getById(1, 20))

            dao.deleteById(1, 20)

            assertEquals(listOf(20L), dao.getAll(2).map { it.id })
        }

    @Test
    fun replaceAllDropsOtherMembersRows() =
        runBlocking {
            dao.insertAll(listOf(row(10, member = 1), row(20, member = 2)))

            dao.replaceAll(listOf(row(30, member = 2)))

            assertEquals(emptyList<RoutineCacheEntity>(), dao.getAll(1))
            assertEquals(listOf(30L), dao.getAll(2).map { it.id })
        }

    private fun row(
        id: Long,
        member: Long,
    ) = RoutineCacheEntity(id, memberId = member, payload = "{\"id\":$id}")

    private companion object {
        const val DB_NAME = "routine-cache-dao-test.db"
    }
}
