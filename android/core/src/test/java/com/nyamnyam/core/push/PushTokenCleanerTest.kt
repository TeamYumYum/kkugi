package com.nyamnyam.core.push

import com.nyamnyam.core.auth.AuthSession
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.AuthTokens
import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemoryAuthTokenStore
import com.nyamnyam.core.auth.MemoryMemberSessionStore
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.core.di.PushModule
import dagger.multibindings.IntoSet
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S15P31E101-632. 로그아웃·만료·탈퇴 정리 때 이 폰의 FCM 토큰 삭제를 시작한다. 삭제 순서는 `PushDeviceSyncTest`가 본다 */
class PushTokenCleanerTest {
    // T1
    @Test
    fun signOutCleanupStartsTokenDeletion() =
        runTest {
            var starts = 0
            PushTokenCleaner { starts += 1 }.clearOnSignOut()
            assertEquals(1, starts)
        }

    // T2
    @Test
    fun withdrawalCleanupStartsTokenDeletion() =
        runTest {
            var starts = 0
            PushTokenCleaner { starts += 1 }.clear(MEMBER_ID)
            assertEquals(1, starts)
        }

    // T5. 실제 로그아웃 정리에 묶이면 토큰 삭제가 시작되고 로그아웃은 끝난다
    @Test
    fun signOutThroughAuthSessionStartsTokenDeletion() =
        runTest {
            var starts = 0
            val tokenStore = MemoryAuthTokenStore(AuthTokens(accessToken = "a1", refreshToken = "r1"))
            val sessionStore = MemoryMemberSessionStore(MemberSession(onboarded = true, memberId = MEMBER_ID))
            val session = AuthSession(tokenStore, sessionStore) { setOf(PushTokenCleaner { starts += 1 }) }
            session.load()

            session.signOut(SignOutReason.LOGGED_OUT)

            assertEquals(1, starts)
            assertNull(tokenStore.tokens)
            assertEquals(AuthState.SignedOut(SignOutReason.LOGGED_OUT), session.state.value)
        }

    // T6. 정리기가 정리기 묶음에 들어간다. @IntoSet이 빠지면 컴파일은 되지만 정리기가 불리지 않는다(리뷰 R1·R2 F2)
    @Test
    fun cleanerIsBoundIntoCleanerSet() {
        val provider = PushModule::class.java.getMethod("providePushTokenCleaner", PushDeviceSync::class.java)

        assertTrue(provider.isAnnotationPresent(IntoSet::class.java))
        assertEquals(MemberLocalDataCleaner::class.java, provider.returnType)
    }

    private companion object {
        const val MEMBER_ID = 7L
    }
}
