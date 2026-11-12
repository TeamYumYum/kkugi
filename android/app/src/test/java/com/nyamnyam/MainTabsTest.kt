package com.nyamnyam

import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.SignOutReason
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoNavigation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 탭 루트 경로에서만 하단 탭 바를 그리고 그 탭을 선택한다(S15P31E101-190). */
class MainTabsTest {
    @Test
    fun tabRootsMapToTheirTabs() {
        val expected =
            listOf(
                "home" to KkugiTab.Home,
                "meal-home" to KkugiTab.Meal,
                "workout-home" to KkugiTab.Workout,
                // 2026-11-12에 마이 자리를 성장으로 바꿨다(S15P31E101-654)
                "growth-home" to KkugiTab.Growth,
            )
        expected.forEach { (route, tab) -> assertEquals(route, tab, MainTabs.tabOf(route)) }
    }

    @Test
    fun nonTabRoutesHideTabBar() {
        val hidden =
            listOf(
                "start",
                "login",
                "onboarding",
                "profile",
                "exercise-search",
                // 마이는 탭에서 빠져 홈 상단 줄로 들어간다(S15P31E101-654)
                "my",
                "growth-streak-diet",
                "growth-streak-workout",
                "coaching-home",
                "design-catalog",
                "home-sample",
                "unknown-route",
                null,
            )
        hidden.forEach { route -> assertNull("$route", MainTabs.tabOf(route)) }
    }

    @Test
    fun devMenuHidesTabBar() {
        // 개발 메뉴는 탭 루트가 아니므로 탭 바를 숨기고, 홈은 여전히 홈 탭이다(S15P31E101-194 T15)
        assertNull(MainTabs.tabOf(DEV_MENU_ROUTE))
        assertNull(MainTabs.tabOf("dev-menu"))
        assertEquals(KkugiTab.Home, MainTabs.tabOf("home"))
    }

    @Test
    fun mealPhotoHidesTabBarAndIsProtected() {
        // 홈 촬영 버튼이 여는 사진 화면은 탭 루트가 아니라 탭 바를 숨기고, 로그아웃이면 로그인으로 보낸다(S15P31E101-209 T1)
        assertNull(MainTabs.tabOf(MealPhotoNavigation.ROUTE))
        SignOutReason.entries.map { AuthState.SignedOut(it) }.forEach { signedOut ->
            assertTrue("$signedOut", AuthRouteGuard.redirectsToLogin(signedOut, MealPhotoNavigation.ROUTE))
        }
    }

    @Test
    fun growthIsATabRootAndMyIsNot() {
        // 성장 길을 탭 하나로 연다. 마이는 쌓이는 화면이라 탭 바가 숨는다(S15P31E101-654)
        assertEquals("growth-home", MainTabs.routeOf(KkugiTab.Growth))
        assertEquals(KkugiTab.Growth, MainTabs.tabOf("growth-home"))
        assertNull(MainTabs.tabOf("my"))
        assertEquals(setOf(KkugiTab.Home, KkugiTab.Meal, KkugiTab.Workout, KkugiTab.Growth), MainTabs.tabs)
    }

    @Test
    fun everyTabHasOneDistinctRoute() {
        val routes = MainTabs.tabs.map(MainTabs::routeOf)
        assertEquals(MainTabs.tabs.size, routes.toSet().size)
        MainTabs.tabs.forEach { tab -> assertEquals(tab, MainTabs.tabOf(MainTabs.routeOf(tab))) }
    }

    @Test
    fun tabRoutesAreProtected() {
        SignOutReason.entries.map { AuthState.SignedOut(it) }.forEach { signedOut ->
            MainTabs.tabs.map(MainTabs::routeOf).forEach { route ->
                assertTrue("$signedOut $route", AuthRouteGuard.redirectsToLogin(signedOut, route))
            }
        }
    }
}
