package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import java.time.LocalDate

/**
 * 폰에 보관한 일정 사본과 온라인 일정 쓰기(REQ-WORKOUT-03·09·20, D07·D32·D49). 읽기는 사본만 본다.
 * 쓰기는 서버가 실행하고 성공 응답만 사본에 반영한다. 실패하면 사본을 그대로 둔다. 자동 재시도는 없다(API 규약 7장, 플랜 S15P31E101-332 결정 1·2)
 */
interface WorkoutScheduleRepository {
    /** 양 끝을 포함한 기간의 사본 일정. 예정일·일정 ID 오름차순. 서버를 부르지 않는다 */
    suspend fun getSchedules(
        from: LocalDate,
        to: LocalDate,
    ): List<WorkoutSchedule>

    /** 사본의 일정 하나. 없으면 null */
    suspend fun getSchedule(id: Long): WorkoutSchedule?

    /**
     * 받는 기간(`scheduleWindow`)의 서버 일정을 받아 사본을 바꾼다. 전체를 읽은 뒤에만 바꾸고, 실패하면 기존 사본을 그대로 둔다(D32).
     *
     * @throws ApiException 연결 실패(NETWORK), 서버 오류, 읽을 수 없거나 앞뒤가 맞지 않는 응답(UNKNOWN)
     */
    suspend fun refreshSchedules()

    /** 루틴을 [date]에 예약하고 응답을 사본에 넣는다. @throws ApiException 400 WORKOUT_SCHEDULE_INVALID, 404 WORKOUT_ROUTINE_NOT_FOUND, NETWORK */
    suspend fun createSchedule(
        routineId: Long,
        date: LocalDate,
    ): WorkoutSchedule

    /**
     * 일정을 [date]로 옮기고 응답으로 사본의 그 행을 덮어쓴다.
     * @throws ApiException 400 WORKOUT_SCHEDULE_INVALID, 404 WORKOUT_SCHEDULE_NOT_FOUND(사본에서도 지운 뒤 던진다), 409 WORKOUT_SCHEDULE_ALREADY_COMPLETED, NETWORK
     */
    suspend fun moveSchedule(
        id: Long,
        date: LocalDate,
    ): WorkoutSchedule

    /** 일정을 지우고 사본에서도 지운다. 404면 사본에서 지운 뒤 던진다. @throws ApiException 404, 409 WORKOUT_SCHEDULE_ALREADY_COMPLETED, NETWORK */
    suspend fun deleteSchedule(id: Long)
}
