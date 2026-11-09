package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutSessionDao
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.WorkoutRecordDetailResponse
import com.nyamnyam.core.network.generated.model.WorkoutRecordExerciseResponse
import com.nyamnyam.core.network.generated.model.WorkoutRecordSummaryResponse
import com.nyamnyam.core.network.generated.model.WorkoutRecordValuesResponse
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutRecordList
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.totalVolumeKg
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/**
 * [WorkoutRecordRepository] 구현. 폰 기록은 현재 회원 것만 읽고(2.9장), 서버 기록은 토큰의 회원 것이라 회원 ID와 관계없이 부른다(플랜 결정 5).
 * 같은 세션 ID가 양쪽에 있으면 서버 쪽 한 줄로 둔다. 서버에 있으면 이미 저장된 것이기 때문이다(결정 3)
 */
class DefaultWorkoutRecordRepository
    @Inject
    constructor(
        private val dao: WorkoutSessionDao,
        private val service: WorkoutService,
        private val currentMember: CurrentMemberIdProvider,
    ) : WorkoutRecordRepository {
        override suspend fun getRecords(month: YearMonth): WorkoutRecordList {
            val from = month.atDay(1).toString()
            val to = month.atEndOfMonth().toString()
            val local = currentMember.currentMemberId()?.let { dao.getFinishedBetween(it, from, to) }.orEmpty()
            var status = ServerRecordStatus.LOADED
            val remote =
                try {
                    apiCall({ service.listSessions(from, to) }) { it.data }.items
                } catch (e: ApiException) {
                    status = if (e.code == ApiException.NETWORK) ServerRecordStatus.OFFLINE else ServerRecordStatus.FAILED
                    emptyList()
                }
            val remoteIds = remote.map { it.clientUuid.toString().lowercase() }.toSet()
            val merged =
                remote.map { it.toSummary() } +
                    local.filter { it.clientId.lowercase() !in remoteIds }.map { it.toSession().toSummary() }
            return WorkoutRecordList(merged.sortedByDescending { it.endedAt }, status)
        }

        override suspend fun getRecord(
            clientId: String,
            serverId: Long?,
        ): WorkoutRecordDetail {
            val local =
                currentMember
                    .currentMemberId()
                    ?.let { dao.get(it, clientId) }
                    ?.takeIf { it.state != WorkoutSessionState.IN_PROGRESS.name }
            if (local != null) {
                // 서버 ID가 있으면 목록 조회가 서버 저장을 확인한 기록이다. 폰 상태가 아직 갱신 전이어도 목록과 같이 저장 완료로 둔다(리뷰 F3)
                val session = local.toSession()
                // 폰 사본을 쓸 때는 서버를 부르지 않으므로 볼륨도 여기서 센다. 완료 화면과 같은 셈법이라 값이 같다
                return WorkoutRecordDetail.Found(
                    if (serverId != null) session.copy(state = WorkoutSessionState.SAVED) else session,
                    totalVolumeKg = totalVolumeKg(session.performedExercises),
                )
            }
            if (serverId == null) return WorkoutRecordDetail.NotFound
            return try {
                val response = apiCall({ service.getSession(serverId) }) { it.data }
                WorkoutRecordDetail.Found(response.toSession(), totalVolumeKg = response.totalVolumeKg)
            } catch (e: ApiException) {
                when (e.code) {
                    ApiException.NETWORK -> WorkoutRecordDetail.Offline
                    SESSION_NOT_FOUND -> WorkoutRecordDetail.NotFound
                    else -> WorkoutRecordDetail.Failed
                }
            }
        }

        private companion object {
            const val SESSION_NOT_FOUND = "WORKOUT_SESSION_NOT_FOUND"
        }
    }

private fun WorkoutSession.toSummary() =
    WorkoutRecordSummary(
        clientId = clientId,
        serverId = null,
        routineName = source?.routineName,
        startedAt = startedAt,
        // 종료 기록만 읽으므로 종료 시각이 있다. 없더라도 목록이 죽지 않게 시작 시각으로 둔다
        endedAt = endedAt ?: startedAt,
        state = state,
    )

private fun WorkoutRecordSummaryResponse.toSummary() =
    WorkoutRecordSummary(
        clientId = clientUuid.toString(),
        serverId = id,
        routineName = routineName,
        startedAt = startedAt.toInstant(),
        endedAt = endedAt.toInstant(),
        state = WorkoutSessionState.SAVED,
    )

private fun WorkoutRecordDetailResponse.toSession(): WorkoutSession {
    // 다른 모듈의 프로퍼티는 스마트 캐스트되지 않으므로 지역 값으로 받는다
    val routineId = routineId
    val routineName = routineName
    return WorkoutSession(
        clientId = clientUuid.toString(),
        startedAt = startedAt.toInstant(),
        source =
            if (routineId != null && routineName != null) {
                SessionSource(routineId, routineName, scheduleId, scheduledDate?.let(LocalDate::parse))
            } else {
                null
            },
        startExercises = startExercises.map { it.toModel() },
        performedExercises = performedExercises.map { it.toModel() },
        state = WorkoutSessionState.SAVED,
        endedAt = endedAt.toInstant(),
    )
}

// 생성 DTO의 enum 이름은 계약 값이고 폰 모델의 이름과 같다. 이전 기록 계산도 쓴다(-379)
internal fun WorkoutRecordExerciseResponse.toModel() =
    SessionExercise(
        sortOrder = sortOrder,
        originStartOrder = originStartOrder,
        exerciseId = exerciseId,
        exerciseName = exerciseName,
        recordType = RecordType.valueOf(recordType.name),
        weightType = WeightType.valueOf(weightType.name),
        restSeconds = restSeconds,
        skipped = skipped,
        sets =
            sets.map { set ->
                SessionSet(
                    setNo = set.setNo,
                    originStartSetNo = set.originStartSetNo,
                    target = set.target.toModel(),
                    actual = set.actual?.toModel(),
                    status = SetStatus.valueOf(set.status.name),
                    completedAt = set.completedAt?.toInstant(),
                )
            },
    )

private fun WorkoutRecordValuesResponse.toModel() = SetValues(weightKg = weightKg, reps = reps, durationSeconds = durationSeconds)
