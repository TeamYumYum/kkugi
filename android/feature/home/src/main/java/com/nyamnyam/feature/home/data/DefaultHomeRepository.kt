package com.nyamnyam.feature.home.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.GrowthBadgeResponse
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.core.network.service.MemberNotificationService
import com.nyamnyam.core.network.service.WeeklyReportService
import com.nyamnyam.feature.home.data.model.HomeBadge
import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.HomeNextBadge
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.data.model.TodayCalorie
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/**
 * [HomeRepository] 구현. 성장 조회 API(`GET /api/v1/growth/me`)를 불러 홈이 쓰는 스트릭 값만 [HomeStreaks]로 옮기고,
 * 칼로리 요약 API(`GET /api/v1/daily-summaries/{date}`)를 불러 [TodayCalorie]로 옮긴다(S15P31E101-208).
 * 같은 응답을 성장 탭(`DefaultGrowthRepository`)도 따로 매핑한다. 계약이 바뀌면 두 곳을 함께 고친다(ADR-0028 결과).
 * feature 모듈은 Room을 쓰지 않으며, 마지막 값은 ViewModel 메모리에만 둔다(ADR-0023, 플랜 S15P31E101-194 D5).
 *
 * 실패는 모두 `ApiException`으로 던진다. 연결 실패는 `apiCall`이 `ApiException.NETWORK`로 바꾼다.
 *
 * @param weeklyReportService 지난주 리포트 링크의 주 시작일을 읽는다. null이면 링크를 두지 않는다(테스트용)
 * @param notificationService 종 아이콘의 안 읽은 알림 수를 읽는다. null이면 0이다(테스트용, S15P31E101-615)
 * @param clock 받은 시각([HomeStreaks.loadedAt], [TodayCalorie.loadedAt])과 칼로리 요약의 한국 시간 오늘을 정한다. 테스트가 고정한다
 */
class DefaultHomeRepository internal constructor(
    private val service: GrowthService,
    private val coachingService: CoachingService,
    private val clock: Clock,
    private val weeklyReportService: WeeklyReportService? = null,
    private val notificationService: MemberNotificationService? = null,
) : HomeRepository {
    @Inject
    constructor(
        service: GrowthService,
        coachingService: CoachingService,
        weeklyReportService: WeeklyReportService,
        notificationService: MemberNotificationService,
    ) : this(service, coachingService, Clock.systemUTC(), weeklyReportService, notificationService)

    override suspend fun loadLastMeal(): HomeLastMeal {
        val today = LocalDate.now(clock.withZone(KOREA))
        val response = apiCall({ coachingService.getLastMealRecommendation(today.toString()) }) { it.data }
        return HomeLastMeal(
            status = LastMealStatus.valueOf(response.status.value),
            hidden = response.hidden,
            food =
                response.food?.let { food ->
                    HomeLastMealFood(
                        id = food.foodId,
                        name = food.foodName,
                        grams = food.grams,
                        nutrition =
                            HomeMealNutrition(
                                food.nutrition.kcal,
                                food.nutrition.carbohydrateG,
                                food.nutrition.proteinG,
                                food.nutrition.fatG,
                            ),
                        nutritionPer100g =
                            HomeMealNutrition(
                                food.nutritionPer100g.kcal,
                                food.nutritionPer100g.carbohydrateG,
                                food.nutritionPer100g.proteinG,
                                food.nutritionPer100g.fatG,
                            ),
                    )
                },
            reason = response.reason,
        )
    }

    override suspend fun loadDietWeek(): HomeDietWeek {
        val response = apiCall({ service.me() }) { it.data }
        return HomeDietWeek(
            today = LocalDate.parse(response.today),
            judgments = response.diet.thisWeek.associate { LocalDate.parse(it.date) to it.achieved },
            loadedAt = clock.instant(),
        )
    }

    override suspend fun loadWorkoutWeek(): HomeWorkoutWeek? {
        val response = apiCall({ coachingService.getWeeklyWorkoutGoal() }) { it.data }
        if (!response.configured) return null
        val week = response.thisWeek ?: return null
        val progress = response.progress ?: return null
        return HomeWorkoutWeek(
            weekStart = LocalDate.parse(week.weekStartDate),
            countedCount = progress.countedCount,
            targetCount = week.targetCount,
            loadedAt = clock.instant(),
        )
    }

    override suspend fun loadStreaks(): HomeStreaks {
        val response = apiCall({ service.me() }) { it.data }
        return HomeStreaks(
            started = response.started,
            dietDays = response.diet.currentDays,
            workoutWeeks = response.workout.currentWeeks,
            loadedAt = clock.instant(),
            earnedBadgeCount = response.badges.count { it.earnedAt != null },
            recentBadge =
                response.badges
                    .mapNotNull { badge -> badge.earnedAt?.let { HomeBadge(badge.name, OffsetDateTime.parse(it).toInstant()) } }
                    .maxByOrNull { it.earnedAt },
            nextDietBadge = nextDietBadge(response.badges, response.diet.currentDays),
        )
    }

    /**
     * 받지 않은 식단 스트릭 뱃지 가운데 문턱이 가장 낮은 것(S15P31E101-602 D2~D4). 서버 정렬에 기대지 않고 문턱으로 고른다.
     * 서버는 최장 스트릭이 문턱에 닿으면 주고 최장은 현재 스트릭이 문턱까지 올라야 늘므로, 문턱에서 현재 일수를 뺀 값이 남은 날이다.
     * 0 이하이면 지급을 기다리는 중이라 남은 날을 두지 않는다.
     */
    private fun nextDietBadge(
        badges: List<GrowthBadgeResponse>,
        currentDays: Int,
    ): HomeNextBadge? =
        badges
            .filter { it.category == DIET && it.conditionKind == STREAK_DAYS && it.earnedAt == null }
            .minByOrNull { it.threshold }
            ?.let { badge -> HomeNextBadge(badge.name, (badge.threshold - currentDays).takeIf { it > 0 }) }

    /** 리포트가 아직 없으면(404 NOT_FOUND) null이다. 코칭 모듈의 리포트 카드와 같은 기준이다 */
    override suspend fun loadLatestReportWeek(): LocalDate? {
        val reports = weeklyReportService ?: return null
        return try {
            LocalDate.parse(apiCall({ reports.getLatestWeeklyReport() }) { it.data }.weekStartDate)
        } catch (e: ApiException) {
            if (e.code == REPORT_NOT_FOUND) null else throw e
        }
    }

    /**
     * 날짜는 불러올 때마다 한국 시간 오늘로 정한다(REQ-NF-06). 자정을 넘겨 다시 불러오면 새 날짜를 읽는다.
     * 남은 칼로리는 서버 값을 따로 반올림하지 않고 반올림한 목표에서 섭취를 뺀다. 화면의 목표·섭취·남은 칼로리가 1kcal도 어긋나지 않게 한다(리뷰 F2)
     */
    override suspend fun loadTodayCalorie(): TodayCalorie {
        val today = LocalDate.now(clock.withZone(KOREA))
        val response = apiCall({ coachingService.dailySummary(today.toString()) }) { it.data }
        val target = response.targetKcal?.toKcal()
        return TodayCalorie(
            date = LocalDate.parse(response.date),
            goalReady = response.goalReady,
            targetKcal = target,
            intakeKcal = response.intakeKcal,
            remainingKcal = if (target != null && response.remainingKcal != null) target - response.intakeKcal else null,
            loadedAt = clock.instant(),
        )
    }

    override suspend fun loadUnreadNotificationCount(): Long {
        val notifications = notificationService ?: return 0
        return apiCall({ notifications.getUnreadCount() }) { it.data }.unreadCount
    }

    override suspend fun loadRecalcPending(): Boolean = apiCall({ coachingService.getCoachingPlan() }) { it.data }.recalcPending

    private companion object {
        val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

        const val REPORT_NOT_FOUND = "NOT_FOUND"

        /** 식단 스트릭 뱃지의 분류와 조건 종류. 서버 계약 `GrowthBadgeResponse`의 현재 값이다 */
        const val DIET = "DIET"
        const val STREAK_DAYS = "STREAK_DAYS"

        /** 소수 첫째 자리까지 오는 kcal를 반올림해 정수로 보인다(D6) */
        fun BigDecimal.toKcal(): Int = setScale(0, RoundingMode.HALF_UP).intValueExact()
    }
}
