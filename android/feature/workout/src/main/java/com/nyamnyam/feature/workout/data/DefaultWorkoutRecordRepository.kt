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
import com.nyamnyam.feature.workout.data.model.WorkoutRecordPage
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.totalVolumeKg
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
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
        override suspend fun getRecords(
            from: LocalDate,
            to: LocalDate,
        ): WorkoutRecordList = getRecordPage(from, to).list

        override suspend fun getRecordPage(
            from: LocalDate,
            to: LocalDate,
        ): WorkoutRecordPage {
            val local =
                currentMember
                    .currentMemberId()
                    ?.let { dao.getFinishedBetween(it, from.toString(), to.toString()) }
                    .orEmpty()
                    .map { it.toSession() }
            var status = ServerRecordStatus.LOADED
            val remote =
                try {
                    apiCall({ service.listSessions(from.toString(), to.toString()) }) { it.data }.items
                } catch (e: ApiException) {
                    status = if (e.code == ApiException.NETWORK) ServerRecordStatus.OFFLINE else ServerRecordStatus.FAILED
                    emptyList()
                }
            val remoteIds = remote.map { it.clientUuid.toString().lowercase() }.toSet()
            val localOnly = local.filter { it.clientId.lowercase() !in remoteIds }
            val merged = remote.map { it.toSummary() } + localOnly.map { it.toSummary() }
            val scheduled =
                remote.mapNotNull { summary -> summary.scheduledDate?.let { summary.clientUuid.toString() to LocalDate.parse(it) } } +
                    localOnly.mapNotNull { session -> session.source?.scheduledDate?.let { session.clientId to it } }
            return WorkoutRecordPage(WorkoutRecordList(merged.sortedByDescending { it.endedAt }, status), scheduled.toMap())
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
                    newRecordExerciseIds = localNewRecordIds(session, serverId),
                )
            }
            if (serverId == null) return WorkoutRecordDetail.NotFound
            return try {
                val response = apiCall({ service.getSession(serverId) }) { it.data }
                WorkoutRecordDetail.Found(
                    response.toSession(),
                    totalVolumeKg = response.totalVolumeKg,
                    newRecordExerciseIds = newRecordExerciseIds(serverId, response.endedAt.toInstant()),
                )
            } catch (e: ApiException) {
                when (e.code) {
                    ApiException.NETWORK -> WorkoutRecordDetail.Offline
                    SESSION_NOT_FOUND -> WorkoutRecordDetail.NotFound
                    else -> WorkoutRecordDetail.Failed
                }
            }
        }

        /**
         * 폰 사본의 새 기록은 업로드 응답 사본이다. 재전송(200)으로 저장된 기록은 응답의 새 기록이 비어 있으므로,
         * 사본이 비었고 서버 ID가 있으면 서버 전용 기록과 같은 하루 목록 조회로 채운다(리뷰 R1 F4)
         */
        private suspend fun localNewRecordIds(
            session: WorkoutSession,
            serverId: Long?,
        ): Set<Long> {
            if (session.newRecords.isNotEmpty()) return session.newRecords.mapTo(mutableSetOf()) { it.exerciseId }
            val endedAt = session.endedAt ?: return emptySet()
            return serverId?.let { newRecordExerciseIds(it, endedAt) }.orEmpty()
        }

        /**
         * 상세 응답에는 새 PR 종목이 없다. 그 기록의 종료 날짜 하루로 목록을 읽어 같은 세션의 PR 종목을 쓴다(플랜 결정 9).
         * 이 보조 조회가 실패해도 상세는 보이고 표시만 빠진다
         */
        private suspend fun newRecordExerciseIds(
            serverId: Long,
            endedAt: Instant,
        ): Set<Long> {
            val day = endedAt.atZone(SEOUL).toLocalDate().toString()
            return try {
                apiCall({ service.listSessions(day, day) }) { it.data }
                    .items
                    .firstOrNull { it.id == serverId }
                    ?.newRecordExercises
                    ?.mapTo(mutableSetOf()) { it.exerciseId }
                    .orEmpty()
            } catch (e: ApiException) {
                emptySet()
            }
        }

        private companion object {
            val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")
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
        exerciseCount =
            performedExercises
                .filter { exercise -> exercise.sets.any { it.status == SetStatus.COMPLETED } }
                .distinctBy { it.exerciseId }
                .size,
        newRecordExercises = newRecords.map { it.exerciseName }.distinct(),
    )

private fun WorkoutRecordSummaryResponse.toSummary() =
    WorkoutRecordSummary(
        clientId = clientUuid.toString(),
        serverId = id,
        routineName = routineName,
        startedAt = startedAt.toInstant(),
        endedAt = endedAt.toInstant(),
        state = WorkoutSessionState.SAVED,
        exerciseCount = exerciseCount,
        newRecordExercises = newRecordExercises.map { it.exerciseName },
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
