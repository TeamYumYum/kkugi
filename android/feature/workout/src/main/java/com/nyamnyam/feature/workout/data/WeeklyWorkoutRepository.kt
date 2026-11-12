package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WorkoutStreak

/**
 * 주간 운동 목표(Coaching)와 운동 스트릭(Growth)의 서버 값(S15P31E101-358). 쓰기와 조회는 온라인에서만 된다.
 * 마지막으로 받은 값은 앱이 떠 있는 동안 회원별로 메모리에만 둔다. Room에 보관하지 않는다(플랜 결정 4).
 */
interface WeeklyWorkoutRepository {
    /** @throws ApiException NETWORK, 401, 403 MEMBER_NOT_ONBOARDED */
    suspend fun getGoal(): WeeklyGoal

    /** 목표를 정하거나 바꾼다. @throws ApiException 400 WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE·INVALID_INPUT, NETWORK, 401, 403 */
    suspend fun setGoal(targetCount: Int): WeeklyGoal

    /** @throws ApiException NETWORK, 401, 403 */
    suspend fun getStreak(): WorkoutStreak

    /** 최근 30일과 겹치는 주의 판정 이력. 보관하지 않는다. @throws ApiException NETWORK, 401, 403 */
    suspend fun getHistory(): WeeklyGoalHistory

    /** 지금 회원에 대해 마지막으로 받은 목표. 받은 적이 없거나 다른 회원의 값이면 null */
    suspend fun lastGoal(): WeeklyGoal?

    /** 지금 회원에 대해 마지막으로 받은 스트릭. 받은 적이 없거나 다른 회원의 값이면 null */
    suspend fun lastStreak(): WorkoutStreak?
}
