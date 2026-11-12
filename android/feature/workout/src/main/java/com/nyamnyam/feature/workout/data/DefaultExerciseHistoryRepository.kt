package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutSessionDao
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.ExerciseHistory
import com.nyamnyam.feature.workout.data.model.PerformedRecord
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * [ExerciseHistoryRepository] 구현. 폰의 끝낸 기록은 모두 읽고, 서버 목록(최근 365일)에서 폰에 없는 기록만 상세를 부른다.
 * 서버 상세는 최근 [MAX_DETAILS]개까지만 부르고 그보다 오래된 기록은 세지 않는다([ExerciseHistory.truncated]).
 * 끝낸 기록은 바뀌지 않으므로(D46) 읽은 상세를 앱이 떠 있는 동안 서버 ID로 기억해 다시 부르지 않는다.
 * 기억은 싱글턴 바인딩(`WorkoutRepositoryModule`)이 화면 사이에 나눠 쓴다
 */
class DefaultExerciseHistoryRepository
    internal constructor(
        private val dao: WorkoutSessionDao,
        private val service: WorkoutService,
        private val currentMember: CurrentMemberIdProvider,
        private val clock: Clock,
    ) : ExerciseHistoryRepository {
        @Inject
        constructor(
            dao: WorkoutSessionDao,
            service: WorkoutService,
            currentMember: CurrentMemberIdProvider,
        ) : this(dao, service, currentMember, Clock.system(SEOUL))

        private val details = mutableMapOf<Long, List<SessionExercise>>()
        private val lock = Mutex()
        private var detailsMember: Long? = null

        override suspend fun getHistory(): ExerciseHistory {
            val memberId = currentMember.currentMemberId() ?: return ExerciseHistory(emptyList(), serverChecked = false)
            lock.withLock {
                // 다른 회원의 상세를 섞지 않는다
                if (detailsMember != memberId) {
                    details.clear()
                    detailsMember = memberId
                }
            }
            val local =
                dao
                    .getEnded(memberId)
                    .filter { it.state != WorkoutSessionState.IN_PROGRESS.name }
                    .map { it.toSession() }
                    .map { session ->
                        PerformedRecord(
                            clientId = session.clientId,
                            serverId = null,
                            startedAt = session.startedAt,
                            endedAt = session.endedAt ?: session.startedAt,
                            exercises = session.performedExercises,
                            newRecordExerciseIds = session.newRecords.mapTo(mutableSetOf()) { it.exerciseId },
                        )
                    }
            val today = LocalDate.now(clock)
            val summaries =
                try {
                    apiCall({ service.listSessions(today.minusDays(WINDOW_DAYS).toString(), today.toString()) }) { it.data }.items
                } catch (_: ApiException) {
                    return ExerciseHistory(local.sortedByDescending { it.endedAt }, serverChecked = false)
                }
            val byClient = summaries.associateBy { it.clientUuid.toString().lowercase() }
            // 폰 사본이 서버에도 있으면 서버 ID와 새 PR 종목을 붙인다
            val merged =
                local.map { record ->
                    val summary = byClient[record.clientId.lowercase()] ?: return@map record
                    record.copy(
                        serverId = summary.id,
                        newRecordExerciseIds = record.newRecordExerciseIds + summary.newRecordExercises.map { it.exerciseId },
                    )
                }
            val localIds = local.mapTo(mutableSetOf()) { it.clientId.lowercase() }
            val remoteOnly =
                summaries
                    .filter { it.clientUuid.toString().lowercase() !in localIds }
                    .sortedByDescending { it.endedAt.toInstant() }
            val wanted = remoteOnly.take(MAX_DETAILS)
            val fetched =
                coroutineScope {
                    wanted.chunked(PARALLEL).flatMap { chunk ->
                        chunk.map { summary -> async { summary to exercisesOf(summary.id) } }.awaitAll()
                    }
                }
            val remote =
                fetched.mapNotNull { (summary, exercises) ->
                    exercises?.let {
                        PerformedRecord(
                            clientId = summary.clientUuid.toString(),
                            serverId = summary.id,
                            startedAt = summary.startedAt.toInstant(),
                            endedAt = summary.endedAt.toInstant(),
                            exercises = it,
                            newRecordExerciseIds = summary.newRecordExercises.mapTo(mutableSetOf()) { record -> record.exerciseId },
                        )
                    }
                }
            // 읽는 동안 회원이 바뀌었으면 이전 회원의 기록을 내지 않는다
            if (currentMember.currentMemberId() != memberId) return ExerciseHistory(emptyList(), serverChecked = false)
            return ExerciseHistory(
                (merged + remote).sortedByDescending { it.endedAt },
                serverChecked = true,
                truncated = remoteOnly.size > wanted.size || remote.size < wanted.size,
            )
        }

        /** 서버 상세 하나의 종목. 실패하면 null이고 그 기록은 세지 않는다 */
        private suspend fun exercisesOf(serverId: Long): List<SessionExercise>? {
            lock.withLock { details[serverId] }?.let { return it }
            val exercises =
                try {
                    apiCall({ service.getSession(serverId) }) { it.data }.performedExercises.map { it.toModel() }
                } catch (_: ApiException) {
                    return null
                }
            lock.withLock { details[serverId] = exercises }
            return exercises
        }

        internal companion object {
            val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")

            /** 목록 API 기간 상한(366일) 안에서 오늘을 포함한 1년 */
            const val WINDOW_DAYS = 365L

            /** 서버에만 있는 기록의 상세는 최근 이만큼만 부른다. 주 3회면 넉 달쯤이다 */
            const val MAX_DETAILS = 50

            const val PARALLEL = 4
        }
    }
