package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalPutRequest
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalResponse
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalWeek
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.GrowthService
import com.nyamnyam.feature.workout.data.model.GoalHistoryWeek
import com.nyamnyam.feature.workout.data.model.GoalProgress
import com.nyamnyam.feature.workout.data.model.GoalWeek
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * [WeeklyWorkoutRepository] 구현. `:feature:growth`에 의존하지 않고 `:core`의 [GrowthService]를 직접 부른다(ADR-0005).
 * 앱 전체에 하나(Singleton)여야 목록·완료 화면이 마지막 값을 나눠 쓴다. 값은 받은 회원 ID와 함께 두어 계정이 바뀌면 보이지 않는다.
 *
 * 요청을 시작할 때의 회원과 응답을 받은 때의 회원이 다르면 응답을 버리고 실패로 알린다(리뷰 F1).
 * 목표 조회 중에 저장이 끝났으면 늦게 온 조회 응답 대신 저장 결과를 돌려준다(리뷰 F3).
 */
class DefaultWeeklyWorkoutRepository(
    private val coaching: CoachingService,
    private val growth: GrowthService,
    private val clock: Clock,
    private val currentMember: CurrentMemberIdProvider,
) : WeeklyWorkoutRepository {
    /** 스트릭을 받은 시각은 기기 시계로 적는다. 테스트는 고정 시계를 넣는다(S15P31E101-668) */
    @Inject
    constructor(
        coaching: CoachingService,
        growth: GrowthService,
        currentMember: CurrentMemberIdProvider,
    ) : this(coaching, growth, Clock.systemUTC(), currentMember)

    @Volatile private var goal: Pair<Long, WeeklyGoal>? = null

    @Volatile private var streak: Pair<Long, WorkoutStreak>? = null

    /** 목표 저장이 끝날 때마다 올린다. 조회는 시작 때 읽은 값과 다르면 응답이 낡은 것으로 본다 */
    private val goalWrites = AtomicInteger()

    override suspend fun getGoal(): WeeklyGoal {
        val generation = goalWrites.get()
        val (memberId, value) = forMember { apiCall({ coaching.getWeeklyWorkoutGoal() }) { it.data }.toGoal() }
        if (goalWrites.get() != generation) return lastGoal() ?: value
        goal = memberId to value
        return value
    }

    override suspend fun setGoal(targetCount: Int): WeeklyGoal {
        val (memberId, value) =
            forMember { apiCall({ coaching.putWeeklyWorkoutGoal(WeeklyWorkoutGoalPutRequest(targetCount)) }) { it.data }.toGoal() }
        goal = memberId to value
        goalWrites.incrementAndGet()
        return value
    }

    override suspend fun getStreak(): WorkoutStreak {
        val (memberId, value) =
            forMember {
                val workout = apiCall({ growth.me() }) { it.data }.workout
                WorkoutStreak(workout.currentWeeks, workout.lastWeekStartDate?.let(LocalDate::parse), clock.instant())
            }
        streak = memberId to value
        return value
    }

    override suspend fun getHistory(): WeeklyGoalHistory =
        forMember { apiCall({ coaching.getWeeklyWorkoutHistory() }) { it.data } }.second.let { response ->
            WeeklyGoalHistory(
                to = LocalDate.parse(response.to),
                weeks = response.weeks.map { GoalHistoryWeek(LocalDate.parse(it.weekStartDate), it.achieved, it.targetCount) },
            )
        }

    override suspend fun lastGoal(): WeeklyGoal? = goal.ofCurrentMember()

    override suspend fun lastStreak(): WorkoutStreak? = streak.ofCurrentMember()

    /** 요청 전후의 회원이 같을 때만 응답을 그 회원의 값으로 돌려준다. 로그인 회원이 없으면 부르지 않는다 */
    private suspend fun <T> forMember(request: suspend () -> T): Pair<Long, T> {
        val memberId = currentMember.currentMemberId() ?: throw memberChanged()
        val value = request()
        if (currentMember.currentMemberId() != memberId) throw memberChanged()
        return memberId to value
    }

    private fun memberChanged() = ApiException(status = null, code = ApiException.UNKNOWN, message = "요청 중 로그인 회원이 바뀌었다")

    private suspend fun <T> Pair<Long, T>?.ofCurrentMember(): T? {
        val (memberId, value) = this ?: return null
        return value.takeIf { memberId == currentMember.currentMemberId() }
    }
}

private fun WeeklyWorkoutGoalResponse.toGoal() =
    WeeklyGoal(
        configured = configured,
        thisWeek = thisWeek?.toWeek(),
        nextWeek = nextWeek?.toWeek(),
        progress = progress?.let { GoalProgress(it.countedCount, it.achieved) },
    )

private fun WeeklyWorkoutGoalWeek.toWeek() = GoalWeek(LocalDate.parse(weekStartDate), targetCount, firstWeek)
