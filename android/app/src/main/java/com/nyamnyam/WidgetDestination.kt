package com.nyamnyam

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.feature.home.ui.widget.HomeWidgetDestination
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoNavigation

/** 위젯이 넘긴 목적지 이름을 내비게이션 경로로 바꾼다(플랜 S15P31E101-448 D10, ADR-0032 결정 5) */
internal object WidgetDestination {
    /** 모르는 값이나 빈 값은 처리하지 않는다(null) */
    fun routeOf(value: String?): String? =
        when (value) {
            HomeWidgetDestination.HOME -> MainTabs.HOME_ROUTE
            HomeWidgetDestination.MEAL_PHOTO -> MealPhotoNavigation.ROUTE
            else -> null
        }

    /** 본문을 누른 경우 작성 중인 하위 화면을 버리지 않는다. 탭 루트는 홈으로 이동한다. */
    fun keepsCurrentScreen(
        destination: String,
        currentRoute: String?,
    ): Boolean = destination == MainTabs.HOME_ROUTE && currentRoute != null && MainTabs.tabOf(currentRoute) == null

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

    /** 위젯 Intent의 목적지 이름을 받는다. 모르는 값이면 이전 목적지를 그대로 둔다 */
    fun offer(value: String?) {
        WidgetDestination.routeOf(value)?.let { route = it }
    }

    /** 지금 열어야 할 경로. 열 때가 아니면 null이고 목적지는 남는다. 내주거나 버리면 비운다 */
    fun take(
        authState: AuthState,
        currentRoute: String?,
    ): String? {
        val pending = route ?: return null
        if (authState is AuthState.SignedOut) {
            route = null
            return null
        }
        if (authState != AuthState.SignedIn || currentRoute == null || currentRoute in WAITING_ROUTES) return null
        route = null
        return pending
    }

    private companion object {
        /** 이 화면에 있는 동안은 시작 흐름이 끝나지 않았으므로 기다린다 */
        val WAITING_ROUTES = setOf("start", "login", "onboarding")
    }
}
