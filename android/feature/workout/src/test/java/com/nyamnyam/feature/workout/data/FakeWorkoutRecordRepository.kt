package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import java.time.YearMonth

/** ViewModel 단위 테스트에서 생성자로 넘기는 기록 조회 Repository 대역(ADR-06). 읽은 달과 상세 인자를 기록한다 */
class FakeWorkoutRecordRepository(
    var records: (YearMonth) -> WorkoutRecordList = { WorkoutRecordList(emptyList(), ServerRecordStatus.LOADED) },
    var detail: WorkoutRecordDetail = WorkoutRecordDetail.NotFound,
) : WorkoutRecordRepository {
    val months = mutableListOf<YearMonth>()
    val detailCalls = mutableListOf<Pair<String, Long?>>()

    override suspend fun getRecords(month: YearMonth): WorkoutRecordList {
        months += month
        return records(month)
    }

    override suspend fun getRecord(
        clientId: String,
        serverId: Long?,
    ): WorkoutRecordDetail {
        detailCalls += clientId to serverId
        return detail
    }
}
