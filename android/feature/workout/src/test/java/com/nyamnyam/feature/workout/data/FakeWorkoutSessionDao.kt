package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutSessionDao
import com.nyamnyam.core.database.WorkoutSessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** 메모리 맵으로 동작하는 운동 세션 DAO 대역. SQL 조건은 :core의 WorkoutSessionDaoTest가 실제 Room으로 검사한다 */
class FakeWorkoutSessionDao : WorkoutSessionDao {
    val rows: MutableMap<String, WorkoutSessionEntity> = linkedMapOf()

    private fun find(
        memberId: Long,
        clientId: String,
        state: String? = null,
    ) = rows[clientId]?.takeIf { it.memberId == memberId && (state == null || it.state == state) }

    override suspend fun getInProgress(memberId: Long) = rows.values.firstOrNull { it.memberId == memberId && it.state == IN_PROGRESS }

    override suspend fun get(
        memberId: Long,
        clientId: String,
    ) = find(memberId, clientId)

    /** 구독 시점의 행 하나만 낸다. 변경 뒤 다시 내는 것은 Room의 동작이라 :core 쪽에서 본다 */
    override fun observe(
        memberId: Long,
        clientId: String,
    ): Flow<WorkoutSessionEntity?> = flowOf(find(memberId, clientId))

    override suspend fun insert(session: WorkoutSessionEntity) {
        check(session.clientId !in rows)
        rows[session.clientId] = session
    }

    override suspend fun updateProgress(
        memberId: Long,
        clientId: String,
        performedExercises: String,
        currentExerciseOrder: Int?,
        currentSetNo: Int?,
        restEndsAtEpochMillis: Long?,
        restExerciseOrder: Int?,
        restSetNo: Int?,
    ): Int {
        val row = find(memberId, clientId, IN_PROGRESS) ?: return 0
        rows[clientId] =
            row.copy(
                performedExercises = performedExercises,
                currentExerciseOrder = currentExerciseOrder,
                currentSetNo = currentSetNo,
                restEndsAtEpochMillis = restEndsAtEpochMillis,
                restExerciseOrder = restExerciseOrder,
                restSetNo = restSetNo,
            )
        return 1
    }

    override suspend fun finish(
        memberId: Long,
        clientId: String,
        endedAt: String,
    ): Int {
        val row = find(memberId, clientId, IN_PROGRESS) ?: return 0
        rows[clientId] =
            row.copy(
                state = "PENDING_UPLOAD",
                endedAt = endedAt,
                restEndsAtEpochMillis = null,
                restExerciseOrder = null,
                restSetNo = null,
            )
        return 1
    }

    override suspend fun getUnsent(memberId: Long) =
        rows.values
            .filter { it.memberId == memberId && it.state in setOf("PENDING_UPLOAD", "UPLOADING", "NEEDS_ATTENTION") }
            .sortedBy { it.startedAt }

    override suspend fun getFinishedBetween(
        memberId: Long,
        from: String,
        to: String,
    ) = rows.values.filter { it.memberId == memberId && it.state != IN_PROGRESS && it.endedAt.orEmpty().take(10) in from..to }

    override suspend fun countUnsent(memberId: Long) = rows.values.count { it.memberId == memberId && it.state != "SAVED" }

    override suspend fun updateUploadState(
        memberId: Long,
        clientId: String,
        state: String,
        rejectCode: String?,
    ) {
        val row = find(memberId, clientId)?.takeIf { it.state != IN_PROGRESS } ?: return
        rows[clientId] = row.copy(state = state, rejectCode = rejectCode)
    }

    override suspend fun recordUploadResult(
        memberId: Long,
        clientId: String,
        newRecords: String,
        newBadges: String,
    ) {
        val row = find(memberId, clientId)?.takeIf { it.newBadges == null } ?: return
        rows[clientId] = row.copy(newRecords = newRecords, newBadges = newBadges)
    }

    override suspend fun deleteInProgress(
        memberId: Long,
        clientId: String,
    ) {
        if (find(memberId, clientId, IN_PROGRESS) != null) rows.remove(clientId)
    }

    override suspend fun deleteAllOfMember(memberId: Long) {
        rows.values.removeAll { it.memberId == memberId }
    }

    override suspend fun getEnded(memberId: Long) =
        rows.values
            .filter { it.memberId == memberId && it.state != IN_PROGRESS }
            .sortedByDescending { it.startedAt }

    override suspend fun getScheduleSessions(memberId: Long) = rows.values.filter { it.memberId == memberId && it.scheduleId != null }

    override suspend fun countOfSchedule(
        memberId: Long,
        scheduleId: Long,
    ) = rows.values.count { it.memberId == memberId && it.scheduleId == scheduleId }

    private companion object {
        const val IN_PROGRESS = "IN_PROGRESS"
    }
}
