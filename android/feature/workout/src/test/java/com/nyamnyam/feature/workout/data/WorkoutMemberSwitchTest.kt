package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthTokenStore
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.upload.FakeUploadService
import com.nyamnyam.feature.workout.data.upload.UploadRun
import com.nyamnyam.feature.workout.data.upload.WorkoutSessionUploader
import com.nyamnyam.feature.workout.di.WorkoutRepositoryModule
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.util.UUID

/** 플랜 S15P31E101-325 T1-T6. 요구사항 2.9장 표의 "미전송 운동 기록" 열을 실제 [AuthSession]과 DI 위임으로 확인한다 */
class WorkoutMemberSwitchTest {
    private val tokens = MemoryTokenStore()
    private val sessionStore = MemorySessionStore()
    private val auth = AuthSession(tokens, sessionStore)
    private val members = WorkoutRepositoryModule.provideCurrentMemberIdProvider(auth)
    private val dao = FakeWorkoutSessionDao()
    private val repository = DefaultWorkoutSessionRepository(dao, FakeRecordWorkoutService(), members)
    private val service = FakeUploadService()
    private val uploader = WorkoutSessionUploader(repository, members, service)

    @Test
    fun signedInMemberSessionIsKeptAndSent() =
        runTest {
            auth.signIn(TOKENS_1, 1)
            val id = finished()

            assertEquals(listOf(id), repository.getUnsentSessions().map { it.clientId })
            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(listOf(UUID.fromString(id)), service.saved.keys.toList())
            assertEquals(WorkoutSessionState.SAVED, state(id))
        }

    @Test
    fun signOutHidesButKeeps() =
        runTest {
            val (active, done) = memberOneLeavesSessions()
            auth.signOut(SignOutReason.LOGGED_OUT)

            assertHiddenAndKept(active, done)
        }

    @Test
    fun expiryHidesButKeeps() =
        runTest {
            val (active, done) = memberOneLeavesSessions()
            auth.expire(TOKENS_1.refreshToken)

            assertHiddenAndKept(active, done)
        }

    @Test
    fun otherMemberLoginIsolates() =
        runTest {
            val (active, done) = memberOneLeavesSessions()
            auth.signOut(SignOutReason.LOGGED_OUT)
            auth.signIn(TOKENS_2, 2)

            assertNull(repository.getActiveSession())
            assertTrue(repository.getUnsentSessions().isEmpty())
            assertEquals(UploadRun.DONE, uploader.uploadPending())
            assertTrue(service.requests.isEmpty())
            assertTrue(repository.start(session(UUID.randomUUID().toString())))
            assertTrue(dao.rows.keys.containsAll(listOf(active, done)))
        }

    @Test
    fun sameMemberReloginRestoresAndSends() =
        runTest {
            val (active, done) = memberOneLeavesSessions()
            auth.signOut(SignOutReason.LOGGED_OUT)
            auth.signIn(TOKENS_2, 2)
            val otherDone = finished()
            auth.signOut(SignOutReason.LOGGED_OUT)
            auth.signIn(TOKENS_1, 1)

            assertEquals(active, repository.getActiveSession()?.clientId)
            assertEquals(UploadRun.DONE, uploader.uploadPending())

            assertEquals(listOf(UUID.fromString(done)), service.saved.keys.toList())
            assertEquals(WorkoutSessionState.SAVED, state(done))
            assertEquals(WorkoutSessionState.PENDING_UPLOAD, state(otherDone))
        }

    @Test
    fun unreadableSessionStoreSendsNothingAndKeepsRows() =
        runTest {
            auth.signIn(TOKENS_1, 1)
            val id = finished()
            sessionStore.failRead = true

            try {
                uploader.uploadPending()
                fail("저장소를 읽지 못하면 예외가 그대로 나가야 한다")
            } catch (_: IOException) {
            }
            assertTrue(service.requests.isEmpty())
            assertEquals(WorkoutSessionState.PENDING_UPLOAD, state(id))

            sessionStore.failRead = false
            assertEquals(UploadRun.DONE, uploader.uploadPending())
            assertEquals(WorkoutSessionState.SAVED, state(id))
        }

    /** 회원 1로 로그인해 진행 중 세션 하나와 종료한 세션 하나를 남긴다 */
    private suspend fun memberOneLeavesSessions(): Pair<String, String> {
        auth.signIn(TOKENS_1, 1)
        val done = finished()
        val active = UUID.randomUUID().toString()
        assertTrue(repository.start(session(active, START.plusSeconds(3600))))
        return active to done
    }

    private suspend fun assertHiddenAndKept(
        active: String,
        done: String,
    ) {
        assertNull(repository.getActiveSession())
        assertTrue(repository.getUnsentSessions().isEmpty())
        assertFalse(repository.start(session(UUID.randomUUID().toString())))
        assertEquals(UploadRun.DONE, uploader.uploadPending())
        assertTrue(service.requests.isEmpty())
        assertEquals(setOf(active, done), dao.rows.keys)
        assertEquals(WorkoutSessionState.IN_PROGRESS, state(active))
        assertEquals(WorkoutSessionState.PENDING_UPLOAD, state(done))
    }

    private suspend fun finished(): String {
        val id = UUID.randomUUID().toString()
        assertTrue(repository.start(session(id)))
        repository.finish(id, START.plusSeconds(600))
        return id
    }

    private fun state(clientId: String) = WorkoutSessionState.valueOf(dao.rows.getValue(clientId).state)

    private class MemoryTokenStore : AuthTokenStore {
        private var tokens: AuthTokens? = null

        override suspend fun read(): AuthTokens? = tokens

        override suspend fun save(tokens: AuthTokens) {
            this.tokens = tokens
        }

        override suspend fun clear() {
            tokens = null
        }

        override suspend fun replaceIfRefreshMatches(
            expectedRefreshToken: String,
            tokens: AuthTokens,
        ): Boolean = error("재발급은 쓰지 않는다")

        override fun accessTokenForRequest(): String? = tokens?.accessToken
    }

    /** [failRead]면 파일 오류처럼 읽기에 실패한다 */
    private class MemorySessionStore : MemberSessionStore {
        private var session = MemberSession()
        var failRead = false

        override suspend fun read(): MemberSession = if (failRead) throw IOException("파일 오류") else session

        override suspend fun update(transform: (MemberSession) -> MemberSession) {
            session = transform(session)
        }
    }

    private companion object {
        val START: Instant = Instant.parse("2026-10-28T01:00:00Z")
        val TOKENS_1 = AuthTokens("access-1", "refresh-1")
        val TOKENS_2 = AuthTokens("access-2", "refresh-2")

        fun session(
            clientId: String,
            startedAt: Instant = START,
        ) = WorkoutSession(
            clientId = clientId,
            startedAt = startedAt,
            source = null,
            startExercises = emptyList(),
            performedExercises = emptyList(),
        )
    }
}
