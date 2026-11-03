package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.workout.TodayWorkout
import com.nyamnyam.feature.home.data.model.HomeWidgetSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 위젯을 그릴 때의 회원 상태. 로그인한 회원 ID와 온보딩 여부만 담는다.
 *
 * @property memberId 로그인한 회원 ID. 로그아웃이면 null이다
 * @property onboarded 온보딩을 마쳤는지
 */
data class HomeWidgetSession(
    val memberId: Long?,
    val onboarded: Boolean,
)

/** 위젯이 그릴 상태(REQ-HOME-07, 플랜 S15P31E101-448 D7). Glance 화면은 이 값을 그리기만 한다 */
sealed interface HomeWidgetState {
    /** 로그인하지 않았다. 숫자 대신 로그인 안내를 보인다 */
    data object SignedOut : HomeWidgetState

    /** 온보딩을 마치지 않았다 */
    data object NeedsOnboarding : HomeWidgetState

    /** 새 값도 저장된 값도 없다(연결 없음) */
    data object NoData : HomeWidgetState

    /**
     * 보일 값이 있다.
     *
     * @property staleAt 저장된 값을 보이면 그 값을 받은 한국 시간. 새 값이면 null이다
     * @property workout 오늘 운동(S15P31E101-449 D5). 이 폰의 사본에서 읽으므로 기준 시각과 관계없다. 읽지 못하면 null이고 운동 칸은 스트릭만 보인다
     */
    data class Content(
        val calorie: CalorieView,
        val dietDays: Int,
        val workoutWeeks: Int,
        val staleAt: LocalTime?,
        val workout: TodayWorkout? = null,
    ) : HomeWidgetState
}

/** 위젯의 칼로리 칸 */
sealed interface CalorieView {
    /**
     * 목표 안에서 먹었다.
     *
     * @property progress 목표 대비 섭취 비율(0~1). 막대에 쓴다
     */
    data class Remaining(
        val kcal: Int,
        val progress: Float,
    ) : CalorieView

    /** 목표보다 [kcal]만큼 더 먹었다. 앱 홈처럼 음수 대신 넘은 값을 보인다(D9) */
    data class Over(
        val kcal: Int,
    ) : CalorieView

    /** 목표가 아직 준비되지 않았다(D9) */
    data object Calculating : CalorieView

    /** 저장된 값이 오늘 것이 아니라 보이지 않는다(D8) */
    data object Unavailable : CalorieView
}

/**
 * 위젯이 그릴 상태를 고른다(D7·D8·D9). 순수 함수라 단위 테스트한다.
 * 새 값이 있으면 새 값을, 없으면 같은 회원의 저장된 값을 기준 시각과 함께 쓴다. 저장된 값의 날짜가 한국 시간 오늘이 아니면 칼로리를 감춘다.
 */
object HomeWidgetStateResolver {
    private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

    fun resolve(
        session: HomeWidgetSession,
        fresh: HomeWidgetSnapshot?,
        cache: HomeWidgetSnapshot?,
        now: Instant,
        workout: TodayWorkout? = null,
    ): HomeWidgetState {
        val memberId = session.memberId ?: return HomeWidgetState.SignedOut
        if (!session.onboarded) return HomeWidgetState.NeedsOnboarding
        if (fresh != null && fresh.memberId == memberId) return content(fresh, staleAt = null, today = today(now), workout = workout)
        if (cache != null && cache.memberId == memberId) {
            return content(cache, staleAt = cache.loadedAt.atZone(KOREA).toLocalTime(), today = today(now), workout = workout)
        }
        return HomeWidgetState.NoData
    }

    private fun today(now: Instant): LocalDate = now.atZone(KOREA).toLocalDate()

    private fun content(
        snapshot: HomeWidgetSnapshot,
        staleAt: LocalTime?,
        today: LocalDate,
        workout: TodayWorkout?,
    ): HomeWidgetState.Content =
        HomeWidgetState.Content(
            calorie = if (snapshot.date == today) calorieOf(snapshot) else CalorieView.Unavailable,
            dietDays = snapshot.dietDays,
            workoutWeeks = snapshot.workoutWeeks,
            staleAt = staleAt,
            workout = workout,
        )

    private fun calorieOf(snapshot: HomeWidgetSnapshot): CalorieView {
        val target = snapshot.targetKcal
        if (!snapshot.goalReady || target == null || target <= 0) return CalorieView.Calculating
        val intake = snapshot.intakeKcal
        if (intake > target) return CalorieView.Over(intake - target)
        return CalorieView.Remaining(kcal = target - intake, progress = intake.toFloat() / target)
    }
}
