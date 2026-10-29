package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import kotlinx.coroutines.CompletableDeferred
import java.time.LocalDate

/** ViewModel 단위 테스트에서 생성자로 넘기는 일정 Repository 대역(Hilt 없이, ADR-06) */
class FakeWorkoutScheduleRepository(
    var schedules: MutableList<WorkoutSchedule> = mutableListOf(),
    var refreshError: Exception? = null,
) : WorkoutScheduleRepository {
    var refreshCount = 0

    /** 값이 있으면 갱신 성공 때 사본을 이 목록으로 바꾼다 */
    var refreshed: List<WorkoutSchedule>? = null

    /** 값이 있으면 [getSchedules]가 이 값이 완료될 때까지 기다린다. 날짜를 바꾼 직후 읽기가 늦는 경우를 시험한다(리뷰 D) */
    var readGate: CompletableDeferred<Unit>? = null
    var readError: Exception? = null

    override suspend fun getSchedules(
        from: LocalDate,
        to: LocalDate,
    ): List<WorkoutSchedule> {
        readGate?.await()
        readError?.let { throw it }
        return schedules.filter { it.scheduledDate in from..to }.sortedWith(compareBy({ it.scheduledDate }, { it.id }))
    }

    override suspend fun getSchedule(id: Long) = schedules.find { it.id == id }

    override suspend fun refreshSchedules() {
        refreshCount++
        refreshError?.let { throw it }
        refreshed?.let { schedules = it.toMutableList() }
    }
}
