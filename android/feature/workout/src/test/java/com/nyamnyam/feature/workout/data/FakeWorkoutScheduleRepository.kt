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

    /** 쓰기 실패를 흉내 낸다. 값이 있으면 사본을 바꾸지 않고 던진다 */
    var writeError: Exception? = null

    /** 값이 있으면 쓰기가 이 값이 완료될 때까지 기다린다. 중복 제출을 시험한다 */
    var writeGate: CompletableDeferred<Unit>? = null
    val writes = mutableListOf<String>()
    private var nextId = 1000L

    override suspend fun createSchedule(
        routineId: Long,
        date: LocalDate,
    ): WorkoutSchedule {
        writes += "create $routineId $date"
        writeGate?.await()
        writeError?.let { throw it }
        return WorkoutSchedule(nextId++, routineId, date, false).also { schedules += it }
    }

    override suspend fun moveSchedule(
        id: Long,
        date: LocalDate,
    ): WorkoutSchedule {
        writes += "move $id $date"
        writeGate?.await()
        writeError?.let { throw it }
        val index = schedules.indexOfFirst { it.id == id }
        return schedules[index].copy(scheduledDate = date).also { schedules[index] = it }
    }

    override suspend fun deleteSchedule(id: Long) {
        writes += "delete $id"
        writeGate?.await()
        writeError?.let { throw it }
        schedules.removeAll { it.id == id }
    }

    /** 값이 있으면 다음 갱신 한 번이 이 값이 완료될 때까지 기다린다. 응답은 요청할 때의 [refreshed]다(낡은 응답을 흉내 낸다) */
    var refreshGate: CompletableDeferred<Unit>? = null

    override suspend fun refreshSchedules() {
        refreshCount++
        val response = refreshed
        refreshGate?.let {
            refreshGate = null
            it.await()
        }
        refreshError?.let { throw it }
        response?.let { schedules = it.toMutableList() }
    }
}
