package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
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
    var finishError: Exception? = null,
    var cancelError: Exception? = null,
    /** 쓰기 호출 순서(updateActive·finish·cancel). 업로드 요청과 함께 기록하려면 테스트가 같은 목록을 넘긴다(-99 리뷰 F3) */
    val calls: MutableList<String> = mutableListOf(),
) : WorkoutSessionRepository {
    val started = mutableListOf<WorkoutSession>()
    val updates = mutableListOf<WorkoutSession>()
    val finished = mutableListOf<Pair<String, Instant>>()
    val cancelled = mutableListOf<String>()

    /** 값이 있으면 [finish]가 완료될 때까지 기다린다. 저장 중 조작을 시험한다(-99 리뷰 F1) */
    var finishGate: CompletableDeferred<Unit>? = null

    /** 시작이 거절된 뒤 진행 중 조회가 돌려줄 세션(다른 화면이 먼저 시작한 경우) */
    var activeAfterRejectedStart: WorkoutSession? = null

    /** 값이 있으면 진행 중 조회를 이것이 완료될 때까지 보류한다. 휴식 알림 수신 중 취소·복귀를 끼워 넣는다(-327 리뷰 B) */
    var activeGate: CompletableDeferred<Unit>? = null

    override suspend fun getActiveSession(): WorkoutSession? {
        activeGate?.await()
        return active
    }

    /** 일정에서 시작해 종료한 세션. 진행 중 세션은 [active]가 함께 맡는다 */
    var finishedScheduleSessions: List<WorkoutSession> = emptyList()

    override suspend fun getScheduleSessions(): List<WorkoutSession> =
        finishedScheduleSessions + listOfNotNull(active?.takeIf { it.source?.scheduleId != null })

    override suspend fun start(session: WorkoutSession): Boolean {
        started += session
        val scheduleId = session.source?.scheduleId
        val scheduleUsed = scheduleId != null && finishedScheduleSessions.any { it.source?.scheduleId == scheduleId }
        val ok = startResult ?: (active == null && !scheduleUsed)
        if (ok) active = session else activeAfterRejectedStart?.let { active = it }
        return ok
    }

    override suspend fun updateActive(session: WorkoutSession) {
        updateError?.let { throw it }
        calls += "updateActive"
        updates += session
        active = session
    }

    override suspend fun finish(
        clientId: String,
        endedAt: Instant,
    ) {
        finishGate?.await()
        finishError?.let { throw it }
        calls += "finish"
        finished += clientId to endedAt
    }

    override suspend fun cancel(clientId: String) {
        cancelError?.let { throw it }
        calls += "cancel"
        cancelled += clientId
    }

    /** 완료 화면이 관찰하는 세션들. 테스트가 값을 바꿔 전송 상태 변화를 흉내 낸다(-102) */
    val observed = MutableStateFlow<Map<String, WorkoutSession>>(emptyMap())

    override fun observeSession(clientId: String): Flow<WorkoutSession?> = observed.map { it[clientId] }

    override suspend fun getUnsentSessions(): List<WorkoutSession> = emptyList()

    override suspend fun recordUploadResult(
        clientId: String,
        newRecords: List<NewRecordResponse>,
        newBadges: List<NewBadgeResponse>,
    ) = Unit

    override suspend fun setUploadState(
        clientId: String,
        state: WorkoutSessionState,
        rejectCode: String?,
    ) = Unit

    /** 이전 기록 조회 결과(-326). [previousError]가 있으면 던진다. 조회한 종목 ID 묶음을 [previousQueries]에 남긴다 */
    var previous: Map<Long, SessionExercise> = emptyMap()
    var previousError: Exception? = null
    val previousQueries = mutableListOf<Set<Long>>()

    /** 값이 있으면 이전 기록 응답을 이것이 완료될 때까지 보류한다(-326 리뷰 F2) */
    var previousGate: CompletableDeferred<Unit>? = null

    /** 이전 기록을 서버까지 읽었는지(-379 결정 8) */
    var previousServerChecked = true

    override suspend fun getLastPerformed(exerciseIds: Set<Long>): LastPerformed {
        previousQueries += exerciseIds
        previousGate?.await()
        previousError?.let { throw it }
        return LastPerformed(previous.filterKeys { it in exerciseIds }, previousServerChecked)
    }
}
