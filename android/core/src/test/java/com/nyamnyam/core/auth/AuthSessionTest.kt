package com.nyamnyam.core.auth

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
            val session = AuthSession(tokenStore, sessionStore)

            session.load()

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

    private companion object {
        const val MEMBER_ID = 7L
        const val PREVIOUS_MEMBER_ID = 3L
    }
}
