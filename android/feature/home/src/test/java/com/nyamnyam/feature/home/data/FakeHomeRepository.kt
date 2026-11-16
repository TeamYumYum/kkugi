package com.nyamnyam.feature.home.data

import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.TodayCalorie
import kotlinx.coroutines.CompletableDeferred
import java.time.Instant
import java.time.LocalDate

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property streaks [loadStreaks]가 돌려줄 값
 * @property calorie [loadTodayCalorie]가 돌려줄 값
 * @property error null이 아니면 두 조회가 모두 이 예외를 던진다
 * @property streakError null이 아니면 [loadStreaks]만 이 예외를 던진다
 * @property calorieError null이 아니면 [loadTodayCalorie]만 이 예외를 던진다
 * @property gate null이 아니면 두 조회가 이 값이 완료될 때까지 기다린다. 불러오는 중 상태를 확인할 때 쓴다
 * @property refreshResult [refreshLastMeal]이 돌려줄 값. [refreshError]가 있으면 그 예외를 던진다
 * @property polls 날짜를 받는 [loadLastMeal]이 차례로 돌려줄 값(추천 또는 던질 예외). 비면 [lastMeal]을 돌려준다
 */
class FakeHomeRepository(
    var streaks: HomeStreaks = streaksAt(dietDays = 7, workoutWeeks = 2, loadedAt = "2026-10-21T03:05:00Z"),
    var calorie: TodayCalorie = calorieOf(intakeKcal = 1280),
    var error: Exception? = null,
    var streakError: Exception? = null,
    var calorieError: Exception? = null,
    var gate: CompletableDeferred<Unit>? = null,
    var lastMeal: com.nyamnyam.feature.home.data.model.HomeLastMeal? = null,
    var lastMealError: Exception? = null,
    /** null이 아니면 날짜 없는 [loadLastMeal](홈 조회)이 이 값이 완료될 때까지 기다린다 */
    var lastMealGate: CompletableDeferred<Unit>? = null,
    var recalcPending: Boolean? = false,
    var recalcPendingError: Exception? = null,
    var reportWeek: java.time.LocalDate? = null,
    var reportWeekError: Exception? = null,
    var unreadCount: Long = 0,
    var unreadError: Exception? = null,
    var refreshResult: com.nyamnyam.feature.home.data.model.HomeLastMeal? = null,
    var refreshError: Exception? = null,
    val polls: ArrayDeque<Any> = ArrayDeque(),
    var refreshGate: CompletableDeferred<Unit>? = null,
    var pollGate: CompletableDeferred<Unit>? = null,
) : HomeRepository {
    /** [refreshLastMeal]에 넘어온 날짜 */
    val refreshDates = mutableListOf<LocalDate>()

    /** 날짜를 받는 [loadLastMeal]에 넘어온 날짜 */
    val pollDates = mutableListOf<LocalDate>()

    override suspend fun loadLastMeal(date: LocalDate): com.nyamnyam.feature.home.data.model.HomeLastMeal? {
        pollDates += date
        val next = polls.removeFirstOrNull() ?: lastMeal
        pollGate?.await()
        if (next == null) return null
        if (next is Exception) throw next
        return next as com.nyamnyam.feature.home.data.model.HomeLastMeal
    }

    override suspend fun refreshLastMeal(date: LocalDate): com.nyamnyam.feature.home.data.model.HomeLastMeal {
        refreshDates += date
        val result = refreshResult
        refreshGate?.await()
        refreshError?.let { throw it }
        return requireNotNull(result) { "refreshResult를 정하지 않았다" }
    }

    /** [loadStreaks]가 불린 횟수 */
    var calls: Int = 0
        private set

    /** [loadTodayCalorie]가 불린 횟수 */
    var calorieCalls: Int = 0
        private set

    var lastMealCalls = 0
        private set

    override suspend fun loadLastMeal(): com.nyamnyam.feature.home.data.model.HomeLastMeal? {
        lastMealCalls++
        lastMealError?.let { throw it }
        lastMealGate?.await()
        return lastMeal
    }

    override suspend fun loadRecalcPending(): Boolean? {
        recalcPendingError?.let { throw it }
        return recalcPending
    }

    override suspend fun loadLatestReportWeek(): java.time.LocalDate? {
        reportWeekError?.let { throw it }
        return reportWeek
    }

    override suspend fun loadUnreadNotificationCount(): Long {
        unreadError?.let { throw it }
        return unreadCount
    }

    override suspend fun loadStreaks(): HomeStreaks {
        calls++
        gate?.await()
        (streakError ?: error)?.let { throw it }
        return streaks
    }

    override suspend fun loadTodayCalorie(): TodayCalorie {
        calorieCalls++
        gate?.await()
        (calorieError ?: error)?.let { throw it }
        return calorie
    }

    companion object {
        fun streaksAt(
            dietDays: Int,
            workoutWeeks: Int,
            loadedAt: String,
        ): HomeStreaks = HomeStreaks(started = true, dietDays = dietDays, workoutWeeks = workoutWeeks, loadedAt = Instant.parse(loadedAt))

        /** 목표 2,100kcal인 날의 칼로리. 남은 칼로리는 목표 − 섭취다 */
        fun calorieOf(
            intakeKcal: Int,
            date: String = "2026-10-21",
            loadedAt: String = "2026-10-21T03:05:00Z",
        ): TodayCalorie =
            TodayCalorie(
                date = LocalDate.parse(date),
                goalReady = true,
                targetKcal = 2100,
                intakeKcal = intakeKcal,
                remainingKcal = 2100 - intakeKcal,
                loadedAt = Instant.parse(loadedAt),
            )
    }
}
