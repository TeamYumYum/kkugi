package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.model.AiRecommendOutcome
import com.nyamnyam.feature.workout.data.model.AiRecommendation
import com.nyamnyam.feature.workout.data.model.AiRoutineSurvey
import com.nyamnyam.feature.workout.data.model.AiRoutineUsage
import com.nyamnyam.feature.workout.data.model.AiSurveyDraft
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice

/** AI 루틴 추천(REQ-WORKOUT-01, D54, 플랜 S15P31E101-575). 추천 받기는 자동 재시도하지 않는다(API 규약 7장) */
interface AiRoutineRecommendationRepository {
    /**
     * 응답을 기다리는 요청이 있으면 보내기 전에 알던 추천 ID 집합, 없으면 null(리뷰 F1).
     * 화면을 나가도 남도록 앱이 켜져 있는 동안 들고 있다. 프로세스 종료는 설문 ViewModel이 SavedStateHandle로 덮는다
     */
    var pendingKnownIds: Set<Long>?

    /**
     * 설문 입력 초안(S15P31E101-735). 설문을 나갔다 다시 열어도, 추천을 받은 뒤에도 남는다.
     * 앱이 켜져 있는 동안만 들고 있고, 로그아웃·탈퇴 때 [AiSurveyDraftCleaner]가 지운다
     */
    var surveyDraft: AiSurveyDraft?

    /** 이번 주 남은 횟수, 초기화 시각, 받은 추천 ID. @throws ApiException */
    suspend fun getUsage(): AiRoutineUsage

    /**
     * 최근 체중을 넣어 설문을 보낸다. 실패·시간 초과·409면 사용 현황을 한 번 보고,
     * [knownIds]에 없는 추천이 있으면 그 추천을 성공으로 돌려준다(결정 4·5, 리뷰 F2). 예외를 던지지 않는다
     */
    suspend fun recommend(
        survey: AiRoutineSurvey,
        knownIds: Set<Long>,
    ): AiRecommendOutcome

    /** 사용 현황에서 [knownIds]에 없는 가장 최근 추천을 찾는다. 없으면 null. @throws ApiException 사용 현황을 읽지 못함 */
    suspend fun findNewRecommendation(knownIds: Set<Long>): AiRecommendOutcome.Success?

    /** 다시 보기. 이 앱이 방금 받은 추천이면 받기 응답의 설명 문장을 붙인다. @throws ApiException 404 등 */
    suspend fun getRecommendation(id: Long): AiRecommendation

    /**
     * 고른 루틴을 저장하고 루틴 사본을 서버에서 다시 받는다.
     *
     * @return 사본까지 새로 받았으면 true. 저장은 됐지만 사본을 받지 못했으면 false
     * @throws ApiException 400 WORKOUT_ROUTINE_INVALID·WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE, 404, NETWORK(저장됐는지 알 수 없다)
     */
    suspend fun saveRoutines(
        id: Long,
        choices: List<RecommendedRoutineChoice>,
    ): Boolean
}
