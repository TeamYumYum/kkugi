package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.RoutineCacheDao
import com.nyamnyam.core.database.RoutineCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.RecommendedExerciseResponse
import com.nyamnyam.core.network.generated.model.RecommendedExerciseSaveRequest
import com.nyamnyam.core.network.generated.model.RecommendedRoutineResponse
import com.nyamnyam.core.network.generated.model.RecommendedRoutineSaveRequest
import com.nyamnyam.core.network.generated.model.RoutineExerciseResponse
import com.nyamnyam.core.network.generated.model.RoutineRecommendationResponse
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import com.nyamnyam.core.network.generated.model.RoutineResponse
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.RecommendedRoutine
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.RoutineRecommendation
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import com.nyamnyam.feature.workout.data.model.toRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [RoutineRepository] 구현. 사본 한 행에 계약 `RoutineResponse`를 JSON으로 보관한다(플랜 S15P31E101-114 Q1).
 * 읽을 수 없는 행(계약이 바뀐 옛 사본)은 건너뛰고 다음 갱신이 덮어쓴다.
 *
 * 앱 전체에 하나다(Singleton). Workout 정리기도 같은 인스턴스로 사본을 지운다. 홈 진입의 전체 조회와 편집 화면의 쓰기가 겹칠 때,
 * 늦게 도착한 전체 조회가 그사이 성공한 쓰기를 되살리지 않도록 세대 번호로 가린다(S15P31E101-114 리뷰 A, D50).
 *
 * 사본 행에는 받은 회원 ID를 두고 현재 회원의 행만 읽는다. 로그아웃 상태(현재 회원 ID 없음)에서는 아무것도 보이지 않고 받지도 않는다.
 * 갱신과 쓰기는 요청을 시작한 회원과 세대를 잡고, 응답을 반영하기 전에 [lock] 안에서 다시 본다. 회원이 바뀌었거나 그사이 로그아웃
 * 정리가 있었으면 사본을 건드리지 않는다(요구사항 2.9장, S15P31E101-393 리뷰 A·C). 네트워크 요청은 잠금 밖에서 하므로 줄 세우지 않는다.
 *
 * 잠금 안의 회원 조회는 같은 호출이 잠금 밖에서 이미 한 번 조회한 뒤라 로그인 상태 읽기(`AuthSession.load`)를 다시 하지 않는다.
 * 그래서 `signOutLock`을 잡은 정리기가 이 잠금을 기다려도 교착하지 않는다.
 */
@Singleton
class DefaultRoutineRepository
    @Inject
    constructor(
        private val service: WorkoutService,
        private val dao: RoutineCacheDao,
        private val currentMember: CurrentMemberIdProvider,
    ) : RoutineRepository {
        /** 사본의 반영 판단과 변경을 묶는다. 아래 두 세대 번호는 이 잠금 안에서만 읽고 쓴다 */
        private val lock = Mutex()

        /** 쓰기 반영과 로그아웃 정리 때마다 올린다. 전체 조회는 시작 때 읽은 값과 다르면 응답을 버린다 */
        private var generation = 0L

        /** 로그아웃 정리 때만 올린다(로그인 세대). 쓰기는 시작 때 읽은 값과 다르면 같은 회원이 다시 로그인했어도 반영하지 않는다 */
        private var signOutGeneration = 0L

        override suspend fun getRoutines(): List<Routine> {
            val memberId = currentMember.currentMemberId() ?: return emptyList()
            return dao.getAll(memberId).mapNotNull { it.toRoutineOrNull() }
        }

        override suspend fun getRoutine(id: Long): Routine? {
            val memberId = currentMember.currentMemberId() ?: return null
            return dao.getById(memberId, id)?.toRoutineOrNull()
        }

        override suspend fun refreshRoutines() {
            val memberId = currentMember.currentMemberId() ?: return
            val started = lock.withLock { generation }
            val items = apiCall({ service.listRoutines() }) { it.data }.items
            if (items.distinctBy { it.id }.size != items.size) {
                throw ApiException(status = null, code = ApiException.UNKNOWN, message = "같은 루틴이 두 번 왔다")
            }
            lock.withLock {
                // 받는 동안 본인 쓰기나 로그아웃 정리가 사본을 바꿨으면 이 응답은 낡았다. 회원이 바뀌었으면 남의 것이다.
                // 모두 버리고 다음 갱신에 맡긴다
                if (generation != started || currentMember.currentMemberId() != memberId) return
                dao.replaceAll(items.map { it.toEntity(memberId) })
            }
        }

        override suspend fun createRoutine(draft: RoutineDraft): Routine {
            val memberId = currentMember.currentMemberId()
            val started = lock.withLock { signOutGeneration }
            val response = apiCall({ service.createRoutine(draft.toRequest()) }) { it.data }
            applyWrite(memberId, started) { dao.upsert(response.toEntity(it)) }
            return response.toRoutine()
        }

        override suspend fun replaceRoutine(
            id: Long,
            draft: RoutineDraft,
        ): Routine {
            val memberId = currentMember.currentMemberId()
            val started = lock.withLock { signOutGeneration }
            val response =
                removingWhenNotFound(memberId, started, id) {
                    apiCall({ service.replaceRoutine(id, draft.toRequest()) }) { it.data }
                }
            applyWrite(memberId, started) { dao.upsert(response.toEntity(it)) }
            return response.toRoutine()
        }

        override suspend fun deleteRoutine(id: Long) {
            val memberId = currentMember.currentMemberId()
            val started = lock.withLock { signOutGeneration }
            removingWhenNotFound(memberId, started, id) { apiCallUnit { service.deleteRoutine(id) } }
            applyWrite(memberId, started) { dao.deleteById(it, id) }
        }

        override suspend fun getRecommendation(
            timesPerWeek: Int,
            style: WorkoutStyle,
        ): RoutineRecommendation =
            apiCall({ service.previewRoutineRecommendation(timesPerWeek, style.name) }) { it.data }.toRecommendation()

        override suspend fun saveRecommendedRoutines(choices: List<RecommendedRoutineChoice>): List<Routine> {
            val memberId = currentMember.currentMemberId()
            val started = lock.withLock { signOutGeneration }
            val request =
                RoutineRecommendationSaveRequest(
                    choices.map { routine ->
                        RecommendedRoutineSaveRequest(
                            key = routine.key,
                            exercises =
                                routine.exercises.map {
                                    RecommendedExerciseSaveRequest(
                                        slot = it.slot,
                                        exerciseId = it.exerciseId,
                                    )
                                },
                        )
                    },
                )
            val items = apiCall({ service.saveRecommendedRoutines(request) }) { it.data }.items
            applyWrite(memberId, started) { member -> items.forEach { dao.upsert(it.toEntity(member)) } }
            return items.map { it.toRoutine() }
        }

        /**
         * 로그아웃·탈퇴 정리(Workout 정리기)가 부른다. 세대를 올린 뒤 사본을 모두 지운다. 정리 전에 출발한 갱신·쓰기의 응답은 늦게 와도,
         * 같은 회원이 그사이 다시 로그인했어도 버려진다(S15P31E101-393 리뷰 C)
         */
        suspend fun clearCopy() {
            lock.withLock {
                generation++
                signOutGeneration++
                dao.deleteAll()
            }
        }

        /**
         * 요청을 시작한 회원([memberId])의 사본을 바꾸고 세대를 올린다. 요청 중 로그아웃 정리가 있었거나([started]와 다름)
         * 다른 회원으로 바뀌었으면 사본을 건드리지 않는다. 서버 쓰기는 이미 끝났으므로 호출자는 결과를 그대로 돌려준다
         */
        private suspend fun applyWrite(
            memberId: Long?,
            started: Long,
            block: suspend (Long) -> Unit,
        ) {
            if (memberId == null) return
            lock.withLock {
                if (signOutGeneration != started || currentMember.currentMemberId() != memberId) return
                block(memberId)
                generation++
            }
        }

        /**
         * 서버가 없다고 답한 루틴은 사본에서도 지운다. 같은 기기에서 다시 시작하지 못하게 하기 위해서다(D50).
         * 계약의 `WORKOUT_ROUTINE_NOT_FOUND`만 해당한다. 경로가 없는 서버의 맨 404는 루틴 삭제가 아니므로 사본을 지우지 않는다
         */
        private suspend fun <T> removingWhenNotFound(
            memberId: Long?,
            started: Long,
            id: Long,
            block: suspend () -> T,
        ): T =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == ROUTINE_NOT_FOUND) {
                    applyWrite(memberId, started) { dao.deleteById(it, id) }
                }
                throw e
            }

        private fun RoutineCacheEntity.toRoutineOrNull(): Routine? =
            runCatching { NetworkJson.decodeFromString<RoutineResponse>(payload).toRoutine() }.getOrNull()

        private fun RoutineResponse.toEntity(memberId: Long) =
            RoutineCacheEntity(id = id, memberId = memberId, payload = NetworkJson.encodeToString(this))

        private companion object {
            const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"
        }
    }

/** 계약에 부위가 늘면 컴파일되지 않게 `when`으로 옮긴다(리뷰 F5). 앱이 모르는 값을 건너뛰는 처리는 S15P31E101-518이 맡는다 */
private fun RecommendedExerciseResponse.BodyPart.toBodyPart() =
    when (this) {
        RecommendedExerciseResponse.BodyPart.LOWER_BODY -> BodyPart.LOWER_BODY
        RecommendedExerciseResponse.BodyPart.BACK -> BodyPart.BACK
        RecommendedExerciseResponse.BodyPart.CHEST -> BodyPart.CHEST
        RecommendedExerciseResponse.BodyPart.SHOULDER -> BodyPart.SHOULDER
        RecommendedExerciseResponse.BodyPart.ARM -> BodyPart.ARM
        RecommendedExerciseResponse.BodyPart.CORE -> BodyPart.CORE
        RecommendedExerciseResponse.BodyPart.CARDIO -> BodyPart.CARDIO
    }

/** 생성 DTO를 화면용 모델로 바꾼다. enum은 `when`이 빠짐없이 대응한다 */
private fun RoutineRecommendationResponse.toRecommendation() =
    RoutineRecommendation(
        style =
            when (style) {
                RoutineRecommendationResponse.Style.FULL_BODY -> WorkoutStyle.FULL_BODY
                RoutineRecommendationResponse.Style.SPLIT -> WorkoutStyle.SPLIT
            },
        healthGoal =
            when (healthGoal) {
                RoutineRecommendationResponse.HealthGoal.LOSE -> HealthGoal.LOSE
                RoutineRecommendationResponse.HealthGoal.MAINTAIN -> HealthGoal.MAINTAIN
                RoutineRecommendationResponse.HealthGoal.GAIN -> HealthGoal.GAIN
            },
        routines = routines.map { it.toRecommendedRoutine() },
    )

/** 규칙 추천과 AI 추천(S15P31E101-575)이 같은 루틴 모양을 쓴다 */
internal fun RecommendedRoutineResponse.toRecommendedRoutine() =
    RecommendedRoutine(
        key = key,
        name = name,
        timesPerWeek = timesPerWeek,
        exercises = exercises.map { RecommendedExercise(it.slot, it.exerciseId, it.nameKo, it.bodyPart.toBodyPart()) },
    )

/** 생성 DTO를 화면용 모델로 바꾼다. enum은 `when`이 빠짐없이 대응하므로 계약에 값이 추가되면 컴파일되지 않는다 */
private fun RoutineResponse.toRoutine() =
    Routine(
        id = id,
        name = name,
        exercises =
            exercises.map { exercise ->
                RoutineExercise(
                    routineExerciseId = exercise.routineExerciseId,
                    exerciseId = exercise.exerciseId,
                    sortOrder = exercise.sortOrder,
                    restSeconds = exercise.restSeconds,
                    recordType =
                        when (exercise.recordType) {
                            RoutineExerciseResponse.RecordType.WEIGHT_REPS -> RecordType.WEIGHT_REPS
                            RoutineExerciseResponse.RecordType.REPS -> RecordType.REPS
                            RoutineExerciseResponse.RecordType.DURATION -> RecordType.DURATION
                        },
                    weightType =
                        when (exercise.weightType) {
                            RoutineExerciseResponse.WeightType.EXTERNAL -> WeightType.EXTERNAL
                            RoutineExerciseResponse.WeightType.ADDITIONAL -> WeightType.ADDITIONAL
                            RoutineExerciseResponse.WeightType.ASSISTANCE -> WeightType.ASSISTANCE
                            RoutineExerciseResponse.WeightType.NONE -> WeightType.NONE
                        },
                    targets =
                        exercise.targets.map { target ->
                            SetTarget(
                                setNo = target.setNo,
                                weightKg = target.targetWeightKg,
                                reps = target.targetReps,
                                durationSeconds = target.targetDurationSeconds,
                            )
                        },
                )
            },
    )
