package com.nyamnyam.core.auth

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 로그인 상태와 로컬 로그아웃(S15P31E101-134 설계 결정 6). */
class AuthSessionTest {
    private val tokens = AuthTokens(accessToken = "a1", refreshToken = "r1")

    @Test
    fun signOutClearsTokensAndResetsSession() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val sessionStore =
                MemoryMemberSessionStore(MemberSession(onboarded = true, lastProvider = "kakao", socialName = "지현", memberId = MEMBER_ID))
            val session = AuthSession(tokenStore, sessionStore)
            session.load()
            assertEquals(MEMBER_ID, session.currentMemberId())

            session.signOut(SignOutReason.LOGGED_OUT)

            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(onboarded = false, lastProvider = "kakao", socialName = null), sessionStore.session)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
            assertNull(session.currentMemberId())
            // 직접 로그아웃은 만료 안내를 부르지 않는다
            assertFalse(session.consumeExpiredNotice())
        }

    @Test
    fun stateFollowsStoredTokens() =
        runTest {
            val empty = AuthSession(MemoryAuthTokenStore(), MemoryMemberSessionStore())
            assertEquals(AuthState.Unknown, empty.state.value)
            empty.load()
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), empty.state.value)

            val stored = AuthSession(MemoryAuthTokenStore(tokens), MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID)))
            stored.load()
            assertEquals(AuthState.SignedIn, stored.state.value)

            // 만료로 로그아웃된 뒤 다시 로그인하면 이전 만료 이유가 남지 않는다
            val tokenStore = MemoryAuthTokenStore(tokens)
            val expired = AuthSession(tokenStore, MemoryMemberSessionStore())
            expired.expire(rejectedRefreshToken = "r1")
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), expired.state.value)
            val renewed = AuthTokens(accessToken = "a2", refreshToken = "r2")
            expired.signIn(renewed, MEMBER_ID)
            assertEquals(AuthState.SignedIn, expired.state.value)
            assertEquals(renewed, tokenStore.tokens)
            assertFalse(expired.consumeExpiredNotice())
            // 처음 읽기는 이미 정해진 상태를 덮어쓰지 않는다
            expired.load()
            assertEquals(AuthState.SignedIn, expired.state.value)
        }

    @Test
    fun expiredNoticeIsConsumedOnce() =
        runTest {
            val session = AuthSession(MemoryAuthTokenStore(tokens), MemoryMemberSessionStore())

            session.expire(rejectedRefreshToken = "r1")

            assertEquals(true, session.consumeExpiredNotice())
            assertFalse(session.consumeExpiredNotice())
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), session.state.value)
        }

    @Test
    fun expireIgnoresStaleRefreshToken() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(AuthTokens(accessToken = "a2", refreshToken = "r2"))
            val session = AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID)))
            session.load()

            // 거절된 값이 이미 바뀐 토큰이면 로그아웃하지 않는다
            session.expire(rejectedRefreshToken = "r1")

            assertEquals(AuthState.SignedIn, session.state.value)
            assertEquals("a2", tokenStore.tokens?.accessToken)
        }

    /** 직접 로그아웃 중에 재발급 거절로 [AuthSession.expire]가 와도 상태가 한 번도 만료가 되지 않고 안내도 없다(설계 결정 9) */
    @Test
    fun expireDuringLogoutIsNotExpired() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val session = AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID)))
            session.load()
            val history = mutableListOf<AuthState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { session.state.toList(history) }

            session.loggingOut {
                session.expire(rejectedRefreshToken = "r1")
                assertNull(tokenStore.tokens)
                assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
                assertFalse(session.consumeExpiredNotice())
                session.signOut(SignOutReason.LOGGED_OUT)
            }

            assertFalse(AuthState.SignedOut(SignOutReason.EXPIRED) in history)
            assertFalse(session.consumeExpiredNotice())
            // 로그아웃이 끝나면 다시 로그인한 뒤의 거절은 그대로 만료다
            session.signIn(tokens, MEMBER_ID)
            session.expire(rejectedRefreshToken = "r1")
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), session.state.value)
        }

    /** 로그아웃 진행 표시는 실패나 취소로 끝나도 풀려, 그 뒤의 진짜 만료를 가리지 않는다 */
    @Test
    fun loggingOutMarkIsReleasedOnFailure() =
        runTest {
            val session = AuthSession(MemoryAuthTokenStore(tokens), MemoryMemberSessionStore())

            val failure = runCatching { session.loggingOut { error("서버 로그아웃 실패") } }
            val cancelled = launch { session.loggingOut { awaitCancellation() } }
            runCurrent()
            cancelled.cancelAndJoin()

            assertTrue(failure.isFailure)
            session.expire(rejectedRefreshToken = "r1")
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), session.state.value)
            assertTrue(session.consumeExpiredNotice())
        }

    @Test
    fun signInSavesMemberId() =
        runTest {
            val tokenStore = MemoryAuthTokenStore()
            val sessionStore = MemoryMemberSessionStore(MemberSession(lastProvider = "kakao"))
            val session = AuthSession(tokenStore, sessionStore)

            session.signIn(tokens, MEMBER_ID)

            assertEquals(AuthState.SignedIn, session.state.value)
            assertEquals(tokens, tokenStore.tokens)
            assertEquals(MemberSession(lastProvider = "kakao", memberId = MEMBER_ID), sessionStore.session)
            assertEquals(MEMBER_ID, session.currentMemberId())
        }

    @Test
    fun expireClearsMemberId() =
        runTest {
            val sessionStore = MemoryMemberSessionStore(MemberSession(onboarded = true, memberId = MEMBER_ID))
            val session = AuthSession(MemoryAuthTokenStore(tokens), sessionStore)
            session.load()

            session.expire(rejectedRefreshToken = "r1")

            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), session.state.value)
            assertNull(sessionStore.session.memberId)
            assertNull(session.currentMemberId())
        }

    /** 정리 중 세션 저장에 실패해 이전 회원 ID가 남아도 로그아웃 상태에서는 내보내지 않는다 */
    @Test
    fun signedOutHidesLeftoverMemberId() =
        runTest {
            val sessionStore = MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))
            val session = AuthSession(MemoryAuthTokenStore(tokens), sessionStore)
            session.load()
            sessionStore.failUpdate = true

            session.signOut(SignOutReason.LOGGED_OUT)

            assertEquals(MEMBER_ID, sessionStore.session.memberId)
            assertNull(session.currentMemberId())
        }

    /** 회원 ID를 받기 전에 로그인한 상태(토큰만 있다)는 처음 읽을 때 로컬에서 로그아웃해 다시 로그인하게 한다 */
    @Test
    fun loadSignsOutWhenMemberIdMissing() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val sessionStore = MemoryMemberSessionStore(MemberSession(onboarded = true, lastProvider = "kakao"))
            val cleaner = RecordingCleaner()
            val session = AuthSession(tokenStore, sessionStore) { setOf(cleaner) }

            session.load()

            // 플랜 S15P31E101-340 T5. 회원 ID 없이 남은 토큰을 정리할 때도 사본을 지운다
            assertEquals(1, cleaner.signOuts)
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), session.state.value)
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(onboarded = false, lastProvider = "kakao"), sessionStore.session)
            assertNull(session.currentMemberId())
        }

    @Test
    fun signInFailsWhenMemberIdCannotBeSaved() =
        runTest {
            val sessionStore = MemoryMemberSessionStore(failUpdate = true)
            val session = AuthSession(MemoryAuthTokenStore(), sessionStore)
            session.load()

            val result = runCatching { session.signIn(tokens, MEMBER_ID) }

            assertTrue(result.isFailure)
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), session.state.value)
            assertNull(session.currentMemberId())
        }

    /** 토큰 저장 직후 회원 ID 저장 전에 끊겨도 이전 회원의 ID가 새 토큰과 짝지어지지 않는다(리뷰 R2 F1) */
    @Test
    fun interruptedSignInDoesNotKeepPreviousMemberId() =
        runTest {
            val sessionStore = MemoryMemberSessionStore(MemberSession(memberId = PREVIOUS_MEMBER_ID))
            val delegate = MemoryAuthTokenStore()
            // 토큰을 저장한 뒤의 세션 쓰기가 모두 실패한다. 회원 ID 저장 전에 프로세스가 끝난 것과 같다
            val tokenStore =
                object : AuthTokenStore by delegate {
                    override suspend fun save(tokens: AuthTokens) {
                        delegate.save(tokens)
                        sessionStore.failUpdate = true
                    }
                }
            val session = AuthSession(tokenStore, sessionStore)

            assertTrue(runCatching { session.signIn(tokens, MEMBER_ID) }.isFailure)

            assertEquals(tokens, delegate.tokens)
            assertNull(sessionStore.session.memberId)
            sessionStore.failUpdate = false
            val restarted = AuthSession(delegate, sessionStore)
            restarted.load()
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), restarted.state.value)
            assertNull(restarted.currentMemberId())
        }

    /** 플랜 S15P31E101-286 T1. 정리기를 회원 ID로 부르고, 토큰과 세션 전체를 지운 뒤 탈퇴로 로그아웃한다(설계 결정 4) */
    @Test
    fun withdrawLocallyClearsTokensSessionAndMemberData() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val sessionStore =
                MemoryMemberSessionStore(MemberSession(onboarded = true, lastProvider = "kakao", socialName = "지현", memberId = MEMBER_ID))
            val first = RecordingCleaner()
            val second = RecordingCleaner()
            val session = AuthSession(tokenStore, sessionStore) { setOf(first, second) }
            session.load()

            session.withdrawLocally()

            assertEquals(listOf(MEMBER_ID), first.cleared)
            assertEquals(listOf(MEMBER_ID), second.cleared)
            // 플랜 S15P31E101-340 T7. 탈퇴 정리가 사본까지 모두 지우므로 로그아웃 정리는 부르지 않는다
            assertEquals(0, first.signOuts)
            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(), sessionStore.session)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), session.state.value)
            assertNull(session.currentMemberId())
        }

    /** 플랜 S15P31E101-286 T2. 정리기 하나가 실패해도 다른 정리기와 로그아웃은 계속한다 */
    @Test
    fun withdrawLocallySignsOutEvenIfCleanerFails() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val sessionStore = MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))
            val failing =
                object : MemberLocalDataCleaner {
                    override suspend fun clear(memberId: Long): Unit = throw IllegalStateException("DB 오류")
                }
            val other = RecordingCleaner()
            val session = AuthSession(tokenStore, sessionStore) { linkedSetOf(failing, other) }

            session.withdrawLocally()

            assertEquals(listOf(MEMBER_ID), other.cleared)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), session.state.value)
        }

    /** 플랜 S15P31E101-286 T3. 보낸 액세스 토큰이 저장된 토큰과 다르면(그 사이 다시 로그인) 아무것도 지우지 않는다(설계 결정 7) */
    @Test
    fun withdrawnIgnoresStaleAccessToken() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val sessionStore = MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))
            val cleaner = RecordingCleaner()
            val session = AuthSession(tokenStore, sessionStore) { setOf(cleaner) }
            session.load()

            session.withdrawn(sentAccessToken = "old-access")

            assertTrue(cleaner.cleared.isEmpty())
            assertEquals(tokens, tokenStore.tokens)
            assertEquals(MEMBER_ID, sessionStore.session.memberId)
            assertEquals(AuthState.SignedIn, session.state.value)

            session.withdrawn(sentAccessToken = "a1")

            assertEquals(listOf(MEMBER_ID), cleaner.cleared)
            assertEquals(AuthState.SignedOut(SignOutReason.WITHDRAWN), session.state.value)
        }

    /** 플랜 S15P31E101-286 T4. 탈퇴 안내는 한 번만 나오고, 만료 안내와 섞이지 않는다(설계 결정 8) */
    @Test
    fun withdrawnNoticeIsConsumedOnce() =
        runTest {
            val session = AuthSession(MemoryAuthTokenStore(tokens), MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID)))

            session.withdrawLocally()

            assertFalse(session.consumeExpiredNotice())
            assertTrue(session.consumeWithdrawnNotice())
            assertFalse(session.consumeWithdrawnNotice())
            assertEquals(AuthState.SignedOut(SignOutReason.NONE), session.state.value)
        }

    /** 플랜 S15P31E101-340 T1. 로그아웃은 토큰을 지우기 전에 정리기의 사본 정리를 부르고, 탈퇴 정리는 부르지 않는다 */
    @Test
    fun signOutRunsSignOutCleanersBeforeClearingTokens() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val tokensAtCleanup = mutableListOf<AuthTokens?>()
            val cleaner = RecordingCleaner { tokensAtCleanup += tokenStore.tokens }
            val session = AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { setOf(cleaner) }
            session.load()

            session.signOut(SignOutReason.LOGGED_OUT)

            assertEquals(1, cleaner.signOuts)
            assertEquals(listOf<AuthTokens?>(tokens), tokensAtCleanup)
            assertTrue(cleaner.cleared.isEmpty())
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
        }

    /** 플랜 S15P31E101-340 T2. 만료 로그아웃도 사본을 지운다. 낡은 리프레시 토큰이면 아무것도 지우지 않는다 */
    @Test
    fun expireRunsSignOutCleaners() =
        runTest {
            val cleaner = RecordingCleaner()
            val session =
                AuthSession(MemoryAuthTokenStore(tokens), MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { setOf(cleaner) }
            session.load()

            session.expire(rejectedRefreshToken = "old-refresh")
            assertEquals(0, cleaner.signOuts)

            session.expire(rejectedRefreshToken = "r1")
            assertEquals(1, cleaner.signOuts)
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), session.state.value)
        }

    /** 플랜 S15P31E101-340 T3. 정리기 하나가 실패해도 다른 정리기와 로그아웃은 계속한다 */
    @Test
    fun signOutCompletesEvenIfSignOutCleanerFails() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val failing =
                object : MemberLocalDataCleaner {
                    override suspend fun clear(memberId: Long) = Unit

                    override suspend fun clearOnSignOut(): Unit = throw IllegalStateException("DB 오류")
                }
            val other = RecordingCleaner()
            val session =
                AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { linkedSetOf(failing, other) }

            session.signOut(SignOutReason.LOGGED_OUT)

            assertEquals(1, other.signOuts)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
        }

    /** 플랜 S15P31E101-340 T4. 정리기 묶음을 꺼내지 못해도 로그아웃은 끝난다 */
    @Test
    fun signOutCompletesEvenIfCleanersCannotBeProvided() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val session =
                AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { error("주입 실패") }

            session.signOut(SignOutReason.LOGGED_OUT)

            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
        }

    /** 플랜 S15P31E101-340 T6. 다른 회원이 로그인하기 전에 이전 회원의 사본이 지워지고, 로그인 자체는 정리를 부르지 않는다 */
    @Test
    fun switchingMemberClearsCopiesBeforeNextSignIn() =
        runTest {
            val cleaner = RecordingCleaner()
            val session = AuthSession(MemoryAuthTokenStore(), MemoryMemberSessionStore()) { setOf(cleaner) }
            session.signIn(tokens, PREVIOUS_MEMBER_ID)

            session.signOut(SignOutReason.LOGGED_OUT)
            assertEquals(1, cleaner.signOuts)

            session.signIn(AuthTokens(accessToken = "a2", refreshToken = "r2"), MEMBER_ID)
            assertEquals(1, cleaner.signOuts)
            assertEquals(MEMBER_ID, session.currentMemberId())
        }

    /** 플랜 S15P31E101-340 T10(리뷰 A). 로그아웃 정리가 멈춘 동안 만료가 와도 정리가 겹치지 않고, 만료는 토큰이 없어 그냥 끝난다 */
    @Test
    fun expireWaitsForSignOutCleanup() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val cleaner = GatedCleaner()
            val session = AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { setOf(cleaner) }
            session.load()

            val signOut = launch { session.signOut(SignOutReason.LOGGED_OUT) }
            runCurrent()
            val expire = launch { session.expire(rejectedRefreshToken = "r1") }
            runCurrent()

            assertEquals(1, cleaner.started)
            assertEquals(tokens, tokenStore.tokens)
            assertEquals(AuthState.SignedIn, session.state.value)

            cleaner.gate.complete(Unit)
            signOut.join()
            expire.join()

            assertEquals(1, cleaner.started)
            assertEquals(1, cleaner.maxActive)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
        }

    /** 플랜 S15P31E101-340 T11(리뷰 A). 정리 중 취소되면 취소가 전파돼 토큰을 지우지 않고, 잠금이 풀려 뒤따르는 로그아웃이 끝난다 */
    @Test
    fun cancelDuringCleanupReleasesLock() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val cleaner = GatedCleaner()
            val session = AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { setOf(cleaner) }
            session.load()

            val cancelled = launch { session.signOut(SignOutReason.LOGGED_OUT) }
            runCurrent()
            cancelled.cancelAndJoin()

            assertTrue(cancelled.isCancelled)
            assertEquals(tokens, tokenStore.tokens)
            assertEquals(AuthState.SignedIn, session.state.value)

            cleaner.gate.complete(Unit)
            session.signOut(SignOutReason.LOGGED_OUT)

            assertEquals(2, cleaner.started)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
        }

    /**
     * 플랜 S15P31E101-340 T12(리뷰 A). 직접 로그아웃 중 만료 정리가 먼저 잠금을 잡아도 이유는 로그아웃이고 만료 안내가 없다.
     * 뒤따르는 로그아웃 정리는 한 번 더 돌아도 결과가 같다
     */
    @Test
    fun expireCleanupFirstDuringLogoutEndsLoggedOut() =
        runTest {
            val tokenStore = MemoryAuthTokenStore(tokens)
            val cleaner = GatedCleaner()
            val session = AuthSession(tokenStore, MemoryMemberSessionStore(MemberSession(memberId = MEMBER_ID))) { setOf(cleaner) }
            session.load()
            val history = mutableListOf<AuthState>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { session.state.toList(history) }

            // 서버 로그아웃 요청이 진행 중인 동안(proceed 전) 재발급 거절로 만료 정리가 먼저 잠금을 잡는다
            val proceed = CompletableDeferred<Unit>()
            val logout =
                launch {
                    session.loggingOut {
                        proceed.await()
                        session.signOut(SignOutReason.LOGGED_OUT)
                    }
                }
            runCurrent()
            val expire = launch { session.expire(rejectedRefreshToken = "r1") }
            runCurrent()
            proceed.complete(Unit)
            runCurrent()
            assertEquals(1, cleaner.started)
            assertEquals(AuthState.SignedIn, session.state.value)

            cleaner.gate.complete(Unit)
            expire.join()
            logout.join()

            assertEquals(2, cleaner.started)
            assertEquals(1, cleaner.maxActive)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
            assertFalse(AuthState.SignedOut(SignOutReason.EXPIRED) in history)
            assertFalse(session.consumeExpiredNotice())
        }

    /** [gate]가 열릴 때까지 사본 정리 안에서 멈추는 대역. 동시에 정리 중인 수의 최댓값을 [maxActive]로 남긴다 */
    private class GatedCleaner : MemberLocalDataCleaner {
        val gate = CompletableDeferred<Unit>()
        var started = 0
        var maxActive = 0
        private var active = 0

        override suspend fun clear(memberId: Long) = Unit

        override suspend fun clearOnSignOut() {
            started++
            active++
            maxActive = maxOf(maxActive, active)
            try {
                gate.await()
            } finally {
                active--
            }
        }
    }

    private class RecordingCleaner(
        private val onSignOut: () -> Unit = {},
    ) : MemberLocalDataCleaner {
        val cleared = mutableListOf<Long>()
        var signOuts = 0

        override suspend fun clear(memberId: Long) {
            cleared += memberId
        }

        override suspend fun clearOnSignOut() {
            signOuts++
            onSignOut()
        }
    }

    private companion object {
        const val MEMBER_ID = 7L
        const val PREVIOUS_MEMBER_ID = 3L
    }
}
