package com.nyamnyam.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** 운동 세션 테이블을 실제 Room(파일 DB)으로 검사한다. 플랜 S15P31E101-112 T1-T5 */
@RunWith(RobolectricTestRunner::class)
class WorkoutSessionDaoTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: NyamDatabase

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        database = open()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DB_NAME)
    }

    private fun open(): NyamDatabase = Room.databaseBuilder(context, NyamDatabase::class.java, DB_NAME).build()

    private val dao get() = database.workoutSessionDao()

    @Test
    fun sessionSurvivesReopen() =
        runBlocking {
            dao.insertIfNoneInProgress(session("a", memberId = 1))
            dao.updateProgress(
                memberId = 1,
                clientId = "a",
                performedExercises = COMPLETED_JSON,
                currentExerciseOrder = 1,
                currentSetNo = 2,
                restEndsAtEpochMillis = 1_000_090_000,
                restExerciseOrder = 1,
                restSetNo = 1,
            )
            database.close()
            database = open()

            val restored = dao.getInProgress(1)!!
            assertEquals(COMPLETED_JSON, restored.performedExercises)
            assertEquals("[]", restored.startExercises)
            assertEquals(1, restored.currentExerciseOrder)
            assertEquals(2, restored.currentSetNo)
            assertEquals(1_000_090_000L, restored.restEndsAtEpochMillis)
            assertEquals(1, restored.restExerciseOrder)
            assertEquals(1, restored.restSetNo)
        }

    @Test
    fun otherMemberSeesNothing() =
        runBlocking {
            dao.insertIfNoneInProgress(session("a", memberId = 1))
            dao.insert(session("b", memberId = 1, state = "PENDING_UPLOAD"))

            assertNull(dao.getInProgress(2))
            assertNull(dao.get(2, "a"))
            assertTrue(dao.getUnsent(2).isEmpty())
            assertEquals(0, dao.countUnsent(2))
            // 다른 회원 이름으로는 바꾸거나 지우지 못한다
            assertEquals(0, dao.updateProgress(2, "a", "[]", null, null, null, null, null))
            assertEquals(0, dao.finish(2, "a", "2026-10-26T11:00:00+09:00"))
            dao.deleteInProgress(2, "a")
            dao.updateUploadState(2, "b", "SAVED", null)
            assertEquals("IN_PROGRESS", dao.get(1, "a")!!.state)
            assertEquals("PENDING_UPLOAD", dao.get(1, "b")!!.state)
        }

    @Test
    fun oneInProgressPerMember() =
        runBlocking {
            assertTrue(dao.insertIfNoneInProgress(session("a", memberId = 1)))
            assertFalse(dao.insertIfNoneInProgress(session("b", memberId = 1)))
            assertTrue(dao.insertIfNoneInProgress(session("c", memberId = 2)))

            assertNull(dao.get(1, "b"))
            assertEquals("a", dao.getInProgress(1)!!.clientId)
            assertEquals("c", dao.getInProgress(2)!!.clientId)
        }

    /** 플랜 S15P31E101-326 T12. 진행 중과 다른 회원의 세션은 빠지고 전송 상태와 무관하게 시작 시각 최신순이다 */
    @Test
    fun getEndedExcludesInProgressAndOtherMember() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "SAVED"))
            dao.insert(session("b", memberId = 1, state = "PENDING_UPLOAD"))
            dao.insert(session("c", memberId = 1, state = "NEEDS_ATTENTION"))
            dao.insert(session("d", memberId = 1))
            dao.insert(session("e", memberId = 2, state = "SAVED"))

            assertEquals(listOf("c", "b", "a"), dao.getEnded(1).map { it.clientId })
            assertEquals(listOf("e"), dao.getEnded(2).map { it.clientId })
            assertTrue(dao.getEnded(3).isEmpty())
        }

    @Test
    fun countUnsentPerMember() =
        runBlocking {
            dao.insert(session("a", memberId = 1))
            dao.insert(session("b", memberId = 1, state = "PENDING_UPLOAD"))
            dao.insert(session("c", memberId = 1, state = "NEEDS_ATTENTION"))
            dao.insert(session("d", memberId = 1, state = "SAVED"))
            dao.insert(session("e", memberId = 2, state = "PENDING_UPLOAD"))

            assertEquals(3, dao.countUnsent(1))
            assertEquals(1, dao.countUnsent(2))
            assertEquals(listOf("b", "c"), dao.getUnsent(1).map { it.clientId })
        }

    /** 플랜 S15P31E101-341 T5. 거절 코드는 상태와 함께 쓰이고 다른 상태로 바꾸면 지워진다. 다른 회원·진행 중 행은 그대로다 */
    @Test
    fun updateUploadStateWritesRejectCode() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "UPLOADING"))
            dao.insert(session("b", memberId = 2, state = "UPLOADING"))
            dao.insert(session("c", memberId = 1))

            dao.updateUploadState(1, "a", "NEEDS_ATTENTION", "INVALID_INPUT")
            dao.updateUploadState(1, "b", "NEEDS_ATTENTION", "INVALID_INPUT")
            dao.updateUploadState(1, "c", "NEEDS_ATTENTION", "INVALID_INPUT")
            assertEquals("INVALID_INPUT", dao.get(1, "a")!!.rejectCode)
            assertNull(dao.get(2, "b")!!.rejectCode)
            assertEquals("UPLOADING", dao.get(2, "b")!!.state)
            assertNull(dao.get(1, "c")!!.rejectCode)
            assertEquals("IN_PROGRESS", dao.get(1, "c")!!.state)

            dao.updateUploadState(1, "a", "PENDING_UPLOAD", null)
            assertEquals("PENDING_UPLOAD", dao.get(1, "a")!!.state)
            assertNull(dao.get(1, "a")!!.rejectCode)
        }

    /** 결과가 없는 행에는 최초 응답의 새 기록과 새 뱃지를 함께 남긴다. */
    @Test
    fun recordUploadResultStoresFirstResponse() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "UPLOADING"))
            val before = dao.get(1, "a")!!
            assertNull(before.newRecords)
            assertNull(before.newBadges)

            dao.recordUploadResult(1, "a", NEW_RECORDS_JSON, NEW_BADGES_JSON)

            val stored = dao.get(1, "a")!!
            assertEquals(NEW_RECORDS_JSON, stored.newRecords)
            assertEquals(NEW_BADGES_JSON, stored.newBadges)
        }

    /** 재전송 응답이 빈 목록이어도 최초 응답의 두 값을 보존한다. */
    @Test
    fun recordUploadResultPreservesFirstResponseOnEmptyRetry() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "UPLOADING"))
            dao.recordUploadResult(1, "a", NEW_RECORDS_JSON, NEW_BADGES_JSON)

            dao.recordUploadResult(1, "a", "[]", "[]")

            val stored = dao.get(1, "a")!!
            assertEquals(NEW_RECORDS_JSON, stored.newRecords)
            assertEquals(NEW_BADGES_JSON, stored.newBadges)
        }

    /** 최초 응답의 뱃지가 빈 목록이어도 결과를 남기고 재전송에서 보존한다. */
    @Test
    fun recordUploadResultPreservesFirstResponseWithEmptyBadges() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "UPLOADING"))

            dao.recordUploadResult(1, "a", NEW_RECORDS_JSON, "[]")

            val first = dao.get(1, "a")!!
            assertEquals(NEW_RECORDS_JSON, first.newRecords)
            assertEquals("[]", first.newBadges)

            dao.recordUploadResult(1, "a", "[]", "[]")

            assertEquals(first, dao.get(1, "a"))
        }

    /** 다른 회원 ID로 결과를 쓰면 소유 회원의 행 전체가 그대로 남는다. */
    @Test
    fun recordUploadResultDoesNotChangeOtherMembersSession() =
        runBlocking {
            val original = session("a", memberId = 1, state = "UPLOADING")
            dao.insert(original)

            dao.recordUploadResult(2, "a", NEW_RECORDS_JSON, NEW_BADGES_JSON)

            assertEquals(original, dao.get(1, "a"))
        }

    /** 결과를 쓴 뒤 파일 DB를 닫고 다시 열어도 두 값을 보존한다. */
    @Test
    fun recordUploadResultSurvivesReopen() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "UPLOADING"))
            dao.recordUploadResult(1, "a", NEW_RECORDS_JSON, NEW_BADGES_JSON)

            database.close()
            database = open()

            val restored = dao.get(1, "a")!!
            assertEquals(NEW_RECORDS_JSON, restored.newRecords)
            assertEquals(NEW_BADGES_JSON, restored.newBadges)
        }

    @Test
    fun cancelDeletesOnlyInProgress() =
        runBlocking {
            dao.insert(session("a", memberId = 1))
            dao.insert(session("b", memberId = 1, state = "PENDING_UPLOAD"))

            dao.deleteInProgress(1, "a")
            dao.deleteInProgress(1, "b")

            assertNull(dao.get(1, "a"))
            assertEquals("PENDING_UPLOAD", dao.get(1, "b")!!.state)
        }

    @Test
    fun finishEndsOnlyInProgressAndClearsRest() =
        runBlocking {
            dao.insert(session("a", memberId = 1).copy(restEndsAtEpochMillis = 5, restExerciseOrder = 1, restSetNo = 1))

            assertEquals(1, dao.finish(1, "a", "2026-10-26T11:00:00+09:00"))
            assertEquals(0, dao.finish(1, "a", "2026-10-26T12:00:00+09:00"))
            // 종료한 세션은 진행 중 갱신으로 되살아나지 않는다
            assertEquals(0, dao.updateProgress(1, "a", "[]", null, null, null, null, null))

            val ended = dao.get(1, "a")!!
            assertEquals("PENDING_UPLOAD", ended.state)
            assertEquals("2026-10-26T11:00:00+09:00", ended.endedAt)
            assertNull(ended.restEndsAtEpochMillis)
        }

    /**
     * 회원당 진행 중 하나는 조회와 삽입을 한 트랜잭션으로 묶어 지킨다. 동시 시작을 결정적으로 재현하는 테스트는 불안정하고,
     * `@Transaction`은 CLASS 보존이라 실행 중에 읽을 수 없다. 그래서 소스에서 제거 회귀를 잡는다(리뷰 F2). 작업 디렉터리는 모듈 폴더다
     */
    @Test
    fun startChecksAndInsertsInOneTransaction() {
        val source = File("src/main/java/com/nyamnyam/core/database/WorkoutSessionDao.kt").readText()
        assertTrue(Regex("""@Transaction\s+suspend fun insertIfNoneInProgress\(""").containsMatchIn(source))
    }

    /** 플랜 S15P31E101-286 T6. 탈퇴 정리는 그 회원의 행을 상태와 관계없이 모두 지우고 다른 회원의 행은 남긴다(설계 결정 6) */
    @Test
    fun deleteAllOfMemberRemovesOnlyThatMember() =
        runBlocking {
            dao.insertIfNoneInProgress(session("a", memberId = 1))
            dao.insert(session("b", memberId = 1, state = "PENDING_UPLOAD"))
            dao.insert(session("c", memberId = 1, state = "SAVED"))
            dao.insert(session("d", memberId = 2, state = "PENDING_UPLOAD"))

            dao.deleteAllOfMember(1)

            assertNull(dao.getInProgress(1))
            assertNull(dao.get(1, "c"))
            assertEquals(0, dao.countUnsent(1))
            assertEquals(listOf("d"), dao.getUnsent(2).map { it.clientId })
        }

    /** 플랜 S15P31E101-117 T1. 현재 회원의 종료 기록 중 종료 날짜가 기간 안인 것만 읽는다. 경계는 한국 날짜다 */
    @Test
    fun finishedBetweenReadsOnlyMembersFinishedRecordsInRange() =
        runBlocking {
            dao.insertIfNoneInProgress(session("a", memberId = 1))
            dao.insert(session("b", memberId = 1, state = "PENDING_UPLOAD", endedAt = "2026-10-31T23:59:59+09:00"))
            dao.insert(session("c", memberId = 1, state = "SAVED", endedAt = "2026-10-01T00:00:00+09:00"))
            dao.insert(session("d", memberId = 1, state = "NEEDS_ATTENTION", endedAt = "2026-11-01T00:00:00+09:00"))
            dao.insert(session("e", memberId = 1, state = "UPLOADING", endedAt = "2026-09-30T23:59:59+09:00"))
            dao.insert(session("f", memberId = 2, state = "SAVED", endedAt = "2026-10-15T10:00:00+09:00"))

            val found = dao.getFinishedBetween(1, "2026-10-01", "2026-10-31")

            assertEquals(setOf("b", "c"), found.map { it.clientId }.toSet())
        }

    /** 플랜 S15P31E101-102 리뷰 F1 (1): 관찰도 소유 회원으로 거른다 */
    @Test
    fun observeOnlyOwnMember() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "PENDING_UPLOAD"))

            assertEquals("a", withTimeout(TIMEOUT_MILLIS) { dao.observe(1, "a").first() }?.clientId)
            assertNull(withTimeout(TIMEOUT_MILLIS) { dao.observe(2, "a").first() })
        }

    /** 플랜 S15P31E101-102 리뷰 F1 (2): 구독을 유지한 채 전송 상태를 바꾸면 바꿀 때마다 새 상태가 온다(완료 화면) */
    @Test
    fun observeReemitsOnUploadStateChange() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "PENDING_UPLOAD"))
            val states = Channel<String?>(Channel.UNLIMITED)
            val job = launch(Dispatchers.IO) { dao.observe(1, "a").collect { states.send(it?.state) } }

            var last = states.next(previous = null)
            assertEquals("PENDING_UPLOAD", last)
            for (state in listOf("UPLOADING", "SAVED")) {
                dao.updateUploadState(1, "a", state, null)
                last = states.next(previous = last)
                assertEquals(state, last)
            }
            job.cancel()
        }

    /** Room은 테이블 변경마다 같은 값을 다시 낼 수 있어 직전 값과 다른 다음 값을 기다린다 */
    private suspend fun Channel<String?>.next(previous: String?): String? =
        withTimeout(TIMEOUT_MILLIS) {
            var value: String?
            do {
                value = receive()
            } while (value == previous)
            value
        }

    /** 플랜 S15P31E101-119 T3. 같은 일정의 세션 행이 있거나 진행 중 세션이 있으면 넣지 않는다(D48) */
    @Test
    fun insertIfScheduleFree() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "PENDING_UPLOAD", scheduleId = 5))
            assertFalse(dao.insertIfScheduleFree(session("b", memberId = 1, scheduleId = 5)))

            dao.insert(session("c", memberId = 2, scheduleId = 6))
            assertFalse(dao.insertIfScheduleFree(session("d", memberId = 2, scheduleId = 7)))

            assertTrue(dao.insertIfScheduleFree(session("e", memberId = 1, scheduleId = 8)))
            assertEquals(8L, dao.getInProgress(1)!!.scheduleId)
            assertNull(dao.get(1, "b"))
            assertNull(dao.get(2, "d"))
        }

    /** T4. 그 회원이 일정에서 시작한 세션만 상태와 관계없이 온다 */
    @Test
    fun getScheduleLinks() =
        runBlocking {
            dao.insert(session("a", memberId = 1, state = "SAVED", scheduleId = 5))
            dao.insert(session("b", memberId = 1, scheduleId = 6))
            dao.insert(session("c", memberId = 1, state = "PENDING_UPLOAD"))
            dao.insert(session("d", memberId = 2, state = "SAVED", scheduleId = 7))

            val links = dao.getScheduleSessions(1).sortedBy { it.clientId }

            assertEquals(listOf("a", "b"), links.map { it.clientId })
            assertEquals(listOf(5L, 6L), links.map { it.scheduleId })
            assertEquals(listOf("SAVED", "IN_PROGRESS"), links.map { it.state })
            assertEquals("2026-10-26T10:00:00+09:00", links[0].startedAt)
        }

    private fun session(
        clientId: String,
        memberId: Long,
        state: String = "IN_PROGRESS",
        endedAt: String? = null,
        scheduleId: Long? = null,
    ) = WorkoutSessionEntity(
        clientId = clientId,
        memberId = memberId,
        state = state,
        startedAt = "2026-10-26T10:00:0${clientId.first() - 'a'}+09:00",
        endedAt = endedAt,
        routineId = null,
        scheduleId = scheduleId,
        scheduledDate = null,
        routineName = null,
        startExercises = "[]",
        performedExercises = "[]",
        currentExerciseOrder = null,
        currentSetNo = null,
        restEndsAtEpochMillis = null,
        restExerciseOrder = null,
        restSetNo = null,
    )

    private companion object {
        const val DB_NAME = "workout-session-test.db"
        const val TIMEOUT_MILLIS = 5_000L
        const val COMPLETED_JSON = """[{"sortOrder":1,"sets":[{"setNo":1,"status":"COMPLETED"}]}]"""
        const val NEW_RECORDS_JSON = """[{"exerciseId":1,"recordType":"MAX_WEIGHT","value":100}]"""
        const val NEW_BADGES_JSON = """[{"code":"FIRST_WORKOUT"}]"""
    }
}
