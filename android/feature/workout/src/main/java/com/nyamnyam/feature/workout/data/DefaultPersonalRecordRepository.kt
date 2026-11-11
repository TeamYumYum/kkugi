package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.PersonalRecordListResponse
import com.nyamnyam.core.network.service.WorkoutService
import javax.inject.Inject

class DefaultPersonalRecordRepository
    @Inject
    constructor(
        private val service: WorkoutService,
    ) : PersonalRecordRepository {
        override suspend fun getRecords(exerciseId: Long): PersonalRecordListResponse =
            apiCall({ service.getPersonalRecords(exerciseId) }) { it.data }
    }
