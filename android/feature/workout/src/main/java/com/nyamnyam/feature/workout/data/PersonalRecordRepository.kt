package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.generated.model.PersonalRecordListResponse

/** 누른 종목 하나의 현재 기록을 읽는다. 기기에 따로 보관하지 않는다. */
fun interface PersonalRecordRepository {
    suspend fun getRecords(exerciseId: Long): PersonalRecordListResponse
}
