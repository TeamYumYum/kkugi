package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.RoutineCacheDao
import com.nyamnyam.core.database.RoutineCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.RoutineExerciseResponse
import com.nyamnyam.core.network.generated.model.RoutineResponse
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.toRequest
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/**
 * [RoutineRepository] 구현. 사본 한 행에 계약 `RoutineResponse`를 JSON으로 보관한다(플랜 S15P31E101-114 Q1).
 * 읽을 수 없는 행(계약이 바뀐 옛 사본)은 건너뛰고 다음 갱신이 덮어쓴다.
 *
 * 앱 전체에 하나다(Singleton). 홈 진입의 전체 조회와 편집 화면의 쓰기가 겹칠 때, 늦게 도착한 전체 조회가 그사이 성공한
 * 쓰기를 되살리지 않도록 쓰기 세대 번호로 가린다(리뷰 A, D50). 쓰기를 잠금으로 네트워크 뒤에 줄 세우지는 않는다.
 */
class DefaultRoutineRepository
    @Inject
    constructor(
        private val service: WorkoutService,
        private val dao: RoutineCacheDao,
    ) : RoutineRepository {
        /** 사본에 쓰기 결과를 반영할 때마다 올린다. 전체 조회는 시작 때 읽은 값과 다르면 응답을 버린다 */
        private val writeGeneration = AtomicInteger()

        override suspend fun getRoutines(): List<Routine> = dao.getAll().mapNotNull { it.toRoutineOrNull() }

        override suspend fun getRoutine(id: Long): Routine? = dao.getById(id)?.toRoutineOrNull()

        override suspend fun refreshRoutines() {
            val generation = writeGeneration.get()
            val items = apiCall({ service.listRoutines() }) { it.data }.items
            if (items.distinctBy { it.id }.size != items.size) {
                throw ApiException(status = null, code = ApiException.UNKNOWN, message = "같은 루틴이 두 번 왔다")
            }
            // 받는 동안 본인 쓰기가 사본을 바꿨으면 이 응답은 낡았다. 버리고 다음 갱신에 맡긴다
            if (writeGeneration.get() != generation) return
            dao.replaceAll(items.map { it.toEntity() })
        }

        override suspend fun createRoutine(draft: RoutineDraft): Routine {
            val response = apiCall({ service.createRoutine(draft.toRequest()) }) { it.data }
            dao.upsert(response.toEntity())
            writeGeneration.incrementAndGet()
            return response.toRoutine()
        }

        override suspend fun replaceRoutine(
            id: Long,
            draft: RoutineDraft,
        ): Routine {
            val response = removingWhenNotFound(id) { apiCall({ service.replaceRoutine(id, draft.toRequest()) }) { it.data } }
            dao.upsert(response.toEntity())
            writeGeneration.incrementAndGet()
            return response.toRoutine()
        }

        override suspend fun deleteRoutine(id: Long) {
            removingWhenNotFound(id) { apiCallUnit { service.deleteRoutine(id) } }
            dao.deleteById(id)
            writeGeneration.incrementAndGet()
        }

        /**
         * 서버가 없다고 답한 루틴은 사본에서도 지운다. 같은 기기에서 다시 시작하지 못하게 하기 위해서다(D50).
         * 계약의 `WORKOUT_ROUTINE_NOT_FOUND`만 해당한다. 경로가 없는 서버의 맨 404는 루틴 삭제가 아니므로 사본을 지우지 않는다
         */
        private suspend fun <T> removingWhenNotFound(
            id: Long,
            block: suspend () -> T,
        ): T =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.code == ROUTINE_NOT_FOUND) {
                    dao.deleteById(id)
                    writeGeneration.incrementAndGet()
                }
                throw e
            }

        private fun RoutineCacheEntity.toRoutineOrNull(): Routine? =
            runCatching { NetworkJson.decodeFromString<RoutineResponse>(payload).toRoutine() }.getOrNull()

        private fun RoutineResponse.toEntity() = RoutineCacheEntity(id = id, payload = NetworkJson.encodeToString(this))

        private companion object {
            const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"
        }
    }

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
