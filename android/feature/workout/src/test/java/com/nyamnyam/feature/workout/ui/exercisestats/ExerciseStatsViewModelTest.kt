package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.generated.model.PersonalRecordListResponse
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.model.ExerciseHistory
import com.nyamnyam.feature.workout.data.model.PerformedRecord
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

/**
 * 운동 고르기(W53)와 현재 PR(W56)의 무게 의미별 PR(D25·D26, Q-WORKOUT-25). 서버는 무게 의미와 관계없이 무거울수록 PR로 센다.
 * 일반 무게는 0kg PR을 빼고, 맨몸 추가는 0kg(맨몸)도 보이며, 보조 무게는 PR을 부르지도 보이지도 않는다
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExerciseStatsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun exercise(
        id: Long,
        name: String,
        weightType: WeightType,
    ) = SessionExercise(
        sortOrder = id.toInt(),
        originStartOrder = null,
        exerciseId = id,
        exerciseName = name,
        recordType = RecordType.WEIGHT_REPS,
        weightType = weightType,
        restSeconds = 90,
        skipped = false,
        sets =
            listOf(
                SessionSet(1, null, SetValues(BigDecimal("10"), 8), SetValues(BigDecimal("10"), 8), SetStatus.COMPLETED, null),
            ),
    )

    private val history =
        ExerciseHistory(
            listOf(
                PerformedRecord(
                    clientId = "a",
                    serverId = 30,
                    startedAt = Instant.parse("2026-11-10T10:00:00Z"),
                    endedAt = Instant.parse("2026-11-10T11:00:00Z"),
                    exercises =
                        listOf(
                            exercise(BENCH, "벤치프레스", WeightType.EXTERNAL),
                            exercise(DIPS, "딥스", WeightType.ADDITIONAL),
                            exercise(PULL_UP, "어시스트 풀업", WeightType.ASSISTANCE),
                        ),
                ),
            ),
            serverChecked = true,
        )

    private fun pr(
        reps: Int,
        kg: String,
        at: String,
    ) = PersonalRecordResponse(reps, BigDecimal(kg), PersonalRecordResponse.Kind.RECORD, at, 30)

    // 셋 모두 0kg PR이 가장 최근이다. 서버는 보조 무게도 무거울수록(쉬울수록) PR로 세어 돌려준다
    private val records =
        listOf(
            pr(12, "0", "2026-11-10T20:00:00+09:00"),
            pr(8, "10", "2026-11-03T20:00:00+09:00"),
        )

    private val calls = mutableListOf<Long>()
    private val personalRecords =
        PersonalRecordRepository { id ->
            calls += id
            PersonalRecordListResponse(id, "운동", records)
        }

    @Test
    fun pickRowsFollowWeightType() =
        runTest {
            val viewModel = ExercisePickViewModel({ history }, FakeExerciseCatalogRepository(), personalRecords)
            advanceUntilIdle()

            val rows =
                viewModel.uiState.value.rows
                    .associateBy { it.pick.exerciseId }
            // 일반 무게: 0kg PR을 빼고 남은 것 중 가장 최근
            assertEquals(8, rows.getValue(BENCH).pr?.reps)
            // 맨몸 추가: 0kg(맨몸) PR도 PR이라 가장 최근인 12회 맨몸
            assertEquals(12, rows.getValue(DIPS).pr?.reps)
            assertEquals(WeightType.ADDITIONAL, rows.getValue(DIPS).pick.weightType)
            // 보조 무게: PR을 부르지 않고 "—"
            assertNull(rows.getValue(PULL_UP).pr)
            assertTrue(rows.getValue(PULL_UP).prLoaded)
            assertEquals(listOf(BENCH, DIPS), calls.sorted())
        }

    @Test
    fun externalPrsDropZeroAndShowOneRepMax() =
        runTest {
            val state = stats(BENCH)

            assertEquals(WeightType.EXTERNAL, state.weightType)
            assertEquals(listOf(8), state.prs.records.map { it.reps })
            assertTrue(state.showsPr)
            assertTrue(state.showsOneRepMax)
        }

    @Test
    fun additionalPrsKeepBodyweightWithoutOneRepMax() =
        runTest {
            val state = stats(DIPS)

            assertEquals(WeightType.ADDITIONAL, state.weightType)
            assertEquals(listOf(8, 12), state.prs.records.map { it.reps })
            assertTrue(state.showsPr)
            assertFalse(state.showsOneRepMax)
        }

    @Test
    fun assistancePrsAreNotLoaded() =
        runTest {
            val state = stats(PULL_UP)

            assertEquals(WeightType.ASSISTANCE, state.weightType)
            assertFalse(state.showsPr)
            assertFalse(state.prs.isLoading)
            assertTrue(state.prs.records.isEmpty())
            assertTrue(calls.isEmpty())
        }

    private fun TestScope.stats(exerciseId: Long): ExerciseStatsUiState {
        val viewModel =
            ExerciseStatsViewModel(
                { history },
                FakeExerciseCatalogRepository(),
                personalRecords,
                SavedStateHandle(mapOf(ExerciseStatsNavigation.ARG_EXERCISE_ID to exerciseId)),
            )
        advanceUntilIdle()
        return viewModel.uiState.value
    }

    private companion object {
        const val BENCH = 1L
        const val DIPS = 2L
        const val PULL_UP = 3L
    }
}
