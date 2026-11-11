package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.database.WorkoutSessionEntity
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.DefaultWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionDao
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WorkoutRecordVolumeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun serverVolumeReachesScreenWithoutRecalculation() {
        val service = FakeRecordWorkoutService()
        service.detail = { FakeRecordWorkoutService.recordDetail(DETAIL_JSON) }
        val repository = DefaultWorkoutRecordRepository(FakeWorkoutSessionDao(), service) { 1L }
        val result = runBlocking { repository.getRecord("server", 9) } as WorkoutRecordDetail.Found
        // 응답의 600은 세트로 계산한 160과 다르므로 서버 값을 쓰는지 확인한다.
        assertEquals(600L, result.totalVolumeKg)
        val state = loadState(result)
        assertEquals(600L, state.totalVolumeKg)
        composeRule.setContent { GTheme { GWorkoutRecordDetailScreen(state) } }
        composeRule.onNodeWithText("600kg", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    private companion object {
        const val LOCAL_ID = "22222222-3333-4444-5555-666666666666"

        /** 폰에 저장된 기록 한 건. 완료 세트는 40kg × 4회 하나다 */
        fun localRow() =
            WorkoutSessionEntity(
                clientId = LOCAL_ID,
                memberId = 1,
                state = WorkoutSessionState.SAVED.name,
                startedAt = "2026-10-27T19:02:00+09:00",
                endedAt = "2026-10-27T20:07:00+09:00",
                routineId = null,
                scheduleId = null,
                scheduledDate = null,
                routineName = null,
                startExercises = "[]",
                performedExercises =
                    """[{"sortOrder":1,"originStartOrder":null,"exerciseId":42,""" +
                        """"exerciseName":"바벨 벤치프레스","recordType":"WEIGHT_REPS","weightType":"EXTERNAL",""" +
                        """"restSeconds":90,"skipped":false,"sets":[{"setNo":1,"originStartSetNo":null,""" +
                        """"target":{"weightKg":40,"reps":4,"durationSeconds":null},""" +
                        """"actual":{"weightKg":40,"reps":4,"durationSeconds":null},"status":"COMPLETED",""" +
                        """"completedAt":"2026-10-27T19:40:00+09:00"}]}]""",
                currentExerciseOrder = null,
                currentSetNo = null,
                restEndsAtEpochMillis = null,
                restExerciseOrder = null,
                restSetNo = null,
            )

        /**
         * 서버 상세 응답. 세트로 세면 40kg × 4회 = 160이라 응답의 600과 다르다.
         *
         * <p>폰 사본이 없을 때 서버 값을 그대로 쓰는지 보려고 일부러 어긋나게 뒀다.
         */
        const val DETAIL_JSON =
            """{"id":9,"clientUuid":"11111111-2222-3333-4444-555555555555","totalVolumeKg":600,""" +
                """"routineId":null,"routineName":null,"scheduleId":null,"scheduledDate":null,""" +
                """"startedAt":"2026-10-27T19:02:00+09:00","endedAt":"2026-10-27T20:07:00+09:00",""" +
                """"startExercises":[],"performedExercises":[""" +
                """{"sortOrder":1,"originStartOrder":null,"exerciseId":42,"exerciseName":"바벨 벤치프레스",""" +
                """"recordType":"WEIGHT_REPS","weightType":"EXTERNAL","restSeconds":90,"skipped":false,"sets":[""" +
                """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":40,"reps":4,"durationSeconds":null},""" +
                """"actual":{"weightKg":40,"reps":4,"durationSeconds":null},"status":"COMPLETED",""" +
                """"completedAt":"2026-10-27T19:40:00+09:00"}]}]}"""
    }

    /**
     * 폰 사본으로 읽는 기록에도 볼륨이 담기는지 본다.
     *
     * <p>기록 상세는 폰에 사본이 있으면 서버를 부르지 않는다. 그래서 서버 값만 쓰면 대부분의 기록에서
     * 볼륨이 빈다. 서버 경로만 보는 테스트로는 그 회귀를 잡지 못한다(리뷰 F1).
     */
    @Test
    fun localCopyAlsoCarriesVolume() {
        val service = FakeRecordWorkoutService()
        val dao = FakeWorkoutSessionDao()
        dao.rows[LOCAL_ID] = localRow()
        val repository = DefaultWorkoutRecordRepository(dao, service) { 1L }

        val result = runBlocking { repository.getRecord(LOCAL_ID, serverId = null) } as WorkoutRecordDetail.Found

        // 40kg × 4회 = 160. 서버를 부르지 않고 폰 세트로 센 값이다
        assertEquals(160L, result.totalVolumeKg)
        assertEquals(emptyList<Long>(), service.detailIds)
    }

    private fun loadState(result: WorkoutRecordDetail.Found): WorkoutRecordDetailUiState {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        return try {
            WorkoutRecordDetailViewModel(
                FakeWorkoutRecordRepository(detail = result),
                SavedStateHandle(
                    mapOf(
                        WorkoutRecordDetailNavigation.ARG_CLIENT_ID to "server",
                        WorkoutRecordDetailNavigation.ARG_SERVER_ID to 9L,
                    ),
                ),
                PersonalRecordRepository { error("사용하지 않는 조회") },
            ).uiState.value
        } finally {
            Dispatchers.resetMain()
        }
    }
}
