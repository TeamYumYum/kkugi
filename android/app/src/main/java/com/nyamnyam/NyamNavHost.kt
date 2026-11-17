package com.nyamnyam

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.designsystem.catalog.KkugiCatalog
import com.nyamnyam.designsystem.catalog.KkugiHomeSample
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.designsystem.g.GBottomBar
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.LocalGTabBarInset
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.coaching.ui.coachinghome.CoachingHomeRoute
import com.nyamnyam.feature.coaching.ui.nutritionchat.NutritionChatNavigation
import com.nyamnyam.feature.coaching.ui.nutritionchat.NutritionChatRoute
import com.nyamnyam.feature.coaching.ui.targetcalorie.TargetCalorieRoute
import com.nyamnyam.feature.coaching.ui.weeklyreport.WeeklyReportCardRoute
import com.nyamnyam.feature.coaching.ui.weeklyreport.WeeklyReportNavigation
import com.nyamnyam.feature.coaching.ui.weeklyreport.WeeklyReportRoute
import com.nyamnyam.feature.coaching.ui.weightrecord.WeightRecordRoute
import com.nyamnyam.feature.growth.ui.badges.BadgeCollectionNavigation
import com.nyamnyam.feature.growth.ui.badges.BadgeCollectionRoute
import com.nyamnyam.feature.growth.ui.badges.BadgeShelfRoute
import com.nyamnyam.feature.growth.ui.growthhome.GrowthHomeRoute
import com.nyamnyam.feature.growth.ui.streakdetail.StreakDetailNavigation
import com.nyamnyam.feature.growth.ui.streakdetail.StreakDetailRoute
import com.nyamnyam.feature.home.ui.home.HomeRoute
import com.nyamnyam.feature.home.ui.notification.NotificationInboxNavigation
import com.nyamnyam.feature.home.ui.notification.NotificationInboxRoute
import com.nyamnyam.feature.meal.ui.mealdetail.MealDetailNavigation
import com.nyamnyam.feature.meal.ui.mealdetail.MealDetailRoute
import com.nyamnyam.feature.meal.ui.mealedit.MealDeleteDialog
import com.nyamnyam.feature.meal.ui.mealedit.MealEditNavigation
import com.nyamnyam.feature.meal.ui.mealedit.MealEditRoute
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryNavigation
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.PrefilledMealEntryNavigation
import com.nyamnyam.feature.meal.ui.mealentry.PrefilledMealEntryRoute
import com.nyamnyam.feature.meal.ui.mealentry.PrefilledMealFood
import com.nyamnyam.feature.meal.ui.mealentry.SearchMealEntryRoute
import com.nyamnyam.feature.meal.ui.mealhome.MealHomeRoute
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoNavigation
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoRoute
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoSource
import com.nyamnyam.feature.member.data.model.StartDestination
import com.nyamnyam.feature.member.ui.login.LoginRoute
import com.nyamnyam.feature.member.ui.my.MyRoute
import com.nyamnyam.feature.member.ui.notification.NotificationPermissionPromptRoute
import com.nyamnyam.feature.member.ui.onboarding.OnboardingRoute
import com.nyamnyam.feature.member.ui.profile.ProfileRoute
import com.nyamnyam.feature.member.ui.profile.ProfileSection
import com.nyamnyam.feature.member.ui.start.StartRoute
import com.nyamnyam.feature.member.ui.withdrawal.WithdrawalRoute
import com.nyamnyam.feature.workout.ui.airecommend.AiRoutineResultNavigation
import com.nyamnyam.feature.workout.ui.airecommend.AiRoutineResultRoute
import com.nyamnyam.feature.workout.ui.airecommend.AiRoutineSurveyNavigation
import com.nyamnyam.feature.workout.ui.airecommend.AiRoutineSurveyRoute
import com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchNavigation
import com.nyamnyam.feature.workout.ui.exercisesearch.ExerciseSearchRoute
import com.nyamnyam.feature.workout.ui.exercisestats.ExercisePickRoute
import com.nyamnyam.feature.workout.ui.exercisestats.ExerciseStatsNavigation
import com.nyamnyam.feature.workout.ui.exercisestats.ExerciseStatsRoute
import com.nyamnyam.feature.workout.ui.recorddetail.WorkoutRecordDetailNavigation
import com.nyamnyam.feature.workout.ui.recorddetail.WorkoutRecordDetailRoute
import com.nyamnyam.feature.workout.ui.recordlist.WorkoutRecordListNavigation
import com.nyamnyam.feature.workout.ui.recordlist.WorkoutRecordListRoute
import com.nyamnyam.feature.workout.ui.routineeditor.RoutineEditorNavigation
import com.nyamnyam.feature.workout.ui.routineeditor.RoutineEditorResult
import com.nyamnyam.feature.workout.ui.routineeditor.RoutineEditorRoute
import com.nyamnyam.feature.workout.ui.routinelist.RoutineListNavigation
import com.nyamnyam.feature.workout.ui.routinelist.RoutineListRoute
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendNavigation
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendRoute
import com.nyamnyam.feature.workout.ui.schedule.WorkoutScheduleNavigation
import com.nyamnyam.feature.workout.ui.schedule.WorkoutScheduleRoute
import com.nyamnyam.feature.workout.ui.workoutfinish.WorkoutFinishNavigation
import com.nyamnyam.feature.workout.ui.workoutfinish.WorkoutFinishRoute
import com.nyamnyam.feature.workout.ui.workouthome.WorkoutHomeRoute
import com.nyamnyam.feature.workout.ui.workoutsession.WorkoutSessionNavigation
import com.nyamnyam.feature.workout.ui.workoutsession.WorkoutSessionRoute
import com.nyamnyam.feature.workout.ui.workoutstart.WorkoutStartNavigation

/**
 * 폰 내비게이션 그래프. ADR-05: 화면 간 이동은 :app이 맡고, feature 사이에는 의존이 없다.
 * 새 화면은 `harness scaffold android/feature screen <Name> --var feature=<feature>`가 출력하는 조각을
 * 아래 `nyamnyam:destinations` 표식 위에 붙인다.
 *
 * 앱은 `start`에서 시작해 로그인 여부와 온보딩 여부로 로그인·온보딩·홈 중 하나로 간다(REQ-MEMBER-07, S15P31E101-133).
 * 그 사이 화면(시작, 로그인, 온보딩)은 넘어갈 때 백스택에서 모두 지워, 홈에서 뒤로 가도 돌아오지 않는다.
 *
 * 탭 루트 화면 4개(홈, 식사, 운동, 성장, [MainTabs])에만 아래에 하단 탭 바를 그린다(S15P31E101-190). 그 밖의 화면은 등록만 하면 탭 바가 숨는다.
 * 마이는 2026-11-12에 탭에서 빠져 홈 상단 줄의 꾸기 그림 단추로 들어간다(S15P31E101-654).
 * 탭 이동은 홈까지 꺼내며 탭마다 백스택을 저장·복원하므로, 탭 아래 화면에서 뒤로 가면 그 탭 루트로, 홈이 아닌 탭 루트에서는 홈으로, 홈에서는 앱을 닫는다.
 * 홈 탭(home)은 :feature:home의 홈 화면이다(ADR-0028, S15P31E101-194). 개발용 경로 목록은 개발 메뉴(dev-menu)로 옮겼고,
 * 디버그 빌드에서 홈 로고를 길게 눌러 연다. 개발 메뉴는 탭 루트가 아니므로 탭 바가 숨는다.
 *
 * [authState]가 로그아웃이면 시작·로그인 밖의 화면에서 백스택을 지우고 로그인으로 간다(REQ-NF-02, S15P31E101-134). 로그아웃, 재발급 실패,
 * 프로세스 재생성 뒤 토큰이 없는 경우가 모두 이 판단([AuthRouteGuard])을 거친다.
 *
 * 폰 홈 화면 위젯을 눌러 열었으면 [widgetDestination]에 목적지가 있다. 작성 중인 화면에서 본문을 누르면 화면을 유지한다.
 * 식사 사진 목적지는 홈 위에 연다. 뒤로 가면 홈으로 돌아온다(플랜 S15P31E101-448 D2·D10).
 * 운동 목적지는 홈 위에 운동 탭을, 진행 중이면 그 위에 운동 화면을 연다(플랜 S15P31E101-449 D8).
 */
@Composable
internal fun NyamNavHost(
    authState: AuthState,
    widgetDestination: PendingWidgetDestination,
) {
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
    LaunchedEffect(authState, currentRoute, widgetDestination.route, widgetDestination.fromNotification) {
        val route = widgetDestination.takeForNavigation(authState, currentRoute) ?: return@LaunchedEffect
        navController.navigateClearingBackStack(MainTabs.HOME_ROUTE)
        WidgetDestination.stackOf(route).forEach { step ->
            val tab = MainTabs.tabOf(step)
            if (tab != null) navController.navigateToTab(tab) else navController.navigate(step)
        }
    }
    val selectedTab = MainTabs.tabOf(currentRoute)
    val tabBarDensity = LocalDensity.current
    val bottomInsetPx = WindowInsets.safeDrawing.getBottom(tabBarDensity)
    // 일반 탭 화면은 screen이 아래 여백을 이미 확보한다. 장면 화면에만 시스템 바 높이를 더한다.
    val sceneBottomInsetPx = if (currentRoute == "home" || currentRoute == "growth-home") bottomInsetPx else 0
    val tabBarInsetPx = with(tabBarDensity) { GTheme.spacing.tabBarInset.toPx() } + sceneBottomInsetPx
    // 탭 바와 시스템 바의 실제 높이를 함께 전달한다. 배경은 두 영역 뒤에도 이어진다.
    CompositionLocalProvider(
        // 각 Route의 GTheme이 밀도를 키워도 실제 여백은 탭 바와 같은 크기를 유지한다.
        LocalGTabBarInset providesComputed {
            if (selectedTab != null) with(LocalDensity.currentValue) { tabBarInsetPx.toDp() } else 0.dp
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NyamNavGraph(
                navController = navController,
                modifier = Modifier.fillMaxSize(),
            )
            if (selectedTab != null) {
                GTheme {
                    // E05의 62dp 높이와 44dp·22dp 여백은 G 시안의 확대 배율을 적용하지 않는다.
                    CompositionLocalProvider(LocalDensity provides tabBarDensity) {
                        GBottomBar(
                            selected = selectedTab,
                            onSelect = navController::navigateToTab,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 화면 배경을 깐 뒤 시스템 바의 안전 여백을 준다. 앱 루트([MainActivity])는 여백을 주지 않는다.
 * 상태 표시줄 뒤까지 배경을 그리는 화면(홈·성장 탭)만 [composable]을 바로 쓰고 여백을 스스로 처리한다.
 * 여백을 NavHost 전체에 걸면 그 화면으로 오가는 전환 동안 나가는 화면이 위아래로 밀린다. 그래서 화면 단위로 건다.
 */
private fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) {
    composable(route = route, arguments = arguments) { entry ->
        // G 시안의 단색 배경은 노치까지 이어 그리고, 버튼과 글자만 안전 영역에 둔다.
        val background =
            when (route) {
                "meal-home", "workout-home", "my" -> GTheme.colors.background
                NutritionChatNavigation.ROUTE, WeeklyReportNavigation.ROUTE, WEIGHT_RECORDS_ROUTE, TARGET_CALORIE_ROUTE ->
                    GTheme.colors.background
                else -> KkugiTheme.colors.bgLayerDefault
            }
        val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        val bottomInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        // 운영 화면은 G 배경을 쓴다. 로그인 고유 장면과 개발 화면은 기존 기본색을 유지한다.
        val bottomBackground =
            when (route) {
                "login", DEV_MENU_ROUTE, "design-catalog" -> KkugiTheme.colors.bgLayerDefault
                else -> GTheme.colors.background
            }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    // 좌우와 아래 띠를 칠해 상태 표시줄 배경은 그대로 둔다.
                    val left = horizontalInsets.getLeft(this, layoutDirection).toFloat()
                    val right = horizontalInsets.getRight(this, layoutDirection).toFloat()
                    val bottom = bottomInsets.getBottom(this).toFloat()
                    drawRect(bottomBackground, topLeft = Offset(0f, size.height - bottom), size = Size(size.width, bottom))
                    drawRect(background, size = Size(left, size.height))
                    drawRect(background, topLeft = Offset(size.width - right, 0f), size = Size(right, size.height))
                }.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .windowInsetsPadding(bottomInsets),
        ) {
            content(entry)
        }
    }
}

/** 화면 등록. 새 화면은 아래 `nyamnyam:destinations` 표식 위에 붙인다 */
@Composable
private fun NyamNavGraph(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    // 배지 알림으로 성장 탭에 들어왔는지. 성장 탭이 한 번 읽으면 지운다(S15P31E101-704)
    var growthFromBadgeNotice by remember { mutableStateOf(false) }
    // 시작 경로는 첫 화면을 고르는 빈 화면이다. 여기서 나갈 때 기본 전환(0.7초 페이드)을 쓰면 하단 탭만 먼저 보이고
    // 홈 내용이 흐리게 들어오는 빈 구간이 생긴다. 그래서 시작 경로를 떠날 때는 전환 없이 바로 바꾼다(S15P31E101-706)
    NavHost(
        navController = navController,
        startDestination = "start",
        modifier = modifier,
        enterTransition = { StartTransition.enter(initialState.destination.route) },
        exitTransition = { StartTransition.exit(initialState.destination.route) },
        popEnterTransition = { fadeIn(tween(NAV_FADE_MILLIS)) },
        popExitTransition = { fadeOut(tween(NAV_FADE_MILLIS)) },
    ) {
        screen(route = "start") {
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
        screen(route = "login") {
            LoginRoute(onLoggedIn = { onboarded -> navController.navigateClearingBackStack(if (onboarded) "home" else "onboarding") })
        }
        // 홈(REQ-HOME-01·02·05·06, E05). 촬영은 식사 탭에서 시작하므로 홈에는 촬영 입구가 없다.
        // 마지막 끼니 카드의 "이대로 기록"은 보던 장의 음식을 모두 담아 추천 음식 기록을 연다
        // 홈도 성장 탭처럼 정원을 상태 표시줄 뒤까지 그린다. 위쪽 여백은 홈 화면이 위쪽 줄에 직접 준다(S15P31E101-704)
        composable(route = "home") { entry ->
            HomeRoute(
                onOpenDietStreak = { navController.navigateFrom(entry, StreakDetailNavigation.ROUTE) },
                // 성장은 탭 루트가 됐다. 탭을 눌러 간 것과 같은 백스택을 만들도록 탭 이동으로 간다(S15P31E101-654)
                onOpenGrowth = { navController.navigateToTab(KkugiTab.Growth) },
                onOpenWeeklyReport = { week -> navController.navigateFrom(entry, WeeklyReportNavigation.route(week.toString())) },
                onOpenChat = { navController.navigateFrom(entry, NutritionChatNavigation.ROUTE) },
                onOpenNotifications = { navController.navigateFrom(entry, NotificationInboxNavigation.ROUTE) },
                // 마이는 탭에서 빠져 홈 상단 줄로 들어온다. 쌓이는 화면이라 탭 바가 숨는다(S15P31E101-654)
                onOpenMy = { navController.navigateFrom(entry, "my") },
                onLastMeal = { foods ->
                    val prefilled =
                        foods.map { food ->
                            val n = food.nutritionPer100g
                            PrefilledMealFood(
                                catalogId = food.id,
                                name = food.name,
                                grams = food.grams,
                                nutritionPer100g = MealNutrition(n.kcal, n.carbohydrateG, n.proteinG, n.fatG),
                            )
                        }
                    if (prefilled.isNotEmpty()) navController.navigateFrom(entry, PrefilledMealEntryNavigation.route(prefilled))
                },
                onOpenDevMenu =
                    if (BuildConfig.DEBUG) {
                        { navController.navigateFrom(entry, DEV_MENU_ROUTE) }
                    } else {
                        null
                    },
            )
            // 홈 첫 진입의 알림 권한 안내(Q-MEMBER-16, S15P31E101-363 D8). 판단과 기록은 Member가 하고, 보일 때가 아니면 아무것도 그리지 않는다
            NotificationPermissionPromptRoute()
        }
        // 알림함(H4, S15P31E101-615). 홈 종 아이콘으로 연다. 주간 리포트 알림은 그 리포트를 알림함 위에 열고, 끼니 추천 알림은 홈으로 돌아간다. 뱃지 알림은 성장 탭을 연다
        screen(route = NotificationInboxNavigation.ROUTE) { entry ->
            NotificationInboxRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onOpenWeeklyReport = { week -> navController.navigateFrom(entry, WeeklyReportNavigation.route(week.toString())) },
                onBackToHome = { navController.popBackStackFrom(entry) },
                // 성장이 탭 루트가 되어 탭 이동으로 연다(S15P31E101-654).
                // 알림함을 남긴 채 탭으로 가면 navigateToTab의 saveState가 알림함까지 저장한다.
                // 그러면 나중에 홈 탭을 눌렀을 때 restoreState가 알림함을 되살려 홈 대신 알림함이 보인다(리뷰 F1).
                // 그래서 알림함을 먼저 꺼내고 탭으로 간다. 다른 탭의 상태 보존은 그대로다
                onOpenGrowth = {
                    growthFromBadgeNotice = true
                    navController.popBackStackFrom(entry)
                    navController.navigateToTab(KkugiTab.Growth)
                },
            )
        }
        // 개발 메뉴. 탭이 아닌 개발용 화면으로 가는 목록이다. 디버그 빌드에서 홈 로고를 길게 눌러 연다
        screen(route = DEV_MENU_ROUTE) {
            DevMenu(onNavigate = { route -> navController.navigate(route) })
        }
        // 마이(REQ-MEMBER-04·08). 프로필 요약, 프로필 수정 입구, 로그아웃. 로그아웃하면 [AuthRouteGuard]가 로그인으로 보낸다(S15P31E101-189)
        screen(route = "my") { entry ->
            MyRoute(
                // Play에 올리는 빌드는 versionName이 같고 versionCode만 달라, 설치된 빌드를 구분하도록 둘을 함께 보인다(S15P31E101-556)
                versionName = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                // 마이는 탭이 아니라 홈에서 쌓여 열린다. 뒤로가기가 있어야 나갈 수 있다(S15P31E101-654)
                onBack = { navController.popBackStackFrom(entry) },
                onEditProfile = { navController.navigateFrom(entry, "profile") },
                onOpenWeightRecords = { navController.navigateFrom(entry, WEIGHT_RECORDS_ROUTE) },
                onWithdraw = { navController.navigateFrom(entry, WITHDRAWAL_ROUTE) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
                onOpenBadges = { navController.navigateFrom(entry, BadgeCollectionNavigation.ROUTE) },
                // "목표 칼로리" 줄은 프로필 수정이 아니라 Coaching의 목표 칼로리 화면으로 간다(S15P31E101-604)
                onOpenTargetCalorie = { navController.navigateFrom(entry, TARGET_CALORIE_ROUTE) },
                // 머리 카드는 그림·닉네임, "목표·신체 정보" 카드는 건강 목표와 신체 정보 수정으로 간다(S15P31E101-624)
                onEditBody = { navController.navigateFrom(entry, PROFILE_BODY_ROUTE) },
                // 뱃지 선반은 growth 것이다. member는 자리만 두고 :app이 꽂는다(S15P31E101-624)
                badgeShelf = { shelfModifier, shelfEnabled ->
                    BadgeShelfRoute(
                        onOpen = { navController.navigateFrom(entry, BadgeCollectionNavigation.ROUTE) },
                        modifier = shelfModifier,
                        enabled = shelfEnabled,
                    )
                },
            )
        }
        // 탈퇴 안내와 확인(REQ-MEMBER-10, S15P31E101-286). 마이 화면의 "탈퇴하기"에서 들어온다. 탭 루트가 아니라 탭 바가 숨는다.
        // 탈퇴하면 로그인 상태가 탈퇴로 바뀌어 [AuthRouteGuard]가 로그인으로 보낸다
        screen(route = WITHDRAWAL_ROUTE) { entry ->
            WithdrawalRoute(onBack = { navController.popBackStackFrom(entry) })
        }
        screen(route = "meal-home") { entry ->
            MealHomeRoute(
                onCapture = { navController.navigateFrom(entry, MealPhotoNavigation.ROUTE) },
                onPickPhoto = { navController.navigateFrom(entry, MealPhotoNavigation.GALLERY_ROUTE) },
                onSearchFood = { navController.navigateFrom(entry, MealEntryNavigation.SEARCH_ROUTE) },
                onOpenMeal = { mealId -> navController.navigateFrom(entry, MealDetailNavigation.route(mealId)) },
            )
        }
        // 식사 상세(REQ-MEAL-08·12). 식사 탭 목록에서 들어온다(S15P31E101-255). 탭 루트가 아니라 탭 바가 숨는다.
        // 오늘 식사의 "수정하기"는 수정 화면으로 가고, "삭제"는 상세 위에 확인 대화상자를 띄운다(S15P31E101-256, REQ-MEAL-09).
        // 지우면 식사 목록으로 돌아가며 목록은 다시 보일 때 새로 읽는다. 대화상자를 띄운 것은 화면을 돌려도 남게 저장한다
        screen(
            route = MealDetailNavigation.ROUTE,
            arguments = listOf(navArgument(MealDetailNavigation.ARG_MEAL_ID) { type = NavType.LongType }),
        ) { entry ->
            var deletingMealId by rememberSaveable { mutableStateOf<Long?>(null) }
            MealDetailRoute(
                mealId = requireNotNull(entry.arguments).getLong(MealDetailNavigation.ARG_MEAL_ID),
                onBack = { navController.popBackStackFrom(entry) },
                onEdit = { mealId -> navController.navigateFrom(entry, MealEditNavigation.route(mealId)) },
                onDelete = { mealId -> deletingMealId = mealId },
            )
            deletingMealId?.let { mealId ->
                MealDeleteDialog(
                    mealId = mealId,
                    onDismiss = { deletingMealId = null },
                    onDeleted = {
                        deletingMealId = null
                        navController.popBackStackFrom(entry, "meal-home")
                    },
                )
            }
        }
        // 오늘 식사 수정(REQ-MEAL-09, S15P31E101-256). 저장하면 상세로 돌아가 상세가 다시 읽고, 없어진 기록이면 목록으로 간다
        screen(
            route = MealEditNavigation.ROUTE,
            arguments = listOf(navArgument(MealEditNavigation.ARG_MEAL_ID) { type = NavType.LongType }),
        ) { entry ->
            MealEditRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onSaved = { navController.popBackStackFrom(entry) },
                onGone = { navController.popBackStackFrom(entry, "meal-home") },
            )
        }
        // 추천 음식 기록. 홈 마지막 끼니 카드의 음식 목록을 한 인자로 받는다(E05)
        screen(
            route = PrefilledMealEntryNavigation.ROUTE,
            arguments = listOf(navArgument(PrefilledMealEntryNavigation.ARG_FOODS) { type = NavType.StringType }),
        ) { entry ->
            val encoded = requireNotNull(entry.arguments?.getString(PrefilledMealEntryNavigation.ARG_FOODS))
            val foods = remember(encoded) { PrefilledMealEntryNavigation.decode(encoded) }
            PrefilledMealEntryRoute(
                foods = foods,
                onBack = { navController.popBackStackFrom(entry) },
                onDone = { navController.navigateClearingBackStack("home") },
            )
        }
        // 사진 촬영·선택·업로드(REQ-MEAL-01·02·13, S15P31E101-252). 지금은 개발 메뉴에서 열고, 홈 촬영 버튼은 S15P31E101-209가 이 경로로 연결한다.
        // 인식 결과의 확인·저장도 이 목적지 안에서 한다(S15P31E101-262). 저장하면 백스택을 홈까지 비우고 식단 탭에서 오늘 식사를 보인다
        screen(route = MealPhotoNavigation.ROUTE) { entry ->
            MealPhotoRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onSaved = {
                    navController.navigateClearingBackStack("home")
                    navController.navigateToTab(KkugiTab.Meal)
                },
            )
        }
        // 식단 탭 기록 메뉴의 "앨범에서 고르기"(REQ-MEAL-01). 촬영과 같은 흐름이고 사진만 사진 선택기에서 고른다
        screen(route = MealPhotoNavigation.GALLERY_ROUTE) { entry ->
            MealPhotoRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onSaved = {
                    navController.navigateClearingBackStack("home")
                    navController.navigateToTab(KkugiTab.Meal)
                },
                source = MealPhotoSource.GALLERY,
            )
        }
        // 식단 탭 기록 메뉴의 "음식 이름으로 찾기"(REQ-MEAL-06). 저장하면 식단 탭 목록으로 돌아가고, 목록은 다시 보일 때 새로 읽는다
        screen(route = MealEntryNavigation.SEARCH_ROUTE) { entry ->
            SearchMealEntryRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onDone = { navController.popBackStackFrom(entry, "meal-home") },
            )
        }
        screen(route = "workout-home") { entry ->
            // 운동 탭(시안 W1′·W14·W17·W29). 달력과 이번 주 타일은 한 달 일정(W22b), 그 왼쪽 기록 단추는 운동 기록 목록,
            // "내 루틴 전체 보기"는 내 루틴으로 간다. W29의 끝내기·버리기는 운동 화면의 확인으로 연다.
            // W27에서 고른 새 운동은 이 항목에 남아 있다가 운동 탭으로 돌아왔을 때 진행 중 운동이 없으면 시작한다
            WorkoutHomeRoute(
                onOpenRoutines = { navController.navigateFrom(entry, RoutineListNavigation.ROUTE) },
                onOpenSchedule = { navController.navigateFrom(entry, WorkoutScheduleNavigation.ROUTE) },
                onOpenRecords = { navController.navigateFrom(entry, WorkoutRecordListNavigation.ROUTE) },
                onStartRoutine = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.routeForRoutine(id)) },
                onStartFree = { navController.navigateFrom(entry, WorkoutSessionNavigation.FREE_ROUTE) },
                onResumeSession = { navController.navigateFrom(entry, WorkoutSessionNavigation.RESUME_ROUTE) },
                onFinishSession = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.finishRoute(id)) },
                onCancelSession = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.cancelRoute(id)) },
                onCreateRoutine = { navController.navigateFrom(entry, RoutineEditorNavigation.routeFor(null)) },
                onStartSchedule = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.routeForSchedule(id)) },
                onOpenRecommend = { times -> navController.navigateFrom(entry, RoutineRecommendNavigation.routeFor(times)) },
                consumeRecommendResult = {
                    entry.savedStateHandle.remove<String>(RoutineRecommendNavigation.RESULT_KEY)?.let { name ->
                        RoutineRecommendResult.entries.find { it.name == name }
                    }
                },
                consumeRecommendCount = { entry.savedStateHandle.remove<Int>(RoutineRecommendNavigation.RESULT_COUNT_KEY) },
                consumePendingStart = {
                    com.nyamnyam.feature.workout.ui.workoutstart.PendingStart.decode(
                        entry.savedStateHandle.remove<String>(WorkoutStartNavigation.PENDING_START_KEY),
                    )
                },
            )
        }
        // 운동 기록 목록과 상세(REQ-WORKOUT-28, S15P31E101-117). 조회만 한다(REQ-WORKOUT-30)
        screen(route = WorkoutRecordListNavigation.ROUTE) { entry ->
            WorkoutRecordListRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onOpenRecord = { record ->
                    navController.navigateFrom(entry, WorkoutRecordDetailNavigation.route(record.clientId, record.serverId))
                },
                // 위 오른쪽 "운동별"은 운동 고르기(W53)로 간다(화면 설계 2 W10′a)
                onOpenExerciseStats = { navController.navigateFrom(entry, ExerciseStatsNavigation.PICK_ROUTE) },
            )
        }
        screen(
            route = WorkoutRecordDetailNavigation.ROUTE,
            arguments =
                listOf(
                    navArgument(WorkoutRecordDetailNavigation.ARG_CLIENT_ID) { type = NavType.StringType },
                    navArgument(WorkoutRecordDetailNavigation.ARG_SERVER_ID) {
                        type = NavType.LongType
                        defaultValue = WorkoutRecordDetailNavigation.NO_SERVER_ID
                    },
                ),
        ) { entry ->
            WorkoutRecordDetailRoute(
                onBack = { navController.popBackStackFrom(entry) },
                // 종목 이름 줄은 그 운동의 변화와 PR(W54·W57)로, 맨 아래 "{루틴} 편집하기"는 루틴 편집(W3)으로 간다(화면 설계 2 W9′)
                // 운동별 변화와 기록 상세는 서로를 연다. 이미 연 화면이면 그 화면으로 돌아가 같은 화면이 끝없이 쌓이지 않게 한다(S15P31E101-740)
                onOpenExercise = { id -> navController.navigateOrPopTo(entry, ExerciseStatsNavigation.route(id)) },
                onOpenRoutine = { id -> navController.navigateFrom(entry, RoutineEditorNavigation.routeFor(id)) },
            )
        }
        // 운동별 기록(REQ-WORKOUT-29·31, 화면 설계 2 W53-W57). 고르기에서 운동 하나의 변화와 현재 PR로, 날짜·PR 줄에서 기록 상세로 간다
        screen(route = ExerciseStatsNavigation.PICK_ROUTE) { entry ->
            ExercisePickRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onOpenExercise = { id -> navController.navigateFrom(entry, ExerciseStatsNavigation.route(id)) },
            )
        }
        screen(
            route = ExerciseStatsNavigation.ROUTE,
            arguments = listOf(navArgument(ExerciseStatsNavigation.ARG_EXERCISE_ID) { type = NavType.LongType }),
        ) { entry ->
            ExerciseStatsRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onOpenRecord = { clientId, serverId ->
                    navController.navigateOrPopTo(entry, WorkoutRecordDetailNavigation.route(clientId, serverId))
                },
            )
        }
        // 한 달 일정(시안 W22b·W23·W24·W25, REQ-WORKOUT-03, S15P31E101-119). 오른쪽 위 "기록 목록"은 운동 기록 목록으로 간다.
        // 진행 중 일정은 이어 하기·끝내기·취소 중에 고른다(D48, S15P31E101-365). W27은 고른 새 일정을 운동 탭 항목에 남긴다
        screen(route = WorkoutScheduleNavigation.ROUTE) { entry ->
            val keepNext = { next: String ->
                runCatching { navController.getBackStackEntry("workout-home") }
                    .getOrNull()
                    ?.savedStateHandle
                    ?.set(WorkoutStartNavigation.PENDING_START_KEY, next)
            }
            WorkoutScheduleRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onStartSchedule = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.routeForSchedule(id)) },
                onResumeSession = { navController.navigateFrom(entry, WorkoutSessionNavigation.RESUME_ROUTE) },
                onFinishSession = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.finishRoute(id)) },
                onCancelSession = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.cancelRoute(id)) },
                onOpenRecords = { navController.navigateFrom(entry, WorkoutRecordListNavigation.ROUTE) },
                onOpenRecord = { clientId, serverId ->
                    navController.navigateFrom(entry, WorkoutRecordDetailNavigation.route(clientId, serverId))
                },
                onCreateRoutine = { navController.navigateFrom(entry, RoutineEditorNavigation.routeFor(null)) },
                onSaveAndStart = { clientId, next ->
                    keepNext(next.encode())
                    navController.navigateFrom(entry, WorkoutSessionNavigation.finishRoute(clientId))
                },
                onDiscardAndStart = { clientId, next ->
                    keepNext(next.encode())
                    navController.navigateFrom(entry, WorkoutSessionNavigation.cancelRoute(clientId))
                },
            )
        }
        // 루틴 목록과 편집(REQ-WORKOUT-02, S15P31E101-114). 편집에서 종목 추가는 검색 화면으로 가고 결과를 편집 항목에 돌려받는다
        screen(route = RoutineListNavigation.ROUTE) { entry ->
            RoutineListRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onOpenRoutine = { id -> navController.navigateFrom(entry, RoutineEditorNavigation.routeFor(id)) },
                onCreateRoutine = { navController.navigateFrom(entry, RoutineEditorNavigation.routeFor(null)) },
                // 내 루틴에서 바로 시작(S15P31E101-762). 운동 탭의 "시작"과 같은 경로로 일정 없이 그 루틴을 연다
                onStartRoutine = { id -> navController.navigateFrom(entry, WorkoutSessionNavigation.routeForRoutine(id)) },
                consumeRoutineGone = { entry.savedStateHandle.remove<Boolean>(RoutineListNavigation.GONE_KEY) == true },
                consumeRoutineCreated = { entry.savedStateHandle.remove<Boolean>(RoutineListNavigation.CREATED_KEY) == true },
                onOpenRecommend = { times -> navController.navigateFrom(entry, RoutineRecommendNavigation.routeFor(times)) },
                consumeRecommendResult = {
                    entry.savedStateHandle.remove<String>(RoutineRecommendNavigation.RESULT_KEY)?.let { name ->
                        RoutineRecommendResult.entries.find { it.name == name }
                    }
                },
                consumeRecommendCount = { entry.savedStateHandle.remove<Int>(RoutineRecommendNavigation.RESULT_COUNT_KEY) },
            )
        }
        // 루틴 추천(REQ-WORKOUT-32, S15P31E101-490, 시안 W43~W47). 운동 바꾸기는 검색 화면을 처음 부위·부위 고정과 함께 열고 결과를 이 항목에 돌려받는다.
        // 가져오면 결과와 가져온 수를 연 화면에 남기고 돌아간다. 연 화면이 "루틴 N개를 가져왔어요" 알림을 띄운다.
        // 저장됐는지 모를 때의 "내 루틴 보기"는 연 화면이 내 루틴이 아니면 내 루틴을 새로 연다. "루틴 직접 만들기"는 이 화면을 빼고 새 루틴 편집을 연다
        screen(
            route = RoutineRecommendNavigation.ROUTE,
            arguments = listOf(navArgument(RoutineRecommendNavigation.ARG_TIMES_PER_WEEK) { type = NavType.IntType }),
        ) { entry ->
            RoutineRecommendRoute(
                onBack = { navController.popBackStackFrom(entry) },
                // 추천의 "다른 종목으로 바꾸기"는 운동 찾기의 바꾸기 모드(W45)를 연다
                onSearchExercise = { swap ->
                    val route =
                        swap.currentExerciseId?.let { id ->
                            ExerciseSearchNavigation.swapRouteFor(
                                swap.bodyPart,
                                swap.lockBodyPart,
                                swap.routineName,
                                id,
                                swap.currentExerciseName,
                            )
                        } ?: ExerciseSearchNavigation.routeFor(swap.bodyPart, swap.lockBodyPart)
                    navController.navigateFrom(entry, route)
                },
                consumeSelectedExerciseId = { entry.savedStateHandle.remove<Long>(ExerciseSearchNavigation.RESULT_KEY) },
                onCreateRoutine = {
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.navigate(RoutineEditorNavigation.routeFor(null)) {
                            popUpTo(RoutineRecommendNavigation.ROUTE) { inclusive = true }
                        }
                    }
                },
                onFinished = { result, count ->
                    navController.previousBackStackEntry?.savedStateHandle?.let { handle ->
                        handle[RoutineRecommendNavigation.RESULT_KEY] = result.name
                        if (count > 0) handle[RoutineRecommendNavigation.RESULT_COUNT_KEY] = count
                    }
                    navController.popBackStackFrom(entry)
                },
                onOpenRoutineList = { result ->
                    val previous = navController.previousBackStackEntry
                    previous?.savedStateHandle?.set(RoutineRecommendNavigation.RESULT_KEY, result.name)
                    if (previous?.destination?.route == RoutineListNavigation.ROUTE) {
                        navController.popBackStackFrom(entry)
                    } else if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.navigate(RoutineListNavigation.ROUTE) {
                            popUpTo(RoutineRecommendNavigation.ROUTE) { inclusive = true }
                        }
                        navController.currentBackStackEntry?.savedStateHandle?.set(RoutineRecommendNavigation.RESULT_KEY, result.name)
                    }
                },
                onOpenAiSurvey = { times, goal -> navController.navigateFrom(entry, AiRoutineSurveyNavigation.routeFor(times, goal)) },
            )
        }
        // AI 추천 설문(REQ-WORKOUT-01, S15P31E101-575, 시안 W48a·W50·W51). 결과를 받으면 설문을 뒤에 남기고 결과를 연다.
        // 실패 화면의 "루틴 직접 만들기"는 추천 흐름을 빼고 새 루틴 편집을 연다
        screen(
            route = AiRoutineSurveyNavigation.ROUTE,
            arguments =
                listOf(
                    navArgument(AiRoutineSurveyNavigation.ARG_TIMES_PER_WEEK) { type = NavType.IntType },
                    navArgument(AiRoutineSurveyNavigation.ARG_HEALTH_GOAL) {
                        type = NavType.StringType
                        nullable = true
                    },
                ),
        ) { entry ->
            AiRoutineSurveyRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onOpenResult = { id -> navController.navigateFrom(entry, AiRoutineResultNavigation.routeFor(id)) },
                onCreateRoutine = {
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.navigate(RoutineEditorNavigation.routeFor(null)) {
                            popUpTo(RoutineRecommendNavigation.ROUTE) { inclusive = true }
                        }
                    }
                },
            )
        }
        // AI 추천 결과(시안 W52). 뒤로 가면 설문으로 간다. 가져오면 규칙 추천까지 닫고 추천을 연 화면에 결과와 가져온 수를 남긴다.
        // 저장됐는지 모를 때의 "내 루틴 보기"는 규칙 추천을 연 화면이 내 루틴이 아니면 내 루틴을 새로 연다
        screen(
            route = AiRoutineResultNavigation.ROUTE,
            arguments = listOf(navArgument(AiRoutineResultNavigation.ARG_RECOMMENDATION_ID) { type = NavType.LongType }),
        ) { entry ->
            AiRoutineResultRoute(
                onBack = { navController.popBackStackFrom(entry) },
                // 추천의 "다른 종목으로 바꾸기"는 운동 찾기의 바꾸기 모드(W45)를 연다
                onSearchExercise = { swap ->
                    val route =
                        swap.currentExerciseId?.let { id ->
                            ExerciseSearchNavigation.swapRouteFor(
                                swap.bodyPart,
                                swap.lockBodyPart,
                                swap.routineName,
                                id,
                                swap.currentExerciseName,
                            )
                        } ?: ExerciseSearchNavigation.routeFor(swap.bodyPart, swap.lockBodyPart)
                    navController.navigateFrom(entry, route)
                },
                consumeSelectedExerciseId = { entry.savedStateHandle.remove<Long>(ExerciseSearchNavigation.RESULT_KEY) },
                onFinished = { result, count ->
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED &&
                        navController.popBackStack(RoutineRecommendNavigation.ROUTE, inclusive = true)
                    ) {
                        navController.currentBackStackEntry?.savedStateHandle?.let { handle ->
                            handle[RoutineRecommendNavigation.RESULT_KEY] = result.name
                            if (count > 0) handle[RoutineRecommendNavigation.RESULT_COUNT_KEY] = count
                        }
                    }
                },
                onOpenRoutineList = { result ->
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED &&
                        navController.popBackStack(RoutineRecommendNavigation.ROUTE, inclusive = true)
                    ) {
                        navController.currentBackStackEntry?.savedStateHandle?.set(RoutineRecommendNavigation.RESULT_KEY, result.name)
                        if (navController.currentBackStackEntry?.destination?.route != RoutineListNavigation.ROUTE) {
                            navController.navigate(RoutineListNavigation.ROUTE)
                            navController.currentBackStackEntry?.savedStateHandle?.set(RoutineRecommendNavigation.RESULT_KEY, result.name)
                        }
                    }
                },
                onCreateRoutine = {
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.navigate(RoutineEditorNavigation.routeFor(null)) {
                            popUpTo(RoutineRecommendNavigation.ROUTE) { inclusive = true }
                        }
                    }
                },
            )
        }
        screen(
            route = RoutineEditorNavigation.ROUTE,
            arguments =
                listOf(
                    navArgument(RoutineEditorNavigation.ARG_ROUTINE_ID) {
                        type = NavType.LongType
                        defaultValue = RoutineEditorNavigation.NEW_ROUTINE_ID
                    },
                ),
        ) { entry ->
            RoutineEditorRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onFinished = { result ->
                    // 서버가 없다고 답한 루틴이면 목록이 안내하도록 표시를 남기고 돌아간다(D50)
                    if (result == RoutineEditorResult.GONE) {
                        navController.previousBackStackEntry?.savedStateHandle?.set(RoutineListNavigation.GONE_KEY, true)
                    }
                    // 새 루틴을 저장했으면 목록이 주간 목표가 없을 때 선택 시트를 연다(S15P31E101-358)
                    val isNew = entry.arguments?.getLong(RoutineEditorNavigation.ARG_ROUTINE_ID) == RoutineEditorNavigation.NEW_ROUTINE_ID
                    if (result == RoutineEditorResult.SAVED && isNew) {
                        navController.previousBackStackEntry?.savedStateHandle?.set(RoutineListNavigation.CREATED_KEY, true)
                    }
                    navController.popBackStackFrom(entry)
                },
                // 종목은 여러 개를 한 번에 고른다(W4, S15P31E101-645)
                onAddExercise = { navController.navigateFrom(entry, ExerciseSearchNavigation.MULTI_ROUTE) },
                consumeSelectedExerciseIds = {
                    entry.savedStateHandle.remove<LongArray>(ExerciseSearchNavigation.RESULT_IDS_KEY)?.toList()
                },
            )
        }
        // 운동 시작·세트 입력·휴식(REQ-WORKOUT-09·12·14, S15P31E101-98). 진행 중 세션이 있으면 어느 진입이든 그 세션을 연다(D19).
        // 종목 추가는 검색 화면으로 가고 결과를 이 화면 항목에 돌려받는다. 탭 루트가 아니라 탭 바가 숨는다.
        // 끝내면 진행 화면을 빼고 완료 화면으로 가고(S15P31E101-102), 취소하면 운동 홈까지 꺼낸다(S15P31E101-99)
        screen(
            route = WorkoutSessionNavigation.ROUTE,
            arguments =
                listOf(
                    navArgument(WorkoutSessionNavigation.ARG_ROUTINE_ID) {
                        type = NavType.LongType
                        defaultValue = WorkoutSessionNavigation.NO_ROUTINE_ID
                    },
                    navArgument(WorkoutSessionNavigation.ARG_RESUME) {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument(WorkoutSessionNavigation.ARG_SCHEDULE_ID) {
                        type = NavType.LongType
                        defaultValue = WorkoutSessionNavigation.NO_SCHEDULE_ID
                    },
                    navArgument(WorkoutSessionNavigation.ARG_ACTION) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument(WorkoutSessionNavigation.ARG_SESSION_ID) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
        ) { entry ->
            WorkoutSessionRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onAddExercise = { navController.navigateFrom(entry, ExerciseSearchNavigation.ROUTE) },
                consumeSelectedExerciseId = { entry.savedStateHandle.remove<Long>(ExerciseSearchNavigation.RESULT_KEY) },
                onExit = { navController.popBackStackFrom(entry, "workout-home") },
                onFinished = { clientId ->
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.navigate(WorkoutFinishNavigation.route(clientId)) {
                            popUpTo(WorkoutSessionNavigation.ROUTE) { inclusive = true }
                        }
                    }
                },
            )
        }
        // 운동 완료(REQ-WORKOUT-25 중 운동 시간, D42, S15P31E101-102). 확인과 뒤로가기 모두 운동 홈까지 꺼낸다
        screen(
            route = WorkoutFinishNavigation.ROUTE,
            arguments = listOf(navArgument(WorkoutFinishNavigation.ARG_CLIENT_ID) { type = NavType.StringType }),
        ) { entry ->
            WorkoutFinishRoute(
                onDone = { navController.popBackStackFrom(entry, "workout-home") },
                // "기록 보기"는 확인과 같이 운동 탭까지 꺼낸 뒤 상세를 연다. 상세에서 뒤로 가면 운동 탭이다(W8′-1).
                // 일정·루틴 화면에서 시작했어도 그 화면으로 돌아가지 않는다. 운동 탭이 백스택에 없으면 완료 화면만 뺀다
                onOpenRecord = { clientId ->
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        val home = runCatching { navController.getBackStackEntry("workout-home") }.isSuccess
                        navController.navigate(WorkoutRecordDetailNavigation.route(clientId, null)) {
                            if (home) popUpTo("workout-home") else popUpTo(WorkoutFinishNavigation.ROUTE) { inclusive = true }
                        }
                    }
                },
                // 반영 결과 시트(W40)의 "루틴 보기"는 기록 보기와 같이 운동 탭까지 꺼낸 뒤 루틴 편집(W3)을 연다
                onOpenRoutine = { routineId ->
                    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        val home = runCatching { navController.getBackStackEntry("workout-home") }.isSuccess
                        navController.navigate(RoutineEditorNavigation.routeFor(routineId)) {
                            if (home) popUpTo("workout-home") else popUpTo(WorkoutFinishNavigation.ROUTE) { inclusive = true }
                        }
                    }
                },
            )
        }
        screen(
            route = ExerciseSearchNavigation.PATTERN,
            arguments =
                listOf(
                    navArgument(ExerciseSearchNavigation.ARG_BODY_PART) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument(ExerciseSearchNavigation.ARG_LOCK_BODY_PART) {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument(ExerciseSearchNavigation.ARG_MULTI_SELECT) {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    // 바꾸기 모드(W45). 셋 다 선택이라 기존 경로는 그대로 열린다
                    navArgument(ExerciseSearchNavigation.ARG_ROUTINE_NAME) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument(ExerciseSearchNavigation.ARG_CURRENT_EXERCISE_ID) {
                        type = NavType.LongType
                        defaultValue = ExerciseSearchNavigation.NO_EXERCISE_ID
                    },
                    navArgument(ExerciseSearchNavigation.ARG_CURRENT_EXERCISE_NAME) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
        ) { entry ->
            // 뒤로를 연타하면 루틴 편집·운동 화면까지 꺼내 고친 내용이 사라지므로, 이 화면이 맨 위일 때만 꺼낸다(S15P31E101-700)
            ExerciseSearchRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onExerciseSelected = { id ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(ExerciseSearchNavigation.RESULT_KEY, id)
                    navController.popBackStackFrom(entry)
                },
                onExercisesSelected = { ids ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(ExerciseSearchNavigation.RESULT_IDS_KEY, ids.toLongArray())
                    navController.popBackStackFrom(entry)
                },
            )
        }
        screen(route = NutritionChatNavigation.ROUTE) { entry ->
            NutritionChatRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
            )
        }
        screen(route = "coaching-home") {
            CoachingHomeRoute()
        }
        // 성장 장면은 노치와 상태 표시줄 뒤까지 그린다. 화면이 글자와 버튼의 안전 여백을 직접 준다
        composable(route = "growth-home") { entry ->
            GrowthHomeRoute(
                onOpenStreak = { navController.navigateFrom(entry, StreakDetailNavigation.ROUTE) },
                onOpenBadges = { navController.navigateFrom(entry, BadgeCollectionNavigation.ROUTE) },
                fromBadgeNotice = growthFromBadgeNotice,
                onBadgeNoticeHandled = { growthFromBadgeNotice = false },
                // 성장은 탭 루트라 뒤로가기를 두지 않는다. 시스템 뒤로가기는 홈 탭으로 간다(S15P31E101-654)
                // 주간 리포트 카드는 coaching 것이다. growth는 자리만 두고 :app이 꽂는다(S15P31E101-461 D2·D3)
                topCard = { cardModifier ->
                    WeeklyReportCardRoute(
                        onOpen = { week -> navController.navigateFrom(entry, WeeklyReportNavigation.route(week)) },
                        modifier = cardModifier,
                    )
                },
            )
        }
        // 주간 리포트(REQ-COACH-09). 성장 탭 카드와 주간 리포트 알림에서 들어온다(S15P31E101-461). 탭 루트가 아니라 탭 바가 숨는다
        screen(
            route = WeeklyReportNavigation.ROUTE,
            arguments = listOf(navArgument(WeeklyReportNavigation.ARG_WEEK_START_DATE) { type = NavType.StringType }),
        ) { entry ->
            WeeklyReportRoute(
                weekStartDate = requireNotNull(entry.arguments?.getString(WeeklyReportNavigation.ARG_WEEK_START_DATE)),
                onBack = { navController.popBackStackFrom(entry) },
                // 리포트 끝의 할 일 줄(S15P31E101-604)
                onOpenTargetCalorie = { navController.navigateFrom(entry, TARGET_CALORIE_ROUTE) },
                onOpenWeightRecords = { navController.navigateFrom(entry, WEIGHT_RECORDS_ROUTE) },
            )
        }
        screen(route = BadgeCollectionNavigation.ROUTE) { entry ->
            BadgeCollectionRoute(onBack = { navController.popBackStackFrom(entry) })
        }
        screen(route = StreakDetailNavigation.ROUTE) { entry ->
            StreakDetailRoute(onBack = { navController.popBackStackFrom(entry) })
        }
        // 공통 부품 확인용 카탈로그. 개발 메뉴에서 연다
        screen(route = "design-catalog") {
            KkugiCatalog()
        }
        screen(route = "home-sample") {
            KkugiHomeSample()
        }
        // 온보딩(REQ-MEMBER-05·07). 마치면 홈으로, 토큰이 통하지 않으면 로그인으로 가며 온보딩을 백스택에서 지운다
        screen(route = "onboarding") {
            OnboardingRoute(
                onFinished = { navController.navigateClearingBackStack("home") },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
            )
        }
        // 프로필 조회·수정(REQ-MEMBER-08·09). 마이 화면의 "프로필 수정"에서 들어온다(S15P31E101-189).
        // 몸무게는 프로필에 두지 않고 마이의 "체중 기록"에서 바꾼다(S15P31E101-334)
        screen(route = "profile") { entry ->
            ProfileRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
                onOpenWeightRecords = { navController.navigateFrom(entry, WEIGHT_RECORDS_ROUTE) },
                section = ProfileSection.IDENTITY,
            )
        }
        // 건강 목표·신체 정보 수정(REQ-MEMBER-08). 마이 화면의 "목표·신체 정보" 카드에서 들어온다. 같은 프로필 화면의 다른 구역이다(S15P31E101-624)
        screen(route = PROFILE_BODY_ROUTE) { entry ->
            ProfileRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
                onOpenWeightRecords = { navController.navigateFrom(entry, WEIGHT_RECORDS_ROUTE) },
                section = ProfileSection.BODY,
            )
        }
        // 체중 기록(REQ-COACH-10). 마이 화면의 "체중 기록" 줄에서 들어온다(S15P31E101-71·334). 탭 루트가 아니라 탭 바가 숨는다
        screen(route = WEIGHT_RECORDS_ROUTE) { entry ->
            WeightRecordRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
            )
        }
        // 목표 칼로리(REQ-COACH-14·17). 홈 칼로리 카드에서 들어온다(S15P31E101-500). 근거, 다시 계산, 직접 정하기를 Coaching이 맡는다(ADR-0028)
        screen(route = TARGET_CALORIE_ROUTE) { entry ->
            TargetCalorieRoute(
                onBack = { navController.popBackStackFrom(entry) },
                onLoginRequired = { navController.navigateClearingBackStack("login") },
                onOnboardingRequired = { navController.navigateClearingBackStack("onboarding") },
                // 근거 아래 "체중 기록하기"(S15P31E101-604)
                onOpenWeightRecords = { navController.navigateFrom(entry, WEIGHT_RECORDS_ROUTE) },
            )
        }
        // nyamnyam:destinations
    }
}

/** 개발 메뉴 경로. 탭 루트가 아니므로 탭 바가 숨는다([MainTabs]) */
internal const val DEV_MENU_ROUTE = "dev-menu"

/** 체중 기록 화면 경로(S15P31E101-71) */
internal const val WEIGHT_RECORDS_ROUTE = "weight-records"

/** 건강 목표·신체 정보 수정 화면의 경로(S15P31E101-624) */
internal const val PROFILE_BODY_ROUTE = "profile-body"

/** 목표 칼로리 화면 경로(S15P31E101-500) */
internal const val TARGET_CALORIE_ROUTE = "target-calorie"

/** 탈퇴 안내 화면 경로(S15P31E101-286) */
internal const val WITHDRAWAL_ROUTE = "withdrawal"

/** 개발 메뉴. 탭이 아닌 개발용 화면으로 가는 목록을 둔다. 디버그 빌드에서 홈 로고를 길게 눌러 연다(S15P31E101-194). */
@Composable
private fun DevMenu(
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val routes =
        listOf(
            "coaching-home",
            WEIGHT_RECORDS_ROUTE,
            MealPhotoNavigation.ROUTE,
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

/**
 * [route]로 가면서 백스택을 모두 지운다. 시작·로그인·온보딩처럼 다시 돌아오면 안 되는 화면을 넘어갈 때 쓴다.
 * 탭 이동으로 저장해 둔 다른 탭의 백스택도 지워, 로그아웃 뒤 다시 로그인했을 때 이전 회원의 탭 상태가 살아나지 않게 한다.
 */
private fun NavController.navigateClearingBackStack(route: String) {
    navigate(route) {
        popUpTo(graph.id) { inclusive = true }
    }
    // 그래프에 없는 경로로 clearBackStack을 부르면 앱이 종료된다. 탭 루트 이름이 바뀌어 MainTabs와 어긋나도 시작이 막히지 않게 거른다(리뷰 F1)
    MainTabs.routes.filter { tabRoute -> graph.findNode(tabRoute) != null }.forEach { tabRoute -> clearBackStack(tabRoute) }
}

/**
 * [tab]의 탭 루트로 간다. 홈까지 꺼내면서 떠나는 탭의 백스택을 저장하고, 가는 탭의 저장된 백스택을 되살린다.
 * 같은 탭을 다시 누르거나 연타해도 `launchSingleTop`으로 같은 화면이 두 번 쌓이지 않는다.
 * 시작 경로(start)는 로그인 뒤 백스택에 없으므로 그래프 시작 대신 홈 탭까지 꺼낸다.
 */
private fun NavController.navigateToTab(tab: KkugiTab) {
    navigate(MainTabs.routeOf(tab)) {
        popUpTo(MainTabs.HOME_ROUTE) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** [entry]가 맨 위에서 RESUMED일 때만 [route]로 간다. 버튼을 연타해 같은 화면이 두 번 쌓이는 것을 막는다. */
private fun NavController.navigateFrom(
    entry: NavBackStackEntry,
    route: String,
) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) navigate(route)
}

/** [entry]가 맨 위에서 RESUMED일 때만 [route]를 연다. [route]가 이미 백스택에 있으면(같은 인자까지) 새로 쌓지 않고 그 화면까지 꺼낸다 */
private fun NavController.navigateOrPopTo(
    entry: NavBackStackEntry,
    route: String,
) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED && !popBackStack(route, inclusive = false)) navigate(route)
}

/** [entry]가 맨 위에서 RESUMED일 때만 꺼낸다. 전환 중에 뒤로를 연타해 아래 화면까지 꺼내 빈 화면이 되는 것을 막는다. */
private fun NavController.popBackStackFrom(entry: NavBackStackEntry) {
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) popBackStack()
}

/** [entry]가 맨 위에서 RESUMED일 때만 [route]까지 꺼낸다([route]는 남긴다). 수정·삭제 뒤 이미 꺼낸 화면에서 다시 불려도 아래 화면을 더 꺼내지 않는다. */
private fun NavController.popBackStackFrom(
    entry: NavBackStackEntry,
    route: String,
) {
    // 백스택에 [route]가 없으면(다른 경로로 들어온 경우) 한 화면만 꺼낸다
    if (entry.lifecycle.currentState == Lifecycle.State.RESUMED && !popBackStack(route, inclusive = false)) popBackStack()
}

/** 화면 전환 페이드 길이. 내비게이션 기본값(700ms)과 같다 */
private const val NAV_FADE_MILLIS = 700

/** 시작 경로를 떠나는 전환을 정한다 */
internal object StartTransition {
    const val ROUTE = "start"

    fun skips(initialRoute: String?): Boolean = initialRoute == ROUTE

    fun enter(initialRoute: String?): EnterTransition = if (skips(initialRoute)) EnterTransition.None else fadeIn(tween(NAV_FADE_MILLIS))

    fun exit(initialRoute: String?): ExitTransition = if (skips(initialRoute)) ExitTransition.None else fadeOut(tween(NAV_FADE_MILLIS))
}
