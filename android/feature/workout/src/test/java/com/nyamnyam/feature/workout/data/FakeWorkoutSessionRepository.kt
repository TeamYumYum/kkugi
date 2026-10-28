package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.Instant

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 세션 Repository 대역(Hilt 없이, ADR-06). 진행 중 세션 하나만 둔다.
 *
 * @param startResult null이면 진행 중 세션이 없을 때만 시작에 성공한다. 값을 주면 그 결과를 그대로 돌려준다
 */
class FakeWorkoutSessionRepository(
    var active: WorkoutSession? = null,
    var startResult: Boolean? = null,
    var updateError: Exception? = null,
) : WorkoutSessionRepository {
    val started = mutableListOf<WorkoutSession>()
    val updates = mutableListOf<WorkoutSession>()

    /** 시작이 거절된 뒤 진행 중 조회가 돌려줄 세션(다른 화면이 먼저 시작한 경우) */
    var activeAfterRejectedStart: WorkoutSession? = null

    override suspend fun getActiveSession(): WorkoutSession? = active

    override suspend fun start(session: WorkoutSession): Boolean {
        started += session
        val ok = startResult ?: (active == null)
        if (ok) active = session else activeAfterRejectedStart?.let { active = it }
        return ok
    }

    override suspend fun updateActive(session: WorkoutSession) {
        updateError?.let { throw it }
        updates += session
        active = session
    }

    override suspend fun finish(
        clientId: String,
        endedAt: Instant,
    ) = Unit

    override suspend fun cancel(clientId: String) = Unit

    override suspend fun getUnsentSessions(): List<WorkoutSession> = emptyList()

    override suspend fun setUploadState(
        clientId: String,
        state: WorkoutSessionState,
    ) = Unit
}
