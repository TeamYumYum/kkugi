package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineRecommendation
import com.nyamnyam.feature.workout.data.model.WorkoutStyle

/**
 * 폰에 보관한 전체 루틴 사본과 온라인 루틴 쓰기(REQ-WORKOUT-02·09·20, D07·D09·D32·D50).
 * 읽기는 사본만 본다. 쓰기는 서버가 실행하고 성공 응답을 사본에 반영한다. 자동 재시도는 없다(API 규약 7장).
 */
interface RoutineRepository {
    /** 사본의 전체 루틴. 루틴 ID 오름차순. 서버를 부르지 않는다 */
    suspend fun getRoutines(): List<Routine>

    /** 사본의 루틴 하나. 없으면 null이며, 서버가 삭제를 확인한 루틴도 null이다(D50). -98은 이 값으로 시작 구성을 복사한다 */
    suspend fun getRoutine(id: Long): Routine?

    /**
     * 서버의 전체 루틴을 받아 사본을 바꾼다. 전체를 읽은 뒤에만 바꾸고, 실패하면 기존 사본을 그대로 둔다(D32).
     *
     * @throws ApiException 연결 실패(NETWORK), 서버 오류, 읽을 수 없거나 앞뒤가 맞지 않는 응답(UNKNOWN)
     */
    suspend fun refreshRoutines()

    /** 루틴을 만들고 응답을 사본에 넣는다. @throws ApiException 400 WORKOUT_ROUTINE_INVALID·WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE, NETWORK */
    suspend fun createRoutine(draft: RoutineDraft): Routine

    /**
     * 루틴 전체를 바꾸고 응답으로 사본의 그 행을 덮어쓴다.
     * @throws ApiException 위 400과 404 WORKOUT_ROUTINE_NOT_FOUND(사본에서도 지운 뒤 던진다), NETWORK
     */
    suspend fun replaceRoutine(
        id: Long,
        draft: RoutineDraft,
    ): Routine

    /** 루틴을 지우고 사본에서도 지운다. 404면 사본에서 지운 뒤 던진다. @throws ApiException */
    suspend fun deleteRoutine(id: Long)

    /** 추천 묶음을 서버에서 받는다. 저장하지 않는다(REQ-WORKOUT-32). @throws ApiException NETWORK, 서버 오류 */
    suspend fun getRecommendation(
        timesPerWeek: Int,
        style: WorkoutStyle,
    ): RoutineRecommendation

    /**
     * 고른 추천 루틴을 새 루틴으로 저장하고, 응답(이번에 만든 루틴들)을 사본에 넣는다. 실패하면 사본을 그대로 둔다.
     * @throws ApiException 400 WORKOUT_ROUTINE_INVALID·WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE, NETWORK(저장됐는지 알 수 없다)
     */
    suspend fun saveRecommendedRoutines(choices: List<RecommendedRoutineChoice>): List<Routine>
}
