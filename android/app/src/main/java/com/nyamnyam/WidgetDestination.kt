package com.nyamnyam

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.push.PushDestination
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.feature.home.ui.widget.HomeWidgetDestination
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoNavigation
import com.nyamnyam.feature.workout.ui.workoutsession.WorkoutSessionNavigation

/** 위젯이 넘긴 목적지 이름을 내비게이션 경로로 바꾼다(플랜 S15P31E101-448 D10, ADR-0032 결정 5) */
internal object WidgetDestination {
    /** 모르는 값이나 빈 값은 처리하지 않는다(null) */
    fun routeOf(value: String?): String? =
        when (value) {
            HomeWidgetDestination.HOME, PushDestination.HOME.value -> MainTabs.HOME_ROUTE
            HomeWidgetDestination.MEAL_PHOTO -> MealPhotoNavigation.ROUTE
            HomeWidgetDestination.WORKOUT -> WORKOUT_TAB_ROUTE
            HomeWidgetDestination.WORKOUT_SESSION -> WorkoutSessionNavigation.RESUME_ROUTE
            else -> null
        }

    /**
     * 홈 위에 차례로 열 경로(S15P31E101-449 D8). 진행 중 운동은 운동 탭 위에 열어, 앱에서 들어간 것처럼 뒤로 가면 운동 탭이 나온다.
     * 탭 루트는 탭 이동으로 연다
     */
    fun stackOf(route: String): List<String> =
        when (route) {
            MainTabs.HOME_ROUTE -> emptyList()
            WorkoutSessionNavigation.RESUME_ROUTE -> listOf(WORKOUT_TAB_ROUTE, route)
            else -> listOf(route)
        }

    /**
     * 지금 화면을 그대로 둘지. 위젯 본문과 운동 칸은 작성 중일 수 있는 하위 화면(탭 루트가 아닌 화면)을 버리지 않는다.
     * 탭 루트에서는 목적지로 이동한다. 이미 목적지 화면이면 다시 열지 않는다(S15P31E101-448 D10, S15P31E101-449 리뷰 F1).
     * "식사 찍기"는 회원이 버튼을 고른 것이라 늘 연다
     */
    fun keepsCurrentScreen(
        destination: String,
        currentRoute: String?,
    ): Boolean =
        when (destination) {
            MainTabs.HOME_ROUTE, WORKOUT_TAB_ROUTE, WorkoutSessionNavigation.RESUME_ROUTE ->
                currentRoute != null && (currentRoute == destination || MainTabs.tabOf(currentRoute) == null)
            else -> false
        }

    /** 화면 재생성 때는 미처리 목적지만 복원하고, 최근 앱 화면 진입 때는 이전 Intent를 버린다. */
    fun initialValue(
        savedRoute: String?,
        restored: Boolean,
        fromHistory: Boolean,
        incoming: String?,
    ): String? =
        when {
            restored -> savedRoute
            fromHistory -> null
            else -> incoming
        }

    private val WORKOUT_TAB_ROUTE: String = MainTabs.routeOf(KkugiTab.Workout)
}

/**
 * 위젯을 눌러 앱이 열렸을 때 아직 처리하지 않은 목적지. 시작 흐름(시작·로그인·온보딩)이 끝나 홈 쪽 화면에 닿은 뒤 한 번만 내준다.
 * 인증 가드와 온보딩 흐름(REQ-MEMBER-07, REQ-NF-02)을 우회하지 않기 위해서다. 로그아웃 상태면 목적지를 버린다.
 * Compose 상태라 새 목적지가 들어오면 [NyamNavHost]가 다시 판단한다.
 */
@Stable
internal class PendingWidgetDestination {
    var route: String? by mutableStateOf(null)
        private set

    var fromNotification: Boolean by mutableStateOf(false)
        private set

    val savedValue: String?
        get() = if (route != null && fromNotification) PushDestination.HOME.value else route

    /** 위젯 Intent의 목적지 이름을 받는다. 모르는 값이면 이전 목적지를 그대로 둔다 */
    fun offer(value: String?) {
        WidgetDestination.routeOf(value)?.let {
            route = it
            fromNotification = value == PushDestination.HOME.value
        }
    }

    /** 이미 경로로 바뀐 목적지를 받는다. 알림 탭의 주간 리포트가 쓴다([PushDestination], S15P31E101-461 D11). null이면 이전 목적지를 그대로 둔다 */
    fun offerRoute(value: String?) {
        value?.let { route = it }
    }

    /** 지금 열어야 할 경로. 열 때가 아니면 null이고 목적지는 남는다. 내주거나 버리면 비운다 */
    fun take(
        authState: AuthState,
        currentRoute: String?,
    ): String? {
        val pending = route ?: return null
        if (authState is AuthState.SignedOut || (fromNotification && currentRoute in setOf("login", "onboarding"))) {
            route = null
            return null
        }
        if (authState != AuthState.SignedIn || currentRoute == null || currentRoute in WAITING_ROUTES) return null
        route = null
        return pending
    }

    /** 알림과 위젯 모두 작성 중인 화면을 보존하고 목적지는 한 번만 처리한다. */
    fun takeForNavigation(
        authState: AuthState,
        currentRoute: String?,
    ): String? = take(authState, currentRoute)?.takeUnless { WidgetDestination.keepsCurrentScreen(it, currentRoute) }

    private companion object {
        /** 이 화면에 있는 동안은 시작 흐름이 끝나지 않았으므로 기다린다 */
        val WAITING_ROUTES = setOf("start", "login", "onboarding")
    }
}
