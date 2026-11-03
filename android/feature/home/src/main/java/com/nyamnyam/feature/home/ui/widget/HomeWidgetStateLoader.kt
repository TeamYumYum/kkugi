package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.workout.TodayWorkout
import com.nyamnyam.core.workout.TodayWorkoutReader
import com.nyamnyam.feature.home.data.HomeRepository
import com.nyamnyam.feature.home.data.HomeWidgetCache
import com.nyamnyam.feature.home.data.model.HomeWidgetSnapshot
import kotlinx.coroutines.CancellationException
import java.time.Clock
import javax.inject.Inject

/**
 * 위젯을 그릴 때마다 상태를 만든다(ADR-0032 결정 1·2). 로그인하고 온보딩을 마친 회원만 서버에서 새 값을 받는다.
 * 받으면 저장하고, 받지 못하면 저장된 값을 쓴다. 상태 고르기는 [HomeWidgetStateResolver]가 한다.
 * 오늘 운동은 이 폰의 운동 사본에서 읽는다(S15P31E101-449 D5). 서버를 부르지 않고 위젯 저장값에도 넣지 않는다.
 *
 * @param clock 오늘 날짜(한국 시간)를 정한다. 테스트가 고정한다
 */
class HomeWidgetStateLoader internal constructor(
    private val currentMember: CurrentMemberProvider,
    private val sessionStore: MemberSessionStore,
    private val repository: HomeRepository,
    private val cache: HomeWidgetCache,
    private val todayWorkout: TodayWorkoutReader,
    private val clock: Clock,
) {
    @Inject
    constructor(
        currentMember: CurrentMemberProvider,
        sessionStore: MemberSessionStore,
        repository: HomeRepository,
        cache: HomeWidgetCache,
        todayWorkout: TodayWorkoutReader,
    ) : this(currentMember, sessionStore, repository, cache, todayWorkout, Clock.systemUTC())

    /**
     * 받은 뒤 세션을 다시 읽는다. 로그아웃 정리기는 토큰을 지우기 전에 불리므로, 그 사이 시작한 갱신이 이전 회원의 값을 받을 수 있다.
     * 받는 동안 회원이 바뀌었거나 로그아웃했으면 받은 값을 저장하지 않고, 읽은 오늘 운동도 버리고 바뀐 세션으로 그린다
     */
    suspend fun load(): HomeWidgetState {
        val session = readSession()
        val memberId = session.memberId
        val ready = memberId != null && session.onboarded
        val fresh = if (ready && memberId != null) fetch(memberId) else null
        val workout = if (ready) readWorkout() else null
        if (fresh != null || workout != null) {
            val after = readSession()
            if (after != session) return HomeWidgetStateResolver.resolve(after, fresh = null, cache = null, now = clock.instant())
            fresh?.let { cache.write(it) }
        }
        val cached = if (fresh == null && memberId != null) cache.read() else null
        return HomeWidgetStateResolver.resolve(session, fresh, cached, clock.instant(), workout)
    }

    /** 오늘 운동을 읽지 못해도 칼로리와 스트릭은 보인다. 운동 칸은 스트릭만 보인다 */
    private suspend fun readWorkout(): TodayWorkout? =
        try {
            todayWorkout.read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

    /** 세션 저장소를 읽지 못하면 로그아웃으로 본다. 이전 회원의 값을 보이는 것보다 안전하다 */
    private suspend fun readSession(): HomeWidgetSession =
        try {
            val memberId = currentMember.currentMemberId()
            HomeWidgetSession(memberId = memberId, onboarded = memberId != null && sessionStore.read().onboarded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HomeWidgetSession(memberId = null, onboarded = false)
        }

    /** 두 조회가 모두 성공해야 새 값으로 본다. 하나라도 실패하면 저장된 값을 쓴다 */
    private suspend fun fetch(memberId: Long): HomeWidgetSnapshot? =
        try {
            val streaks = repository.loadStreaks()
            val calorie = repository.loadTodayCalorie()
            HomeWidgetSnapshot(
                memberId = memberId,
                date = calorie.date,
                goalReady = calorie.goalReady,
                targetKcal = calorie.targetKcal,
                intakeKcal = calorie.intakeKcal,
                dietDays = streaks.dietDays,
                workoutWeeks = streaks.workoutWeeks,
                loadedAt = clock.instant(),
            )
        } catch (e: ApiException) {
            null
        }
}
