package com.nyamnyam.feature.workout.ui.routineeditor

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.ImeAction
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 무상태 [RoutineEditorScreen]을 [GTheme]로 감싸 Robolectric으로 그린다. 리뷰 B·C와 S15P31E101-491 T25의 테스트를
 * 시안 G 화면으로 옮겼고(S15P31E101-645), 같은 플랜의 T7·T8을 더했다. 테스트마다 setContent는 한 번이다.
 */
@RunWith(RobolectricTestRunner::class)
class RoutineEditorScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** 루틴으로 운동을 시작하는 곳은 운동 탭의 "오늘" 카드뿐이다. 기존 루틴을 고칠 때도 "바로 시작"이 없고 "저장하기"만 있다 */
    @Test
    fun existingRoutineHasNoStartButton() {
        setEditor(state(routineId = 5))

        composeRule.onAllNodesWithText("바로 시작").assertCountEquals(0)
        composeRule.onNodeWithText("저장하기").assertIsEnabled()
    }

    /** 리뷰 C. 중량 의미는 세트 목표 화면(W21)의 무게 칸 이름으로 구분한다(W21-2 메모의 "추가 무게") */
    @Test
    fun externalWeightShowsPlainUnit() = assertWeightUnit(WeightType.EXTERNAL, "무게")

    @Test
    fun additionalWeightShowsAdditionalUnit() = assertWeightUnit(WeightType.ADDITIONAL, "추가 무게")

    @Test
    fun assistanceWeightShowsAssistanceUnit() = assertWeightUnit(WeightType.ASSISTANCE, "보조 무게")

    /** 플랜 S15P31E101-491 T25. "최근 기록 불러오기"가 콜백을 한 번 부른다 */
    @Test
    fun loadRecentButtonCallsBack() {
        var loaded = 0
        setEditor(state(routineId = 5), onLoadRecent = { loaded++ })

        // 아래 단추 줄이 화면 위에 겹쳐 있어 누르기 대신 의미 동작으로 부른다
        composeRule.onNodeWithText("최근 기록 불러오기").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, loaded)
    }

    /** 플랜 S15P31E101-645 T7. 번호 붙은 종목과 요약, 종목마다 휴식을 보이고 반복 요일·루틴 단위 휴식·예상 시간은 숨긴다(W3′-1) */
    @Test
    fun listShowsNumberedExercisesAndEstimate() {
        val exercises =
            listOf(
                exerciseDraft(WeightType.EXTERNAL, sets = 3),
                RoutineExerciseDraft(52, 7, RecordType.DURATION, WeightType.NONE, "30", listOf(SetTargetDraft(durationSeconds = "45"))),
            )
        setEditor(state(routineId = 5, exercises = exercises))

        composeRule.onNodeWithText("01").assertExists()
        composeRule.onNodeWithText("02").assertExists()
        composeRule.onNodeWithText("바벨 벤치프레스").assertExists()
        composeRule.onNodeWithText("3세트 · 60kg × 8").assertExists()
        composeRule.onNodeWithText("1세트 · 45초").assertExists()
        composeRule.onNodeWithText("1분 30초").assertExists()
        composeRule.onNodeWithText("30초").assertExists()
        composeRule.onNodeWithText("예상 시간").assertDoesNotExist()
        composeRule.onNodeWithText("반복 요일").assertDoesNotExist()
        composeRule.onNodeWithText("세트 사이 휴식").assertDoesNotExist()
    }

    /** 플랜 S15P31E101-645 T8. 종목 줄을 누르면 그 순번으로 상세를 연다 */
    @Test
    fun tappingExerciseOpensDetail() {
        val opened = mutableListOf<Int>()
        setEditor(state(routineId = 5), onOpenExercise = { opened += it })

        composeRule.onNodeWithText("바벨 벤치프레스").performScrollTo().performClick()

        assertEquals(listOf(0), opened)
    }

    /** 플랜 S15P31E101-645 T15(리뷰 F4). 오류가 있는 종목은 줄 아래에 빨간 이유를 적고(W3′-2 메모), 세트 목표 화면에서는 그 칸의 오류 문구를 보인다 */
    @Test
    fun exerciseErrorShowsInListRow() {
        setEditor(state(routineId = 5).copy(errors = listOf(DraftError(DraftField.REPS, 0, 0))))

        composeRule.onNodeWithText("1세트: 1부터 999회 사이 정수예요.").assertExists()
        composeRule.onNodeWithText("1세트 · 60kg × 8").assertExists()
    }

    @Test
    fun exerciseErrorShowsFieldMessageInDetail() {
        setEditor(
            state(routineId = 5).copy(errors = listOf(DraftError(DraftField.REPS, 0, 0)), openedExerciseIndex = 0),
        )

        composeRule.onNodeWithText("1세트: 1부터 999회 사이 정수예요.").assertExists()
        composeRule.onNodeWithText("1세트: 0부터 1000kg, 소수 둘째 자리까지예요.").assertDoesNotExist()
    }

    /** 새 루틴 만들기(빈 루틴 편집). 제목은 "새 루틴", 삭제가 없고 일정은 저장한 뒤 넣는다 */
    @Test
    fun newRoutineShowsEmptyEditor() {
        setEditor(state(routineId = null, exercises = emptyList()).copy(draft = RoutineDraft()))

        composeRule.onNodeWithText("새 루틴").assertExists()
        composeRule.onNodeWithText("삭제").assertDoesNotExist()
        composeRule.onNodeWithText("저장한 뒤 넣을 수 있어요").assertExists()
        composeRule.onNodeWithText("종목 추가").assertExists()
        composeRule.onNodeWithText("최근 기록 불러오기").assertDoesNotExist()
        composeRule.onNodeWithText("저장하기").assertExists()
    }

    /** W3′-3. 연결이 없으면 띠로 알리고 저장·삭제를 막는다 */
    @Test
    fun offlineBlocksEditing() {
        setEditor(state(routineId = 5), isOnline = false)

        composeRule.onNodeWithText("인터넷에 연결되지 않았어요", substring = true).assertExists()
        composeRule.onNodeWithText("연결되면 저장할 수 있어요").assertIsNotEnabled()
        composeRule.onNodeWithText("삭제").assertIsNotEnabled()
    }

    /** W3′-2. 연결 문제로 저장하지 못하면 알림을 띄우고 단추가 "다시 저장하기"가 된다 */
    @Test
    fun saveFailureShowsRetry() {
        setEditor(state(routineId = 5).copy(notice = RoutineEditorNotice.CONNECTION))

        composeRule.onNodeWithText("저장하지 못했어요").assertExists()
        composeRule.onNodeWithText("연결이 불안정해요. 고친 내용은 이 화면에 그대로 있어요.").assertExists()
        composeRule.onNodeWithText("다시 저장하기").assertIsEnabled()
    }

    /** W21 시트. 편집 화면 위에 열리고 "완료"는 초안을 지키는 닫기(onBack)를 부른다. 열려 있는 동안 아래 편집 화면은 읽지 않는다 */
    @Test
    fun setTargetsSheetClosesWithDone() {
        var closed = 0
        setEditor(state(routineId = 5).copy(openedExerciseIndex = 0), onBack = { closed++ })

        composeRule.onNodeWithText("세트 사이 휴식").assertExists()
        composeRule.onNodeWithText("저장하기").assertDoesNotExist()
        composeRule.onNodeWithText("완료").performClick()

        assertEquals(1, closed)
    }

    /** W21 시트의 덮개를 누르면 같은 닫기를 부른다 */
    @Test
    fun setTargetsSheetClosesWithScrim() {
        var closed = 0
        setEditor(state(routineId = 5).copy(openedExerciseIndex = 0), onBack = { closed++ })

        val scrim = SemanticsMatcher("닫기 덮개") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "닫기" }
        composeRule.onNode(scrim).performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(1, closed)
    }

    /** 시트를 닫으면 편집 화면을 다시 읽는다 */
    @Test
    fun closedSheetShowsOverview() {
        setEditor(state(routineId = 5))

        composeRule.onNodeWithText("저장하기").assertExists()
        composeRule.onNodeWithText("완료").assertDoesNotExist()
    }

    /** 플랜 S15P31E101-677 T7. 시간 칸을 누르면 분·초 휠 시트가 열리고 "20분"을 골라 적용하면 1,200초가 들어간다 */
    @Test
    fun durationSheetQuickPicks() {
        val changes = mutableListOf<List<Any>>()
        val plank = RoutineExerciseDraft(52, 7, RecordType.DURATION, WeightType.NONE, "60", listOf(SetTargetDraft(durationSeconds = "45")))
        setEditor(
            state(routineId = 5, exercises = listOf(plank)).copy(openedExerciseIndex = 0),
            onTargetChanged = { e, s, f, v -> changes += listOf(e, s, f, v) },
        )

        composeRule.onNodeWithText("0:45").assertExists()
        composeRule.onNodeWithContentDescription("1세트 시간, 분과 초").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("1세트 시간").assertExists()
        composeRule.onNodeWithText("20분").performClick()
        composeRule.onNodeWithText("적용").performClick()

        assertEquals(listOf(listOf(0, 0, DraftField.DURATION, "1200")), changes)
    }

    /** 리뷰 F1. 0분 0초는 적용할 수 없고 이유를 보인다(D27 1초 이상) */
    @Test
    fun durationSheetBlocksZero() {
        val changes = mutableListOf<List<Any>>()
        val plank = RoutineExerciseDraft(52, 7, RecordType.DURATION, WeightType.NONE, "60", listOf(SetTargetDraft(durationSeconds = "")))
        setEditor(
            state(routineId = 5, exercises = listOf(plank)).copy(openedExerciseIndex = 0),
            onTargetChanged = { e, s, f, v -> changes += listOf(e, s, f, v) },
        )

        composeRule.onNodeWithContentDescription("1세트 시간, 분과 초").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("1초 이상으로 정해 주세요.").assertExists()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
        composeRule.onNodeWithText("10분").performClick()
        composeRule.onNodeWithText("1초 이상으로 정해 주세요.").assertDoesNotExist()
        composeRule.onNodeWithText("적용").performClick()

        assertEquals(listOf(listOf(0, 0, DraftField.DURATION, "600")), changes)
    }

    /** 플랜 S15P31E101-677 T8. 무게를 비운 세트가 있으면 0kg으로 저장된다고 알린다 */
    @Test
    fun blankWeightShowsZeroNotice() {
        val blank = RoutineExerciseDraft(51, 42, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, "90", listOf(SetTargetDraft("", "10")))
        setEditor(state(routineId = 5, exercises = listOf(blank)).copy(openedExerciseIndex = 0))

        composeRule.onNodeWithText("무게를 비운 세트는 0kg으로 저장돼요.").assertExists()
    }

    /** 무게를 모두 적었으면 안내가 없다 */
    @Test
    fun filledWeightHasNoZeroNotice() {
        setEditor(state(routineId = 5).copy(openedExerciseIndex = 0))

        composeRule.onNodeWithText("무게를 비운 세트는 0kg으로 저장돼요.").assertDoesNotExist()
    }

    @Test
    fun setSheetBlocksInvalidRepsBeforeRoutineSave() {
        val invalid =
            exerciseDraft(WeightType.EXTERNAL).copy(
                targets = listOf("0", "5.5", "99999").map { SetTargetDraft(weightKg = "60", reps = it) },
            )
        setEditor(state(routineId = 5, exercises = listOf(invalid)).copy(openedExerciseIndex = 0))

        (1..3).forEach { setNo ->
            composeRule.onNodeWithText("${setNo}세트: 1부터 999회 사이 정수예요.").assertExists()
        }
        composeRule.onNodeWithText("완료").assertIsNotEnabled()
    }

    @Test
    fun nameFieldUsesDoneAndRemovesPastedLineBreaks() {
        val changes = mutableListOf<String>()
        setEditor(state(routineId = 5), onNameChanged = { changes += it })

        composeRule.onNodeWithText("상체 A").assert(hasImeAction(ImeAction.Done)).performTextReplacement("테\r\n스트\u2028")

        assertEquals(listOf("테스트"), changes)
    }

    /** 50자를 넘는 글자는 들어가지 않고, 막힌 순간 이유를 보인다. 글자 수는 칸 끝에 보인다(S15P31E101-742) */
    @Test
    fun longNameIsCappedAndExplained() {
        val changes = mutableListOf<String>()
        setEditor(state(routineId = 5), onNameChanged = { changes += it })

        composeRule.onNodeWithText("상체 A").performTextReplacement("가".repeat(51))

        assertEquals("가".repeat(50), changes.last())
        composeRule.onNodeWithText("루틴 이름은 50자까지 쓸 수 있어요").assertExists()
        composeRule.onNodeWithText("4/50").assertExists()
    }

    private fun assertWeightUnit(
        weightType: WeightType,
        unit: String,
    ) {
        setEditor(
            state(routineId = 5, exercises = listOf(exerciseDraft(weightType))).copy(openedExerciseIndex = 0),
        )

        composeRule.onNodeWithText("세트 사이 휴식").assertExists()
        composeRule.onAllNodesWithText(unit, useUnmergedTree = true).assertCountEquals(1)
    }

    private fun setEditor(
        uiState: RoutineEditorUiState,
        onLoadRecent: () -> Unit = {},
        onOpenExercise: (Int) -> Unit = {},
        isOnline: Boolean = true,
        onBack: () -> Unit = {},
        onTargetChanged: (Int, Int, DraftField, String) -> Unit = { _, _, _, _ -> },
        onNameChanged: (String) -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                RoutineEditorScreen(
                    uiState = uiState,
                    onBack = onBack,
                    onNameChanged = onNameChanged,
                    onRestChanged = { _, _ -> },
                    onTargetChanged = onTargetChanged,
                    onAddSet = {},
                    onCopySet = { _, _ -> },
                    onRemoveSet = { _, _ -> },
                    onRemoveExercise = {},
                    onAddExercise = {},
                    onSave = {},
                    onDeleteRequested = {},
                    onDeleteDismissed = {},
                    onDeleteConfirmed = {},
                    onRetryLoad = {},
                    onLoadRecent = onLoadRecent,
                    onOpenExercise = onOpenExercise,
                    isOnline = isOnline,
                )
            }
        }
    }

    private fun state(
        routineId: Long?,
        exercises: List<RoutineExerciseDraft> = listOf(exerciseDraft(WeightType.EXTERNAL)),
    ) = RoutineEditorUiState(
        isNew = routineId == null,
        routineId = routineId,
        isLoading = false,
        catalog =
            mapOf(
                42L to
                    Exercise(42, "바벨 벤치프레스", "Bench Press", BodyPart.CHEST, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL),
                7L to Exercise(7, "플랭크", "Plank", BodyPart.CORE, Equipment.BODYWEIGHT, RecordType.DURATION, WeightType.NONE),
            ),
        draft = RoutineDraft(name = "상체 A", exercises = exercises),
    )

    private fun exerciseDraft(
        weightType: WeightType,
        sets: Int = 1,
    ) = RoutineExerciseDraft(51, 42, RecordType.WEIGHT_REPS, weightType, "90", List(sets) { SetTargetDraft("60", "8") })
}
