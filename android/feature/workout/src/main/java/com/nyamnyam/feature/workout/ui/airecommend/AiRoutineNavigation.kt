package com.nyamnyam.feature.workout.ui.airecommend

import com.nyamnyam.feature.workout.data.model.HealthGoal

/** AI 추천 설문 경로(REQ-WORKOUT-01, S15P31E101-575 결정 7). 규칙 추천 화면의 주 횟수와 건강 목표를 처음 값으로 받는다. :app이 등록한다 */
object AiRoutineSurveyNavigation {
    const val ARG_TIMES_PER_WEEK = "timesPerWeek"
    const val ARG_HEALTH_GOAL = "healthGoal"
    const val ROUTE = "ai-routine-survey?$ARG_TIMES_PER_WEEK={$ARG_TIMES_PER_WEEK}&$ARG_HEALTH_GOAL={$ARG_HEALTH_GOAL}"

    fun routeFor(
        timesPerWeek: Int,
        healthGoal: HealthGoal?,
    ) = "ai-routine-survey?$ARG_TIMES_PER_WEEK=$timesPerWeek" + (healthGoal?.let { "&$ARG_HEALTH_GOAL=${it.name}" } ?: "")
}

/** AI 추천 결과 경로(결정 9). 다시 보기 API로 그린다 */
object AiRoutineResultNavigation {
    const val ARG_RECOMMENDATION_ID = "recommendationId"
    const val ROUTE = "ai-routine-result/{$ARG_RECOMMENDATION_ID}"

    fun routeFor(recommendationId: Long) = "ai-routine-result/$recommendationId"
}
