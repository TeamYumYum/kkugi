package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutSessionDao
import com.nyamnyam.core.database.WorkoutSessionEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.core.network.generated.model.WorkoutSessionExerciseRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionSetRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionValuesRequest
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/**
 * [WorkoutSessionRepository] 구현. 세션 한 행에 구성 두 벌을 계약 `WorkoutSessionExerciseRequest` 목록 JSON으로 둔다(플랜 S15P31E101-112 결정 1·2).
 * 업로드(-100)는 이 JSON을 그대로 요청에 넣을 수 있다.
 * [defaultDispatcher]는 이전 기록의 JSON 해석을 메인 스레드 밖에서 하기 위한 것이다(-326 리뷰 F1). 테스트가 바꿀 수 있다.
 * [service]와 [clock]은 이전 기록에 서버 완료 기록을 합치는 데만 쓴다(S15P31E101-379). 나머지는 폰 기록만 다룬다.
 */
class DefaultWorkoutSessionRepository
    internal constructor(
        private val dao: WorkoutSessionDao,
        private val service: WorkoutService,
        private val currentMember: CurrentMemberIdProvider,
        private val clock: Clock,
        private val defaultDispatcher: CoroutineDispatcher,
    ) : WorkoutSessionRepository {
        @Inject
        constructor(
            dao: WorkoutSessionDao,
            service: WorkoutService,
            currentMember: CurrentMemberIdProvider,
        ) : this(dao, service, currentMember, Clock.systemUTC(), Dispatchers.Default)

        override suspend fun getActiveSession(): WorkoutSession? {
            val memberId = currentMember.currentMemberId() ?: return null
            return dao.getInProgress(memberId)?.toSession()
        }

        override suspend fun start(session: WorkoutSession): Boolean {
            val memberId = currentMember.currentMemberId() ?: return false
            val entity = session.toEntity(memberId)
            // 일정에서 시작하면 그 일정의 세션 행이 없을 때만 넣는다(D48)
            return if (entity.scheduleId != null) dao.insertIfScheduleFree(entity) else dao.insertIfNoneInProgress(entity)
        }

        override suspend fun getScheduleSessions(): List<WorkoutSession> {
            val memberId = currentMember.currentMemberId() ?: return emptyList()
            return dao.getScheduleSessions(memberId).map { it.toSession() }
        }

        override suspend fun updateActive(session: WorkoutSession) {
            val memberId = currentMember.currentMemberId() ?: return
            dao.updateProgress(
                memberId = memberId,
                clientId = session.clientId,
                performedExercises = session.performedExercises.encode(),
                currentExerciseOrder = session.position?.exerciseOrder,
                currentSetNo = session.position?.setNo,
                restEndsAtEpochMillis = session.rest?.endsAt?.toEpochMilli(),
                restExerciseOrder = session.rest?.exerciseOrder,
                restSetNo = session.rest?.setNo,
            )
        }

        override suspend fun finish(
            clientId: String,
            endedAt: Instant,
        ) {
            val memberId = currentMember.currentMemberId() ?: return
            dao.finish(memberId, clientId, endedAt.toContractString())
        }

        override suspend fun cancel(clientId: String) {
            val memberId = currentMember.currentMemberId() ?: return
            dao.deleteInProgress(memberId, clientId)
        }

        override fun observeSession(clientId: String): Flow<WorkoutSession?> =
            flow {
                val memberId = currentMember.currentMemberId() ?: return@flow emit(null)
                emitAll(dao.observe(memberId, clientId).map { it?.toSession() })
            }

        override suspend fun getUnsentSessions(): List<WorkoutSession> {
            val memberId = currentMember.currentMemberId() ?: return emptyList()
            return dao.getUnsent(memberId).map { it.toSession() }
        }

        override suspend fun recordUploadResult(
            clientId: String,
            newRecords: List<NewRecordResponse>,
            newBadges: List<NewBadgeResponse>,
        ) {
            val memberId = currentMember.currentMemberId() ?: return
            dao.recordUploadResult(
                memberId,
                clientId,
                NetworkJson.encodeToString(newRecords),
                NetworkJson.encodeToString(newBadges),
            )
        }

        override suspend fun setUploadState(
            clientId: String,
            state: WorkoutSessionState,
            rejectCode: String?,
        ) {
            require(state != WorkoutSessionState.IN_PROGRESS) { "종료한 기록을 진행 중으로 되돌리지 않는다" }
            val memberId = currentMember.currentMemberId() ?: return
            dao.updateUploadState(memberId, clientId, state.name, rejectCode)
        }

        /**
         * 폰 종료 세션과 폰에 없는 서버 완료 기록을 시작 시각 내림차순으로 합쳐 고른다(S15P31E101-379 결정 2-7).
         * 같은 clientId면 폰 사본을 쓴다. 서버를 못 읽으면 서버 결과를 모두 버리고 폰 기록만으로 고른다.
         * 조회 중 현재 회원이 바뀌면(로그아웃·계정 전환) 결과를 버리고 [MemberChangedException]을 던진다(-379 리뷰 F1, 요구사항 2.9장)
         */
        override suspend fun getLastPerformed(exerciseIds: Set<Long>): LastPerformed {
            val memberId = currentMember.currentMemberId() ?: return LastPerformed(emptyMap(), serverChecked = false)
            val rows = dao.getEnded(memberId)
            ensureMember(memberId)
            val local = rows.map { row -> Ended(row.startedAt.toInstant(), remote = false) { row.performedExercises.decodeExercises() } }
            val result =
                try {
                    val today = clock.instant().atZone(SEOUL).toLocalDate()
                    val localIds = rows.map { it.clientId.lowercase() }.toSet()
                    val summaries = apiCall({ service.listSessions(today.minusDays(365).toString(), today.toString()) }) { it.data }.items
                    ensureMember(memberId)
                    val remote =
                        summaries
                            .filter { it.clientUuid.toString().lowercase() !in localIds }
                            .map { summary ->
                                Ended(summary.startedAt.toInstant(), remote = true) {
                                    val detail = apiCall({ service.getSession(summary.id) }) { it.data }
                                    ensureMember(memberId)
                                    detail.performedExercises.map { it.toModel() }
                                }
                            }
                    LastPerformed(pick(exerciseIds, (local + remote).sortedByDescending { it.startedAt }), serverChecked = true)
                } catch (_: ApiException) {
                    LastPerformed(pick(exerciseIds, local), serverChecked = false)
                }
            // 반환 직전에 한 번 더 본다. 이 뒤로는 호출자가 중단 없이 결과를 반영한다
            ensureMember(memberId)
            return result
        }

        private suspend fun ensureMember(memberId: Long) {
            if (currentMember.currentMemberId() != memberId) throw MemberChangedException()
        }

        // ponytail: 종목이 JSON 안에 있어 폰 종료 세션을 모두 읽어 디코드하고, 서버 목록에는 종목이 없어 서버 전용 세션은 상세를 하나씩 부른다.
        // 상세는 MAX_DETAILS회까지만 부르고 그 뒤 서버 세션은 건너뛴다. 종목별 최근 수행 기록 API(-379 Q3 백엔드 후속)가 생기면 그것으로 바꾼다
        private suspend fun pick(
            exerciseIds: Set<Long>,
            sessions: List<Ended>,
        ): Map<Long, SessionExercise> =
            // JSON 해석과 선별은 메인 스레드 밖에서 한다(-326 리뷰 F1)
            withContext(defaultDispatcher) {
                val found = mutableMapOf<Long, SessionExercise>()
                var details = 0
                for (session in sessions) {
                    if (found.size == exerciseIds.size) break
                    if (session.remote && details++ >= MAX_DETAILS) continue
                    session
                        .exercises()
                        .sortedBy { it.sortOrder }
                        .filter { it.exerciseId in exerciseIds && it.sets.any { set -> set.status == SetStatus.COMPLETED } }
                        .forEach { found.putIfAbsent(it.exerciseId, it) }
                }
                found
            }

        /** 고를 후보 세션 하나. 서버 세션의 종목은 차례가 왔을 때만 상세를 불러 읽는다 */
        private class Ended(
            val startedAt: Instant,
            val remote: Boolean,
            val exercises: suspend () -> List<SessionExercise>,
        )

        private companion object {
            const val MAX_DETAILS = 10
        }
    }

/** 계약 시각 표기. 서버 기준(Asia/Seoul) 오프셋을 붙이고 초를 생략하지 않는다. 시작·종료·완료 시각 모두 이 형식이라 정밀도가 같다(리뷰 F1) */
internal val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")

internal fun Instant.toContractString(): String = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(OffsetDateTime.ofInstant(this, SEOUL))

internal fun String.toInstant(): Instant = OffsetDateTime.parse(this).toInstant()

private fun List<SessionExercise>.encode(): String = NetworkJson.encodeToString(map { it.toRequest() })

private fun String.decodeExercises(): List<SessionExercise> =
    NetworkJson.decodeFromString<List<WorkoutSessionExerciseRequest>>(this).map { it.toModel() }

private fun WorkoutSession.toEntity(memberId: Long) =
    WorkoutSessionEntity(
        clientId = clientId,
        memberId = memberId,
        state = WorkoutSessionState.IN_PROGRESS.name,
        startedAt = startedAt.toContractString(),
        endedAt = null,
        routineId = source?.routineId,
        scheduleId = source?.scheduleId,
        scheduledDate = source?.scheduledDate?.toString(),
        routineName = source?.routineName,
        startExercises = startExercises.encode(),
        performedExercises = performedExercises.encode(),
        currentExerciseOrder = position?.exerciseOrder,
        currentSetNo = position?.setNo,
        restEndsAtEpochMillis = rest?.endsAt?.toEpochMilli(),
        restExerciseOrder = rest?.exerciseOrder,
        restSetNo = rest?.setNo,
    )

internal fun WorkoutSessionEntity.toSession(): WorkoutSession {
    // 다른 모듈의 프로퍼티는 스마트 캐스트되지 않으므로 지역 값으로 받는다
    val routineId = routineId
    val routineName = routineName
    val exerciseOrder = currentExerciseOrder
    val setNo = currentSetNo
    val restEndsAt = restEndsAtEpochMillis
    val restExercise = restExerciseOrder
    val restSet = restSetNo
    return WorkoutSession(
        clientId = clientId,
        startedAt = startedAt.toInstant(),
        source =
            if (routineId != null && routineName != null) {
                SessionSource(routineId, routineName, scheduleId, scheduledDate?.let(LocalDate::parse))
            } else {
                null
            },
        startExercises = startExercises.decodeExercises(),
        performedExercises = performedExercises.decodeExercises(),
        position = if (exerciseOrder != null && setNo != null) SessionPosition(exerciseOrder, setNo) else null,
        rest =
            if (restEndsAt != null && restExercise != null && restSet != null) {
                SessionRest(Instant.ofEpochMilli(restEndsAt), restExercise, restSet)
            } else {
                null
            },
        state = WorkoutSessionState.valueOf(state),
        endedAt = endedAt?.toInstant(),
        rejectCode = rejectCode,
        newRecords = newRecords?.let { NetworkJson.decodeFromString<List<NewRecordResponse>>(it) }.orEmpty(),
        newBadges = newBadges?.let { NetworkJson.decodeFromString<List<NewBadgeResponse>>(it) }.orEmpty(),
    )
}

internal fun SessionExercise.toRequest() =
    WorkoutSessionExerciseRequest(
        sortOrder = sortOrder,
        originStartOrder = originStartOrder,
        exerciseId = exerciseId,
        exerciseName = exerciseName,
        recordType =
            when (recordType) {
                RecordType.WEIGHT_REPS -> WorkoutSessionExerciseRequest.RecordType.WEIGHT_REPS
                RecordType.REPS -> WorkoutSessionExerciseRequest.RecordType.REPS
                RecordType.DURATION -> WorkoutSessionExerciseRequest.RecordType.DURATION
            },
        weightType =
            when (weightType) {
                WeightType.EXTERNAL -> WorkoutSessionExerciseRequest.WeightType.EXTERNAL
                WeightType.ADDITIONAL -> WorkoutSessionExerciseRequest.WeightType.ADDITIONAL
                WeightType.ASSISTANCE -> WorkoutSessionExerciseRequest.WeightType.ASSISTANCE
                WeightType.NONE -> WorkoutSessionExerciseRequest.WeightType.NONE
            },
        restSeconds = restSeconds,
        skipped = skipped,
        sets =
            sets.map { set ->
                WorkoutSessionSetRequest(
                    setNo = set.setNo,
                    originStartSetNo = set.originStartSetNo,
                    target = set.target.toRequest(),
                    actual = set.actual?.toRequest(),
                    status =
                        when (set.status) {
                            SetStatus.PENDING -> WorkoutSessionSetRequest.Status.PENDING
                            SetStatus.COMPLETED -> WorkoutSessionSetRequest.Status.COMPLETED
                            SetStatus.SKIPPED -> WorkoutSessionSetRequest.Status.SKIPPED
                        },
                    completedAt = set.completedAt?.toContractString(),
                )
            },
    )

private fun WorkoutSessionExerciseRequest.toModel() =
    SessionExercise(
        sortOrder = sortOrder,
        originStartOrder = originStartOrder,
        exerciseId = exerciseId,
        exerciseName = exerciseName,
        recordType =
            when (recordType) {
                WorkoutSessionExerciseRequest.RecordType.WEIGHT_REPS -> RecordType.WEIGHT_REPS
                WorkoutSessionExerciseRequest.RecordType.REPS -> RecordType.REPS
                WorkoutSessionExerciseRequest.RecordType.DURATION -> RecordType.DURATION
            },
        weightType =
            when (weightType) {
                WorkoutSessionExerciseRequest.WeightType.EXTERNAL -> WeightType.EXTERNAL
                WorkoutSessionExerciseRequest.WeightType.ADDITIONAL -> WeightType.ADDITIONAL
                WorkoutSessionExerciseRequest.WeightType.ASSISTANCE -> WeightType.ASSISTANCE
                WorkoutSessionExerciseRequest.WeightType.NONE -> WeightType.NONE
            },
        restSeconds = restSeconds,
        skipped = skipped ?: false,
        sets =
            sets.map { set ->
                SessionSet(
                    setNo = set.setNo,
                    originStartSetNo = set.originStartSetNo,
                    target = set.target.toModel(),
                    actual = set.actual?.toModel(),
                    status =
                        when (set.status) {
                            WorkoutSessionSetRequest.Status.PENDING -> SetStatus.PENDING
                            WorkoutSessionSetRequest.Status.COMPLETED -> SetStatus.COMPLETED
                            WorkoutSessionSetRequest.Status.SKIPPED -> SetStatus.SKIPPED
                        },
                    completedAt = set.completedAt?.toInstant(),
                )
            },
    )

private fun SetValues.toRequest() = WorkoutSessionValuesRequest(weightKg = weightKg, reps = reps, durationSeconds = durationSeconds)

private fun WorkoutSessionValuesRequest.toModel() = SetValues(weightKg = weightKg, reps = reps, durationSeconds = durationSeconds)
