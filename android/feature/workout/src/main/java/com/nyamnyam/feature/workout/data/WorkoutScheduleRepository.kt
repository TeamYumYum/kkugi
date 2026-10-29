package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import java.time.LocalDate

/**
 * 폰에 보관한 일정 사본(REQ-WORKOUT-03·09·20, D07·D32). 읽기는 사본만 본다. 일정 쓰기(예약·이동·삭제)는 이 작업 범위 밖이다.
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
}
