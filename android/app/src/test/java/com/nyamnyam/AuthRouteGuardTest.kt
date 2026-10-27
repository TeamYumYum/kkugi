package com.nyamnyam

import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.SignOutReason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 로그인하지 않은 회원은 보호 화면 대신 로그인 화면으로 간다(REQ-NF-02, S15P31E101-134 설계 결정 7). */
class AuthRouteGuardTest {
    @Test
    fun redirectsProtectedRoutesWhenSignedOut() {
        val protectedRoutes = listOf("home", "meal-home", "workout-home", "onboarding", "my")
        SignOutReason.entries.map { AuthState.SignedOut(it) }.forEach { signedOut ->
            protectedRoutes.forEach { route -> assertTrue("$signedOut $route", AuthRouteGuard.redirectsToLogin(signedOut, route)) }
            listOf("start", "login", null).forEach { route ->
                assertFalse("$signedOut $route", AuthRouteGuard.redirectsToLogin(signedOut, route))
            }
        }
        listOf(AuthState.Unknown, AuthState.SignedIn).forEach { state ->
            (protectedRoutes + listOf("start", "login")).forEach { route ->
                assertFalse("$state $route", AuthRouteGuard.redirectsToLogin(state, route))
            }
        }
    }

    /** 플랜 S15P31E101-286 T23. 탈퇴로 로그아웃되면 마이와 탈퇴 화면에서 로그인으로 간다(설계 결정 8) */
    @Test
    fun redirectsToLoginAfterWithdrawal() {
        val withdrawn = AuthState.SignedOut(SignOutReason.WITHDRAWN)
        listOf("my", WITHDRAWAL_ROUTE).forEach { route ->
            assertTrue(route, AuthRouteGuard.redirectsToLogin(withdrawn, route))
        }
    }
}
