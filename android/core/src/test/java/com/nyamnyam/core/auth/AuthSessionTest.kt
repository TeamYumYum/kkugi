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
            val sessionStore = MemoryMemberSessionStore(MemberSession(onboarded = true, lastProvider = "kakao", socialName = "지현"))
            val session = AuthSession(tokenStore, sessionStore)

            session.signOut(SignOutReason.LOGGED_OUT)

            assertNull(tokenStore.tokens)
            assertEquals(MemberSession(onboarded = false, lastProvider = "kakao", socialName = null), sessionStore.session)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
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

            val stored = AuthSession(MemoryAuthTokenStore(tokens), MemoryMemberSessionStore())
            stored.load()
            assertEquals(AuthState.SignedIn, stored.state.value)

            // 만료로 로그아웃된 뒤 다시 로그인하면 이전 만료 이유가 남지 않는다
            val tokenStore = MemoryAuthTokenStore(tokens)
            val expired = AuthSession(tokenStore, MemoryMemberSessionStore())
            expired.expire(rejectedRefreshToken = "r1")
            assertEquals(AuthState.SignedOut(SignOutReason.EXPIRED), expired.state.value)
            val renewed = AuthTokens(accessToken = "a2", refreshToken = "r2")
            expired.signIn(renewed)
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
            val session = AuthSession(tokenStore, MemoryMemberSessionStore())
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
            val session = AuthSession(tokenStore, MemoryMemberSessionStore())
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
            session.signIn(tokens)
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
}
