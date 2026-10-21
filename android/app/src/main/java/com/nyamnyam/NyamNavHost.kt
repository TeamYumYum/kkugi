package com.nyamnyam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.designsystem.catalog.KkugiCatalog
import com.nyamnyam.designsystem.catalog.KkugiHomeSample
import com.nyamnyam.feature.coaching.ui.coachinghome.CoachingHomeRoute
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeRoute
import com.nyamnyam.feature.meal.ui.mealhome.MealHomeRoute
import com.nyamnyam.feature.member.data.model.StartDestination
import com.nyamnyam.feature.member.ui.login.LoginRoute
import com.nyamnyam.feature.member.ui.my.MyRoute
import com.nyamnyam.feature.member.ui.onboarding.OnboardingRoute
import com.nyamnyam.feature.member.ui.profile.ProfileRoute
import com.nyamnyam.feature.member.ui.start.StartRoute
import com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchNavigation
import com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchRoute
import com.nyamnyam.feature.workout.ui.workouthome.WorkoutHomeRoute

/**
 * 폰 내비게이션 그래프. ADR-05: 화면 간 이동은 :app이 맡고, feature 사이에는 의존이 없다.
 * 새 화면은 `harness scaffold android/feature screen <Name> --var feature=<feature>`가 출력하는 조각을
 * 아래 `nyamnyam:destinations` 표식 위에 붙인다.
 *
 * 앱은 `start`에서 시작해 로그인 여부와 온보딩 여부로 로그인·온보딩·홈 중 하나로 간다(REQ-MEMBER-07, S15P31E101-133).
 * 그 사이 화면(시작, 로그인, 온보딩)은 넘어갈 때 백스택에서 모두 지워, 홈에서 뒤로 가도 돌아오지 않는다. 홈(home)은 아직 1주차 셸 자리표시다.
 *
 * [authState]가 로그아웃이면 시작·로그인 밖의 화면에서 백스택을 지우고 로그인으로 간다(REQ-NF-02, S15P31E101-134). 로그아웃, 재발급 실패,
 * 프로세스 재생성 뒤 토큰이 없는 경우가 모두 이 판단([AuthRouteGuard])을 거친다.
 */
@Composable
fun NyamNavHost(authState: AuthState) {
    val navController = rememberNavController()
    val currentRoute =
        navController
            .currentBackStackEntryAsState()
            .value
            ?.destination
            ?.route
    LaunchedEffect(authState, currentRoute) {
        if (AuthRouteGuard.redirectsToLogin(authState, currentRoute)) navController.navigateClearingBackStack("login")
    }
    NavHost(navController = navController, startDestination = "start") {
        composable(route = "start") {
            StartRoute(
                onDestination = { destination ->
                    val route =
                        when (destination) {
                            StartDestination.LOGIN -> "login"
                            StartDestination.ONBOARDING -> "onboarding"
                            StartDestination.HOME -> "home"
                        }
                    navController.navigateClearingBackStack(route)
                },
            )
        }
        // 로그인(REQ-MEMBER-01·02). 처음 가입했거나 온보딩 전이면 온보딩, 마친 회원이면 홈으로 간다
        composable(route = "login") {
            LoginRoute(onLoggedIn = { onboarded -> navController.navigateClearingBackStack(if (onboarded) "home" else "onboarding") })
        }
        composable(route = "home") {
            ShellHome(onNavigate = { route -> navController.navigate(route) })
        }
        // 마이(REQ-MEMBER-04·08). 프로필 요약, 프로필 수정 입구, 로그아웃. 로그아웃하면 [AuthRouteGuard]가 로그인으로 보낸다(S15P31E101-189)
        composable(route = "my") { entry ->
            MyRoute(
                versionName = BuildConfig.VERSION_NAME,
                onEditProfile = { navController.navigateFrom(entry, "profile") },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
            )
        }
        composable(route = "meal-home") {
            MealHomeRoute()
        }
        composable(route = "workout-home") { entry ->
            WorkoutHomeRoute(
                onSearchExercises = { navController.navigate(ExerciseSearchNavigation.ROUTE) { launchSingleTop = true } },
                consumeSelectedExerciseId = { entry.savedStateHandle.remove<Long>(ExerciseSearchNavigation.RESULT_KEY) },
            )
        }
        composable(route = ExerciseSearchNavigation.ROUTE) {
            ExerciseSearchRoute(
                onBack = { navController.popBackStack() },
                onExerciseSelected = { id ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(ExerciseSearchNavigation.RESULT_KEY, id)
                    navController.popBackStack()
                },
            )
        }
        composable(route = "coaching-home") {
            CoachingHomeRoute()
        }
        composable(route = "growth-home") {
            GrowthHomeRoute()
        }
        // 공통 부품 확인용 카탈로그. 실제 홈이 생기면 개발 메뉴로 옮긴다
        composable(route = "design-catalog") {
            KkugiCatalog()
        }
        composable(route = "home-sample") {
            KkugiHomeSample()
        }
        // 온보딩(REQ-MEMBER-05·07). 마치면 홈으로, 토큰이 통하지 않으면 로그인으로 가며 온보딩을 백스택에서 지운다
        composable(route = "onboarding") {
            OnboardingRoute(
                onFinished = { navController.navigateClearingBackStack("home") },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
            )
        }
        // 프로필 조회·수정(REQ-MEMBER-08·09). 마이 화면의 "프로필 수정"에서 들어온다(S15P31E101-189)
        composable(route = "profile") { entry ->
            ProfileRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
            )
        }
        // nyamnyam:destinations
    }
}

/**
 * 1주차 셸 확인용 시작 화면. 실제 홈(여러 feature의 공개 Composable 조립, ADR-05)으로 바꾼다.
 */
@Composable
private fun ShellHome(
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val routes =
        listOf(
            "my",
            "meal-home",
            "workout-home",
            "coaching-home",
            "growth-home",
            "design-catalog",
            "home-sample",
        )
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = stringResource(R.string.app_name))
        routes.forEach { route ->
            Button(onClick = { onNavigate(route) }) {
                Text(text = route)
            }
        }
    }
}

/** [route]로 가면서 백스택을 모두 지운다. 시작·로그인·온보딩처럼 다시 돌아오면 안 되는 화면을 넘어갈 때 쓴다. */
private fun NavController.navigateClearingBackStack(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
}

/** [entry]가 맨 위에서 RESUMED일 때만 [route]로 간다. 버튼을 연타해 같은 화면이 두 번 쌓이는 것을 막는다. */
private fun NavController.navigateFrom(
    entry: NavBackStackEntry,
    route: String,
) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) navigate(route)
}

/** [entry]가 맨 위에서 RESUMED일 때만 꺼낸다. 전환 중에 뒤로를 연타해 아래 화면(셸 홈)까지 꺼내 빈 화면이 되는 것을 막는다. */
private fun NavController.popBackStackFrom(entry: NavBackStackEntry) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) popBackStack()
}
