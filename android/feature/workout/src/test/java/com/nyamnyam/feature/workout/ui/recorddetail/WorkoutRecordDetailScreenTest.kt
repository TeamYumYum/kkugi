package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** 화면 설계 2 W9′-1·W9′-2·W9′a. 예정일과 실제 시각, 목표와 실제, 부분 수행·건너뜀, 고칠 수 없는 이유와 이동 */
@RunWith(RobolectricTestRunner::class)
class WorkoutRecordDetailScreenTest {
    @get:Rule val composeRule = createComposeRule()

    /** 머리: 날짜와 "저장됨" 칩, 루틴 이름, 예정일과 실제 수행 두 칸, 완료 세트·총 볼륨·새 기록. kcal은 없다 */
    @Test
    fun headerShowsScheduleAndPerformed() {
        show(pushDay())

        composeRule.onNodeWithText("10월 27일 화요일").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("저장됨").assertIsDisplayed()
        composeRule.onNodeWithText("푸시 데이").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("예정일 10월 27일 (화)").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("실제 수행 오후 7:02 – 7:54 · 52분").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("완료 세트 6 / 9").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("총 볼륨 1,850kg. 무게 운동 기준, 맨몸과 시간 종목 제외").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("새 기록 1개").assertIsDisplayed()
        composeRule.onAllNodesWithText("kcal", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    /** 세트마다 목표와 실제를 나란히 두고, 다르면 차이를 붙인다. 하지 않은 세트는 "건너뜀"이다 */
    @Test
    fun setRowsShowTargetActualAndDiff() {
        show(pushDay())

        composeRule.onNodeWithContentDescription("1세트, 목표 80 × 8, 80kg × 8회").assertExists()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("부분 수행 2/3"))
        composeRule.onNodeWithContentDescription("2세트, 목표 24 × 10, 26kg × 8회, +2kg −2회").assertExists()
        composeRule.onNodeWithContentDescription("3세트, 목표 24 × 10, 건너뜀").assertExists()
    }

    /** 새 PR을 세운 종목에만 "새 기록" 알약이 붙고, 통째로 건너뛴 종목은 목표만 적는다 */
    @Test
    fun badgesAndSkippedExercise() {
        show(pushDay())

        // 수치 칸의 "새 기록" 이름과 벤치프레스의 알약
        composeRule.onAllNodesWithText("새 기록", useUnmergedTree = true).assertCountEquals(2)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("덤벨 플라이"))
        composeRule.onNodeWithText("목표 2세트 · 12kg × 12회", useUnmergedTree = true).assertIsDisplayed()
    }

    /** 종목 이름 줄은 그 운동의 변화로, 맨 아래 "푸시 데이 편집하기"는 루틴 편집으로 간다 */
    @Test
    fun navigatesToExerciseAndRoutine() {
        var exercise: Long? = null
        var routine: Long? = null
        show(pushDay(), onOpenExercise = { exercise = it }, onOpenRoutine = { routine = it })

        composeRule.onNodeWithText("벤치프레스").performClick()
        assertEquals(1L, exercise)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("푸시 데이 편집하기"))
        composeRule.onNodeWithText("푸시 데이 편집하기").performClick()
        assertEquals(7L, routine)
    }

    /** T10: 맨 위 잠금 줄("왜요?")은 없고, 고칠 수 없다는 말과 이유는 맨 아래 카드에만 있다 */
    @Test
    fun lockOnlyAtBottom() {
        show(pushDay())

        composeRule.onAllNodesWithText("왜요?").assertCountEquals(0)
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("푸시 데이 편집하기"))
        composeRule.onAllNodesWithText("끝낸 운동은 고치거나 지울 수 없어요").assertCountEquals(1)
        composeRule.onNodeWithText("이 기록으로 주간 횟수와 스트릭을 판정해서", substring = true).assertIsDisplayed()
    }

    /** W9′a: 확인 필요 자유 운동은 거절 이유 카드, 목표 열 없이 실제만, 새 기록은 "—"이다 */
    @Test
    fun rejectedFreeWorkout() {
        val free =
            pushDay().session!!.copy(
                source = null,
                state = WorkoutSessionState.NEEDS_ATTENTION,
                rejectCode = "INVALID_INPUT",
                performedExercises = listOf(exercise(1, 1, "레그 프레스", listOf(done(1, "60", 12, "60", 12)))),
            )
        show(WorkoutRecordDetailUiState(isLoading = false, session = free, totalVolumeKg = 720))

        composeRule.onNodeWithText("서버에 올리지 못했어요").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("확인 필요").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("예정일 일정 없음").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("새 기록 —").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("자유 운동이라 목표 없이 실제 값만 있어요"))
        composeRule.onNodeWithText("자유 운동이라 목표 없이 실제 값만 있어요").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("1세트, 60kg × 12회").assertExists()
        composeRule.onAllNodesWithText("끝낸 운동은 고치거나 지울 수 없어요").assertCountEquals(0)
    }

    /** 자유 운동의 세트 목표는 입력 시작값(0kg × 10회)이라, 5kg × 10회를 해도 "+5kg" 같은 차이를 붙이지 않는다 */
    @Test
    fun freeWorkoutShowsNoDiff() {
        val free =
            pushDay().session!!.copy(
                source = null,
                performedExercises = listOf(exercise(1, 1, "레그 프레스", listOf(done(1, "0", 10, "5", 10)))),
            )
        show(WorkoutRecordDetailUiState(isLoading = false, session = free, totalVolumeKg = 50))

        composeRule.onNodeWithContentDescription("1세트, 5kg × 10회").assertExists()
        composeRule.onAllNodesWithText("+5kg", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    private fun show(
        state: WorkoutRecordDetailUiState,
        onOpenExercise: (Long) -> Unit = {},
        onOpenRoutine: (Long) -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme { WorkoutRecordDetailScreen(state, onOpenExercise = onOpenExercise, onOpenRoutine = onOpenRoutine) }
        }
    }

    private fun pushDay(): WorkoutRecordDetailUiState {
        val bench = exercise(1, 1, "벤치프레스", listOf(done(1, "80", 8, "80", 8), done(2, "80", 8, "80", 8), done(3, "82.5", 8, "82.5", 8)))
        val incline =
            exercise(
                2,
                2,
                "인클라인 덤벨 프레스",
                listOf(done(1, "24", 10, "24", 10), done(2, "24", 10, "26", 8), skipped(3, "24", 10)),
                skipped = true,
            )
        val fly = exercise(3, 3, "덤벨 플라이", listOf(skipped(1, "12", 12), skipped(2, "12", 12)), skipped = true)
        val dips =
            SessionExercise(
                4,
                4,
                4,
                "딥스",
                RecordType.REPS,
                WeightType.NONE,
                90,
                false,
                listOf(SessionSet(1, 1, SetValues(reps = 10), SetValues(reps = 10), SetStatus.COMPLETED, null)),
            )
        val session =
            WorkoutSession(
                clientId = "push",
                startedAt = Instant.parse("2026-10-27T10:02:00Z"),
                source = SessionSource(7, "푸시 데이", scheduledDate = LocalDate.parse("2026-10-27")),
                startExercises = emptyList(),
                performedExercises = listOf(bench, incline, fly, dips),
                state = WorkoutSessionState.SAVED,
                endedAt = Instant.parse("2026-10-27T10:54:00Z"),
            )
        return WorkoutRecordDetailUiState(isLoading = false, session = session, totalVolumeKg = 1850, newRecordExerciseIds = setOf(1L))
    }

    private fun exercise(
        order: Int,
        id: Long,
        name: String,
        sets: List<SessionSet>,
        skipped: Boolean = false,
    ) = SessionExercise(order, order, id, name, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, 90, skipped, sets)

    private fun done(
        setNo: Int,
        targetKg: String,
        targetReps: Int,
        kg: String,
        reps: Int,
    ) = SessionSet(
        setNo,
        setNo,
        SetValues(BigDecimal(targetKg), targetReps),
        SetValues(BigDecimal(kg), reps),
        SetStatus.COMPLETED,
        Instant.EPOCH,
    )

    private fun skipped(
        setNo: Int,
        targetKg: String,
        targetReps: Int,
    ) = SessionSet(setNo, setNo, SetValues(BigDecimal(targetKg), targetReps), null, SetStatus.SKIPPED, null)
}
