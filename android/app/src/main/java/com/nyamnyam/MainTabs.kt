package com.nyamnyam

import com.nyamnyam.designsystem.component.KkugiTab

/**
 * 하단 탭과 탭 루트 경로의 짝(S15P31E101-190). [NyamNavHost]가 지금 경로로 탭 바를 그릴지와 어느 탭을 선택할지 정한다.
 * 탭 루트 4개 밖의 경로(시작·로그인·온보딩, 탭 아래 화면, 개발용 화면)는 탭이 없어 탭 바를 숨긴다.
 * 경로 문자열은 [NyamNavHost]의 `screen(route = ...)`·`composable(route = ...)` 등록과 같아야 한다. 둘을 잇는 테스트는 없으므로(테스트는 이 객체 안의 짝만 본다),
 * 탭 루트 등록(home, meal-home, workout-home, my)의 경로 이름을 바꾸면 여기도 함께 고친다.
 * 어긋나면 그 탭을 누를 때 내비게이션이 예외를 던진다. 로그아웃의 저장 상태 지우기는 그래프에 없는 경로를 건너뛴다.
 */
internal object MainTabs {
    /** 홈 탭 경로. 탭 이동은 이 경로까지 꺼내므로 백스택은 늘 `[home, 탭 루트, 탭 아래 화면…]` 모양이다 */
    const val HOME_ROUTE = "home"

    private val ROUTES =
        mapOf(
            KkugiTab.Home to HOME_ROUTE,
            KkugiTab.Meal to "meal-home",
            KkugiTab.Workout to "workout-home",
            KkugiTab.Growth to "growth-home",
        )

    val tabs: Set<KkugiTab> = ROUTES.keys

    private val TABS = ROUTES.entries.associate { (tab, route) -> route to tab }

    /** 탭 루트 경로 4개 */
    val routes: Collection<String> = ROUTES.values

    /** [route]가 탭 루트면 그 탭, 아니면 null(탭 바를 숨긴다) */
    fun tabOf(route: String?): KkugiTab? = TABS[route]

    /** [tab]의 탭 루트 경로 */
    fun routeOf(tab: KkugiTab): String = ROUTES.getValue(tab)
}
