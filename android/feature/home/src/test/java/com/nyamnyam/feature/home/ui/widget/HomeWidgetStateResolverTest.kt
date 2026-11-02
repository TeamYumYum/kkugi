package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.feature.home.data.model.HomeWidgetSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** 위젯 표시 상태 판단(플랜 S15P31E101-448 T1~T9, T15). 오늘은 한국 시간 2026-11-02다 */
class HomeWidgetStateResolverTest {
    private val now = Instant.parse("2026-11-02T09:30:00Z") // 한국 18:30
    private val signedIn = HomeWidgetSession(memberId = MEMBER, onboarded = true)

    /** T1 */
    @Test
    fun signedOut() {
        val state = HomeWidgetStateResolver.resolve(HomeWidgetSession(memberId = null, onboarded = false), null, snapshot(), now)

        assertEquals(HomeWidgetState.SignedOut, state)
    }

    /** T2 */
    @Test
    fun notOnboarded() {
        val state = HomeWidgetStateResolver.resolve(HomeWidgetSession(memberId = MEMBER, onboarded = false), snapshot(), null, now)

        assertEquals(HomeWidgetState.NeedsOnboarding, state)
    }

    /** T3 */
    @Test
    fun freshValues() {
        val state = HomeWidgetStateResolver.resolve(signedIn, snapshot(target = 2000, intake = 1200), cache = null, now = now)

        assertEquals(
            HomeWidgetState.Content(CalorieView.Remaining(kcal = 800, progress = 0.6f), dietDays = 5, workoutWeeks = 2, staleAt = null),
            state,
        )
    }

    /** T4 */
    @Test
    fun goalNotReady() {
        val state = HomeWidgetStateResolver.resolve(signedIn, snapshot(goalReady = false, target = null), null, now)

        assertEquals(HomeWidgetState.Content(CalorieView.Calculating, dietDays = 5, workoutWeeks = 2, staleAt = null), state)
    }

    /** T5 */
    @Test
    fun overGoal() {
        val state = HomeWidgetStateResolver.resolve(signedIn, snapshot(target = 2000, intake = 2300), null, now)

        assertEquals(CalorieView.Over(kcal = 300), (state as HomeWidgetState.Content).calorie)
    }

    /** T6. 받은 시각 03:40Z는 한국 12:40이다 */
    @Test
    fun offlineWithTodayCache() {
        val cache = snapshot(target = 2000, intake = 650, loadedAt = "2026-11-02T03:40:00Z")

        val state = HomeWidgetStateResolver.resolve(signedIn, fresh = null, cache = cache, now = now)

        assertEquals(
            HomeWidgetState.Content(CalorieView.Remaining(kcal = 1350, progress = 0.325f), 5, 2, staleAt = LocalTime.of(12, 40)),
            state,
        )
    }

    /** T7 */
    @Test
    fun offlineWithYesterdayCache() {
        val cache = snapshot(date = "2026-11-01", loadedAt = "2026-11-01T12:30:00Z")

        val state = HomeWidgetStateResolver.resolve(signedIn, fresh = null, cache = cache, now = now)

        assertEquals(HomeWidgetState.Content(CalorieView.Unavailable, 5, 2, staleAt = LocalTime.of(21, 30)), state)
    }

    /** T8 */
    @Test
    fun offlineWithoutCache() {
        assertEquals(HomeWidgetState.NoData, HomeWidgetStateResolver.resolve(signedIn, fresh = null, cache = null, now = now))
    }

    /** T9. UTC로는 아직 11-01이지만 한국은 11-02 00:05다. 한국 11-01의 캐시는 어제 값이다 */
    @Test
    fun koreaMidnight() {
        val justAfterMidnight = Instant.parse("2026-11-01T15:05:00Z")
        val cache = snapshot(date = "2026-11-01", loadedAt = "2026-11-01T12:30:00Z")

        val state = HomeWidgetStateResolver.resolve(signedIn, fresh = null, cache = cache, now = justAfterMidnight)

        assertEquals(CalorieView.Unavailable, (state as HomeWidgetState.Content).calorie)
    }

    /** T15. 정리기가 지우지 못해 다른 회원의 값이 남았으면 쓰지 않는다 */
    @Test
    fun ignoresOtherMembersCache() {
        val state = HomeWidgetStateResolver.resolve(signedIn, fresh = null, cache = snapshot(memberId = OTHER), now = now)

        assertEquals(HomeWidgetState.NoData, state)
    }

    private fun snapshot(
        memberId: Long = MEMBER,
        date: String = "2026-11-02",
        goalReady: Boolean = true,
        target: Int? = 2000,
        intake: Int = 1200,
        loadedAt: String = "2026-11-02T09:30:00Z",
    ) = HomeWidgetSnapshot(
        memberId = memberId,
        date = LocalDate.parse(date),
        goalReady = goalReady,
        targetKcal = target,
        intakeKcal = intake,
        dietDays = 5,
        workoutWeeks = 2,
        loadedAt = Instant.parse(loadedAt),
    )

    private companion object {
        const val MEMBER = 7L
        const val OTHER = 8L
    }
}
