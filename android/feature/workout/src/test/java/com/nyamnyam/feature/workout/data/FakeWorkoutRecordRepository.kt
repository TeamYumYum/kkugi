package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import com.nyamnyam.feature.workout.data.model.WorkoutRecordPage
import java.time.LocalDate

/** ViewModel 단위 테스트에서 생성자로 넘기는 기록 조회 Repository 대역(ADR-06). 읽은 기간과 상세 인자를 기록한다 */
class FakeWorkoutRecordRepository(
    var records: (LocalDate, LocalDate) -> WorkoutRecordList = { _, _ -> WorkoutRecordList(emptyList(), ServerRecordStatus.LOADED) },
    var detail: WorkoutRecordDetail = WorkoutRecordDetail.NotFound,
    /** [getRecordPage]가 함께 돌려줄 세션 ID별 예정일. 일정에서 시작한 기록이다 */
    var scheduledDates: Map<String, LocalDate> = emptyMap(),
) : WorkoutRecordRepository {
    val ranges = mutableListOf<Pair<LocalDate, LocalDate>>()
    val detailCalls = mutableListOf<Pair<String, Long?>>()

    override suspend fun getRecords(
        from: LocalDate,
        to: LocalDate,
    ): WorkoutRecordList {
        ranges += from to to
        return records(from, to)
    }

    override suspend fun getRecordPage(
        from: LocalDate,
        to: LocalDate,
    ): WorkoutRecordPage = WorkoutRecordPage(getRecords(from, to), scheduledDates)

    override suspend fun getRecord(
        clientId: String,
        serverId: Long?,
    ): WorkoutRecordDetail {
        detailCalls += clientId to serverId
        return detail
    }
}
