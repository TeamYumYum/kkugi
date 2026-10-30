package com.nyamnyam.feature.workout.data.upload

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.WorkoutSessionExerciseRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionSetRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionValuesRequest
import com.nyamnyam.feature.workout.data.DefaultWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionDao
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** 플랜 S15P31E101-100 T14. 보존한 세션이 업로드 계약으로 빠짐없이 옮겨지는지 본다 */
class WorkoutUploadRequestTest {
    private val repository = DefaultWorkoutSessionRepository(FakeWorkoutSessionDao(), FakeRecordWorkoutService()) { 1L }

    @Test
    fun carriesEveryPreservedField() =
        runTest {
            repository.start(STARTED)
            repository.updateActive(STARTED.copy(performedExercises = PERFORMED, position = SessionPosition(3, 1)))
            repository.finish(UUID_TEXT, ENDED)

            val request = repository.getUnsentSessions().single().toUploadRequest()

            assertEquals(EXPECTED, request)
            val json = NetworkJson.encodeToJsonElement(WorkoutSessionUploadRequest.serializer(), request).jsonObject
            assertTrue(json.keys.containsAll(listOf("clientUuid", "startedAt", "endedAt", "startExercises", "performedExercises")))
        }

    private companion object {
        const val UUID_TEXT = "0b6c2f7e-3f1a-4c55-9a51-5c2d2f1d9e10"
        val START: Instant = Instant.parse("2026-10-20T01:00:00Z")
        val ENDED: Instant = Instant.parse("2026-10-20T02:00:00.123456Z")

        val BENCH_START =
            SessionExercise(
                sortOrder = 1,
                originStartOrder = null,
                exerciseId = 10,
                exerciseName = "벤치프레스",
                recordType = RecordType.WEIGHT_REPS,
                weightType = WeightType.EXTERNAL,
                restSeconds = 90,
                skipped = false,
                sets =
                    listOf(1, 2).map {
                        SessionSet(it, null, SetValues(weightKg = BigDecimal("60.5"), reps = 8), null, SetStatus.PENDING, null)
                    },
            )
        val PULLUP_START =
            SessionExercise(
                sortOrder = 2,
                originStartOrder = null,
                exerciseId = 20,
                exerciseName = "어시스트 풀업",
                recordType = RecordType.WEIGHT_REPS,
                weightType = WeightType.ASSISTANCE,
                restSeconds = 60,
                skipped = false,
                sets = listOf(SessionSet(1, null, SetValues(weightKg = BigDecimal("20"), reps = 6), null, SetStatus.PENDING, null)),
            )

        val STARTED =
            WorkoutSession(
                clientId = UUID_TEXT,
                startedAt = START,
                source = SessionSource(routineId = 5, routineName = "상체 A", scheduleId = 9, scheduledDate = LocalDate.of(2026, 10, 20)),
                startExercises = listOf(BENCH_START, PULLUP_START),
                performedExercises = listOf(BENCH_START, PULLUP_START),
            )

        /** 완료·대기 세트, 건너뛴 종목, 추가한 시간 종목, 맨몸 추가 중량 종목과 횟수 종목(리뷰 E) */
        val PERFORMED =
            listOf(
                BENCH_START.copy(
                    originStartOrder = 1,
                    sets =
                        listOf(
                            SessionSet(
                                1,
                                1,
                                SetValues(BigDecimal("60.5"), 8),
                                SetValues(BigDecimal("62.5"), 7),
                                SetStatus.COMPLETED,
                                START.plusSeconds(120),
                            ),
                            SessionSet(2, 2, SetValues(BigDecimal("60.5"), 8), null, SetStatus.PENDING, null),
                        ),
                ),
                PULLUP_START.copy(
                    originStartOrder = 2,
                    skipped = true,
                    sets = listOf(SessionSet(1, 1, SetValues(BigDecimal("20"), 6), null, SetStatus.SKIPPED, null)),
                ),
                SessionExercise(
                    sortOrder = 3,
                    originStartOrder = null,
                    exerciseId = 30,
                    exerciseName = "플랭크",
                    recordType = RecordType.DURATION,
                    weightType = WeightType.NONE,
                    restSeconds = 0,
                    skipped = false,
                    sets =
                        listOf(
                            SessionSet(
                                1,
                                null,
                                SetValues(durationSeconds = 60),
                                SetValues(durationSeconds = 75),
                                SetStatus.COMPLETED,
                                ENDED,
                            ),
                        ),
                ),
                SessionExercise(
                    sortOrder = 4,
                    originStartOrder = null,
                    exerciseId = 40,
                    exerciseName = "중량 딥스",
                    recordType = RecordType.WEIGHT_REPS,
                    weightType = WeightType.ADDITIONAL,
                    restSeconds = 120,
                    skipped = false,
                    sets =
                        listOf(
                            SessionSet(
                                1,
                                null,
                                SetValues(BigDecimal("0"), 10),
                                SetValues(BigDecimal("0"), 12),
                                SetStatus.COMPLETED,
                                START.plusSeconds(1800),
                            ),
                        ),
                ),
                SessionExercise(
                    sortOrder = 5,
                    originStartOrder = null,
                    exerciseId = 50,
                    exerciseName = "푸시업",
                    recordType = RecordType.REPS,
                    weightType = WeightType.NONE,
                    restSeconds = 60,
                    skipped = false,
                    sets =
                        listOf(
                            SessionSet(1, null, SetValues(reps = 15), SetValues(reps = 20), SetStatus.COMPLETED, START.plusSeconds(2400)),
                        ),
                ),
            )

        private fun pending(
            setNo: Int,
            weight: String,
            reps: Int,
        ) = WorkoutSessionSetRequest(
            setNo = setNo,
            target = WorkoutSessionValuesRequest(weightKg = BigDecimal(weight), reps = reps),
            status = WorkoutSessionSetRequest.Status.PENDING,
        )

        private val BENCH_REQUEST =
            WorkoutSessionExerciseRequest(
                sortOrder = 1,
                exerciseId = 10,
                exerciseName = "벤치프레스",
                recordType = WorkoutSessionExerciseRequest.RecordType.WEIGHT_REPS,
                weightType = WorkoutSessionExerciseRequest.WeightType.EXTERNAL,
                restSeconds = 90,
                sets = listOf(pending(1, "60.5", 8), pending(2, "60.5", 8)),
                skipped = false,
            )
        private val PULLUP_REQUEST =
            WorkoutSessionExerciseRequest(
                sortOrder = 2,
                exerciseId = 20,
                exerciseName = "어시스트 풀업",
                recordType = WorkoutSessionExerciseRequest.RecordType.WEIGHT_REPS,
                weightType = WorkoutSessionExerciseRequest.WeightType.ASSISTANCE,
                restSeconds = 60,
                sets = listOf(pending(1, "20", 6)),
                skipped = false,
            )

        val EXPECTED =
            WorkoutSessionUploadRequest(
                clientUuid = UUID.fromString(UUID_TEXT),
                startedAt = "2026-10-20T10:00:00+09:00",
                endedAt = "2026-10-20T11:00:00.123456+09:00",
                startExercises = listOf(BENCH_REQUEST, PULLUP_REQUEST),
                performedExercises =
                    listOf(
                        BENCH_REQUEST.copy(
                            originStartOrder = 1,
                            sets =
                                listOf(
                                    WorkoutSessionSetRequest(
                                        setNo = 1,
                                        originStartSetNo = 1,
                                        target = WorkoutSessionValuesRequest(weightKg = BigDecimal("60.5"), reps = 8),
                                        actual = WorkoutSessionValuesRequest(weightKg = BigDecimal("62.5"), reps = 7),
                                        status = WorkoutSessionSetRequest.Status.COMPLETED,
                                        completedAt = "2026-10-20T10:02:00+09:00",
                                    ),
                                    pending(2, "60.5", 8).copy(originStartSetNo = 2),
                                ),
                        ),
                        PULLUP_REQUEST.copy(
                            originStartOrder = 2,
                            skipped = true,
                            sets = listOf(pending(1, "20", 6).copy(originStartSetNo = 1, status = WorkoutSessionSetRequest.Status.SKIPPED)),
                        ),
                        WorkoutSessionExerciseRequest(
                            sortOrder = 3,
                            exerciseId = 30,
                            exerciseName = "플랭크",
                            recordType = WorkoutSessionExerciseRequest.RecordType.DURATION,
                            weightType = WorkoutSessionExerciseRequest.WeightType.NONE,
                            restSeconds = 0,
                            sets =
                                listOf(
                                    WorkoutSessionSetRequest(
                                        setNo = 1,
                                        target = WorkoutSessionValuesRequest(durationSeconds = 60),
                                        actual = WorkoutSessionValuesRequest(durationSeconds = 75),
                                        status = WorkoutSessionSetRequest.Status.COMPLETED,
                                        completedAt = "2026-10-20T11:00:00.123456+09:00",
                                    ),
                                ),
                            skipped = false,
                        ),
                        WorkoutSessionExerciseRequest(
                            sortOrder = 4,
                            exerciseId = 40,
                            exerciseName = "중량 딥스",
                            recordType = WorkoutSessionExerciseRequest.RecordType.WEIGHT_REPS,
                            weightType = WorkoutSessionExerciseRequest.WeightType.ADDITIONAL,
                            restSeconds = 120,
                            sets =
                                listOf(
                                    WorkoutSessionSetRequest(
                                        setNo = 1,
                                        target = WorkoutSessionValuesRequest(weightKg = BigDecimal("0"), reps = 10),
                                        actual = WorkoutSessionValuesRequest(weightKg = BigDecimal("0"), reps = 12),
                                        status = WorkoutSessionSetRequest.Status.COMPLETED,
                                        completedAt = "2026-10-20T10:30:00+09:00",
                                    ),
                                ),
                            skipped = false,
                        ),
                        WorkoutSessionExerciseRequest(
                            sortOrder = 5,
                            exerciseId = 50,
                            exerciseName = "푸시업",
                            recordType = WorkoutSessionExerciseRequest.RecordType.REPS,
                            weightType = WorkoutSessionExerciseRequest.WeightType.NONE,
                            restSeconds = 60,
                            sets =
                                listOf(
                                    WorkoutSessionSetRequest(
                                        setNo = 1,
                                        target = WorkoutSessionValuesRequest(reps = 15),
                                        actual = WorkoutSessionValuesRequest(reps = 20),
                                        status = WorkoutSessionSetRequest.Status.COMPLETED,
                                        completedAt = "2026-10-20T10:40:00+09:00",
                                    ),
                                ),
                            skipped = false,
                        ),
                    ),
                routineId = 5,
                scheduleId = 9,
                scheduledDate = "2026-10-20",
                routineName = "상체 A",
            )
    }
}
