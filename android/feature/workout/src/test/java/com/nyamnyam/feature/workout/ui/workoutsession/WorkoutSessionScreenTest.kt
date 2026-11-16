package com.nyamnyam.feature.workout.ui.workoutsession

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.designsystem.g.GTheme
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
import com.nyamnyam.feature.workout.data.rest.RestEndNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import java.math.BigDecimal
import java.time.Instant

/** 플랜 S15P31E101-642와 시안 2판(W5′·W6′·W28·W30-W32)의 화면 인수 테스트. 상태와 콜백으로 확인한다 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp")
class WorkoutSessionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-11-02T06:00:00Z")
    private val calls = mutableListOf<String>()
    private val actions =
        WorkoutSessionActions(
            onInputChanged = { field, text -> calls += "input $field $text" },
            onWeightStep = { calls += "step ${it.toPlainString()}" },
            onCompleteSet = { calls += "complete ${it.exerciseOrder}-${it.setNo}" },
            onRemoveSet = { calls += "remove ${it.exerciseOrder}-${it.setNo}" },
            onAddSet = { calls += "addSet $it" },
            onViewExercise = { calls += "view $it" },
            onExerciseList = { calls += "list $it" },
            onExerciseDoneShown = { calls += "doneShown" },
            onBack = { calls += "collapse" },
            onSetSelected = { calls += "select ${it.exerciseOrder}-${it.setNo}" },
            onUncomplete = { calls += "uncomplete ${it.exerciseOrder}-${it.setNo}" },
            onEditSave = { calls += "editSave" },
            onRestExtend = { calls += "rest +30" },
            onRestUndo = { calls += "restUndo" },
            onRestSkip = { calls += "restSkip" },
            onRestEndedDismiss = { calls += "restEndedDismiss" },
            onRestAlertPermission = { calls += "permission" },
            onSkipExercise = { calls += "skip $it" },
            onSkipConfirm = { calls += "skipConfirm" },
            onUnskipExercise = { calls += "unskip $it" },
            onFinishRequest = { calls += "finish" },
            onEndTimePicker = { calls += "picker $it" },
            onEndTimeSelected = { calls += "endTime $it" },
            onEndTimeFinish = { calls += "endTimeFinish" },
            onFinishDismiss = { calls += "finishDismiss" },
            onFinishConfirm = { calls += "finishConfirm" },
            onDiscardRequest = { calls += "discard" },
            onCancelConfirm = { calls += "cancelConfirm" },
        )

    /** T1·T4. 지금 세트 카드에 지난 기록과 차이가 늘 보이고, 하단 "N세트 완료" 한 번으로 그 세트를 완료한다. 앱바는 경과 시간을 글로 보인다(W5′-1) */
    @Test
    fun currentSet_showsPreviousAndCompletesInOneTap() {
        show(state(previous = mapOf(42L to previousBench())))

        composeRule.onNodeWithText("상체 A · 운동 10분째").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2 종목").assertIsDisplayed()
        composeRule.onNodeWithText("지난번 57.5kg × 8회").assertIsDisplayed()
        composeRule.onNodeWithText("+2.5kg").assertIsDisplayed()
        composeRule.onNodeWithText("2세트 완료").assertIsDisplayed().performClick()

        assertEquals(listOf("complete 1-2"), calls)
    }

    /**
     * W5′-1 그림. 휠은 `.r2 .inbox`의 높이 104이고 머리줄과 단위 단추 사이에 놓인다.
     * 무게 × 횟수 묶음은 카드 가운데에, 칸 폭 단추는 카드 오른쪽 끝에 붙는다(`.r2seg` margin-left:auto)
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun currentSet_wheelCenteredAndStepsRight() {
        show(state().copy(input = SetInput("0", "10")))

        val weightNode = composeRule.onNodeWithContentDescription("무게").fetchSemanticsNode()
        val rowsHeight = weightNode.size.height / composeRule.density.density
        assertTrue("휠 높이 $rowsHeight", rowsHeight >= 1.2f * 104f * 0.99f)
        val weight = composeRule.onNodeWithContentDescription("무게").getBoundsInRoot()
        val reps = composeRule.onNodeWithContentDescription("횟수").getBoundsInRoot()
        val header = composeRule.onNodeWithText("세트").getBoundsInRoot()
        val segment = composeRule.onNodeWithText("2.5kg").getBoundsInRoot()
        assertTrue("휠은 머리줄 아래에 있다", weight.top >= header.bottom && reps.top >= header.bottom)
        assertTrue("휠은 단위 단추 위에 있다", weight.bottom <= segment.top && reps.bottom <= segment.top)
        val repsUnit = composeRule.onNodeWithText("회").getBoundsInRoot()
        val groupCenter = (weight.left + repsUnit.right).value / 2
        // 카드와 하단 버튼은 같은 좌우 여백 안에 있으므로 하단 버튼의 가운데가 카드 가운데다. 경계는 모두 G 배율 안의 dp다
        val done = composeRule.onNodeWithText("2세트 완료").getBoundsInRoot()
        val screenCenter = (done.left + done.right).value / 2
        assertEquals("휠 묶음 가운데", screenCenter, groupCenter, 5f)
        val segmentRight =
            composeRule
                .onNodeWithText("10kg")
                .getBoundsInRoot()
                .right.value
        val segmentLeft =
            composeRule
                .onNodeWithText("1.25kg")
                .getBoundsInRoot()
                .left.value
        assertTrue("단위 단추는 오른쪽에 붙는다", segmentLeft > weight.left.value && segmentRight > done.right.value - 30f)
    }

    /** W5′-1 메모. 휠 가운데 숫자를 누르면 세트 값 키패드가 열리고, 친 값을 "적용"하면 그 칸에 넣는다 */
    @Test
    fun wheelCenter_opensKeypadAndApplies() {
        show(state())

        composeRule.onNode(hasClickLabel("횟수 직접 입력")).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithText("2세트 횟수").assertIsDisplayed()
        composeRule.onNode(keypadKey("1")).performClick()
        composeRule.onNode(keypadKey("2")).performClick()
        composeRule.onNodeWithText("적용").performClick()

        assertEquals(listOf("input REPS 12"), calls)
    }

    /** 세트 값 키패드는 범위 밖 값이면 이유를 적고 "적용"을 끈다 */
    @Test
    fun keypad_outOfRangeDisablesApply() {
        show(state())

        composeRule.onNode(hasClickLabel("횟수 직접 입력")).performSemanticsAction(SemanticsActions.OnClick)
        listOf("1", "0", "0", "0").forEach { composeRule.onNode(keypadKey(it)).performClick() }

        composeRule.onNodeWithText("1회부터 999회까지 적을 수 있어요").assertIsDisplayed()
        composeRule.onNodeWithText("적용").assertIsNotEnabled()
    }

    /** T2. 휠을 한 칸 굴리면(보조기술 작업) 그 값으로 입력을 바꾼다. 무게는 지금 폭(2.5kg) 칸, 횟수는 1회 칸이다 */
    @Test
    fun wheel_changesWeightAndReps() {
        show(state())

        composeRule.onNodeWithContentDescription("무게").performSemanticsAction(SemanticsActions.SetProgress) { it(25f) }
        composeRule.onNodeWithContentDescription("횟수").performSemanticsAction(SemanticsActions.SetProgress) { it(8f) }

        assertEquals(listOf("input WEIGHT 62.5", "input REPS 9"), calls)
    }

    /** T3. 나눔 단추로 무게 칸 폭을 고른다. 고른 폭이면 휠 값이 그 칸으로 바뀐다 */
    @Test
    fun weightStep_segmentSelectsStepAndChangesWheel() {
        var uiState by mutableStateOf(state())
        composeRule.setContent { GTheme { WorkoutSessionScreen(uiState, now, RestAlertPermission.GRANTED, actions) } }

        // S15P31E101-705: 칩이 무게 증감 단위라는 이름표가 있다
        composeRule.onNodeWithText("무게 단위").assertIsDisplayed()
        composeRule.onNodeWithText("5kg").performClick()
        assertEquals(listOf("step 5"), calls)

        uiState = uiState.copy(weightStep = BigDecimal("5"))
        composeRule.onNodeWithContentDescription("무게").performSemanticsAction(SemanticsActions.SetProgress) { it(13f) }
        assertEquals("input WEIGHT 65", calls.last())
    }

    /** T6. 끝난 세트 줄을 왼쪽으로 밀면 휴지통이 드러나고 누르면 지운다. 지금 세트 카드는 밀리지 않는다 */
    @Test
    fun swipeRow_revealsDeleteForRowsOnly() {
        show(state())

        composeRule.onNodeWithText("62.5kg × 7회").performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("1세트 지우기").performClick()

        assertEquals(listOf("remove 1-1"), calls)
        composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions).and(hasDeleteFor(2))).assertDoesNotExist()
    }

    /** T6(리뷰 F2). 건너뛴 종목의 끝난 세트 줄에는 밀어 지우기와 지우기 작업이 없다. 모델이 건너뛴 종목의 세트 지우기를 거절하기 때문이다 */
    @Test
    fun skippedExercise_rowsHaveNoDelete() {
        val skippedBench =
            bench(SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.SKIPPED).copy(skipped = true)
        show(state(session(listOf(skippedBench, plank()), SessionPosition(2, 1))).copy(viewedExercise = 1))

        composeRule.onNodeWithText("바벨 벤치프레스").assertIsDisplayed()
        composeRule.onNode(hasDeleteFor(1)).assertDoesNotExist()
        composeRule.onNode(hasDeleteFor(2)).assertDoesNotExist()
        composeRule.onAllNodesWithText("62.5kg × 7회")[0].performTouchInput { swipeLeft() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("1세트 지우기").assertDoesNotExist()
        assertTrue(calls.none { it.startsWith("remove") })
    }

    /** T6. 건너뛴 세트는 목록에서 빠지고 아래 세트의 번호가 당겨진다. 하단 버튼도 보이는 번호를 쓴다 */
    @Test
    fun skippedSet_hiddenAndRenumbered() {
        val bench = bench(SetStatus.SKIPPED, SetStatus.COMPLETED, SetStatus.PENDING)
        show(state(session(listOf(bench, plank()), SessionPosition(1, 3))))

        composeRule.onNodeWithText("2세트 완료").assertIsDisplayed()
        composeRule.onNodeWithText("62.5kg × 7회").assertIsDisplayed()
        composeRule.onNodeWithText("3세트 완료").assertDoesNotExist()
    }

    /** T5·T11(W11). 세트 추가는 보이는 종목에 더하고, 새 줄을 표시한다 */
    @Test
    fun addSet_addsToShownExercise() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING)
        show(state(session(listOf(bench, plank()), SessionPosition(1, 2))).copy(addedSet = SessionPosition(1, 3)))

        composeRule.onNodeWithText("세트 추가").performScrollTo().performClick()

        assertEquals(listOf("addSet 1"), calls)
    }

    /** T5(S15P31E101-515). 다른 종목을 보는 중에는 세트 완료 대신 지금 종목으로 돌아가기만 둔다 */
    @Test
    fun viewingOtherExercise_hidesCompleteSet() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.COMPLETED)
        show(state(session(listOf(bench, plank()), SessionPosition(2, 1))).copy(viewedExercise = 1))

        composeRule.onNodeWithText("바벨 벤치프레스").assertIsDisplayed()
        composeRule.onNodeWithText("1세트 완료").assertDoesNotExist()
        composeRule.onNodeWithText("지금 종목으로").performClick()

        assertEquals(listOf("view null"), calls)
    }

    /** T7(W13). 종목을 마친 알림을 띄우고 띄웠다고 알린다. 화면은 다음 종목을 보인다 */
    @Test
    fun exerciseDone_showsToastOnce() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.COMPLETED)
        composeRule.mainClock.autoAdvance = false
        show(state(session(listOf(bench, plank()), SessionPosition(2, 1))).copy(exerciseDone = ExerciseDone(0, "바벨 벤치프레스", 3)))
        composeRule.mainClock.advanceTimeBy(500)

        composeRule.onNodeWithText("바벨 벤치프레스 3세트를 마쳤어요", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2 / 2 종목").assertIsDisplayed()
        composeRule.onNodeWithText("플랭크").assertIsDisplayed()
        assertEquals(listOf("doneShown"), calls)
    }

    /** W5′-1. 앱바 왼쪽 ⌄는 화면만 접고, 오른쪽 "끝내기"는 끝내기 요청을 보낸다 */
    @Test
    fun appBar_collapseAndFinish() {
        show(state())

        composeRule.onNodeWithContentDescription("운동 화면 접기").performClick()
        composeRule.onNodeWithText("끝내기").performClick()

        assertEquals(listOf("collapse", "finish"), calls)
    }

    /** W5′-2. 끝낸 세트 줄을 누르면 고치기를 요청하고, 고치기 창은 그 세트의 값과 저장·완료 취소를 보인다 */
    @Test
    fun doneRow_opensEditSheet() {
        show(state())
        composeRule.onNodeWithText("62.5kg × 7회").performClick()
        assertEquals(listOf("select 1-1"), calls)
        calls.clear()

        show(state().copy(editingSet = SetEdit(SessionPosition(1, 1), SetInput("62.5", "7"))), reset = false)

        composeRule.onNodeWithText("1세트 고치기").assertIsDisplayed()
        composeRule.onNodeWithText("운동을 끝낸 뒤에는 기록을 고칠 수 없어요.").assertExists()
        composeRule.onNodeWithText("저장").performScrollTo().performClick()
        composeRule.onNodeWithText("완료 취소").performScrollTo().performClick()
        assertEquals(listOf("editSave", "uncomplete 1-1"), calls)
    }

    /** W5′b. "종목 목록"은 시트를 열고, 시트는 진행 세트 수·지금 표시·건너뛰기·운동 취소를 보인다 */
    @Test
    fun exerciseList_showsProgressSkipAndCancel() {
        show(state())
        composeRule.onNodeWithText("종목 목록").performClick()
        assertEquals(listOf("list true"), calls)
        calls.clear()

        show(state().copy(exerciseList = true), reset = false)

        composeRule.onNodeWithText("종목 2개").assertIsDisplayed()
        composeRule.onNodeWithText("끝낸 세트 1 / 4").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 3세트").assertIsDisplayed()
        composeRule.onNodeWithText("· 지금").assertIsDisplayed()
        composeRule.onNodeWithText("건너뛰기").performClick()
        composeRule.onNodeWithText("플랭크").performClick()
        composeRule.onNodeWithText("운동 취소 · 기록 버리기").performScrollTo().performClick()
        assertEquals(listOf("skip 1", "view 2", "discard"), calls)
    }

    /** W5′-4. 끝낸 세트가 있는 종목의 건너뛰기 확인은 남는 세트와 다음 종목을 적는다 */
    @Test
    fun skipConfirm_showsCountsAndNext() {
        show(state().copy(skipConfirm = 1))

        composeRule.onNodeWithText("바벨 벤치프레스를 건너뛸까요?").assertIsDisplayed()
        composeRule
            .onNodeWithText("끝낸 1세트는 기록에 남고, 남은 2세트만 건너뛰어요. 다음은 플랭크예요.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("취소").assertIsDisplayed()
        composeRule.onNodeWithText("건너뛰기").performClick()
        assertEquals(listOf("skipConfirm"), calls)
    }

    /** 운동을 시작한 첫 1분에도 앱바는 "운동 0분째"가 아니라 "운동 1분째"다. 운동 탭 카드와 같은 규칙이다 */
    @Test
    fun title_firstMinuteShowsOneMinute() {
        val base = state()
        show(base.copy(session = base.session!!.copy(startedAt = now.minusSeconds(20))))

        composeRule.onNodeWithText("상체 A · 운동 1분째").assertIsDisplayed()
    }

    /** W31. 1분이 안 된 운동의 끝내기 단추는 "0분" 대신 "1분 미만"이다 */
    @Test
    fun finishReview_underMinuteDuration() {
        val base = state()
        show(
            base.copy(
                session = base.session!!.copy(startedAt = now.minusSeconds(30)),
                finishSheet = FinishSheet(openedAt = now, endedAt = now),
            ),
        )

        composeRule.onNodeWithText("운동 끝내기 · 1분 미만").assertIsDisplayed()
    }

    /** W5′-4. 끝낸 세트 없이 건너뛴 종목은 되돌리기가 있는 알림을 띄운다 */
    @Test
    fun skippedToast_offersUndo() {
        show(state().copy(toast = SessionToast.Skipped(3, 2, "플랭크")))

        composeRule.onNodeWithText("플랭크 종목을 건너뛰었어요.").assertIsDisplayed()
        composeRule.onNodeWithText("되돌리기").performClick()
        assertEquals(listOf("unskip 2"), calls)
    }

    /** W28·W30. 기록을 버리는 확인은 빨간 "기록 버리기"와 끝낸 세트 수를, 끝낸 세트가 없는 끝내기는 "그냥 끝내기"를 보인다 */
    @Test
    fun cancelDialogs_useNewWording() {
        var dialog by mutableStateOf(CancelDialog.DISCARD)
        composeRule.setContent {
            GTheme { WorkoutSessionScreen(state().copy(cancelDialog = dialog), now, RestAlertPermission.GRANTED, actions) }
        }

        composeRule.onNodeWithText("운동을 취소할까요?").assertIsDisplayed()
        composeRule
            .onNodeWithText("끝낸 1세트를 포함해 이 운동의 기록이 모두 사라지고 되돌릴 수 없어요. 기록을 남기려면 위의 \"끝내기\"를 눌러 주세요.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("기록 버리기").performClick()

        dialog = CancelDialog.EMPTY
        composeRule.onNodeWithText("끝낸 세트가 없어 저장되지 않아요").assertIsDisplayed()
        composeRule.onNodeWithText("이대로 끝내면 이 운동은 기록에 남지 않고 취소돼요.").assertIsDisplayed()
        composeRule.onNodeWithText("그냥 끝내기").performClick()
        assertEquals(listOf("cancelConfirm", "cancelConfirm"), calls)
    }

    /**
     * W31. 끝내기 전 확인은 종목마다 상태 표시와 세트 값 요약을 한 줄로 보이고, 끝난 시각과 앞당기기, 운동 시간을 적은 끝내기 단추를 보인다.
     * 종목 줄을 누르면 끝낸 세트가 펼쳐지고 세트를 누르면 고치기를 요청한다
     */
    @Test
    fun finishReview_showsSummaryAndActions() {
        show(state().copy(finishSheet = FinishSheet(openedAt = now, endedAt = now)))

        composeRule.onNodeWithText("부분 수행").assertIsDisplayed()
        composeRule.onNodeWithText("안 함").assertIsDisplayed()
        composeRule.onNodeWithText("건너뜀").assertDoesNotExist()
        composeRule.onNodeWithText("62.5×7 · 2세트 남음").assertIsDisplayed()
        composeRule.onNodeWithText("끝낸 세트 ").assertIsDisplayed()
        composeRule.onNodeWithText(" / 4").assertIsDisplayed()
        composeRule.onNodeWithText("지금").assertIsDisplayed()
        composeRule.onNodeWithText("62.5kg × 7회").assertDoesNotExist()
        composeRule.onNodeWithText("바벨 벤치프레스").performClick()
        composeRule.onNodeWithText("62.5kg × 7회").performClick()
        composeRule.onNodeWithText("앞당기기").performClick()
        composeRule.onNodeWithText("운동 끝내기 · 10분").performClick()
        composeRule.onNodeWithContentDescription("뒤로").performClick()
        composeRule.onNodeWithText("2세트 완료").assertDoesNotExist()

        assertEquals(listOf("select 1-1", "picker true", "finishConfirm", "finishDismiss"), calls)
    }

    /** 세트 완료 연타가 막 나타난 "운동 끝내기"로 넘어오지 않는다. 조용한 시간이 지난 뒤 한 번 누르면 받는다(S15P31E101-700) */
    @Test
    fun finishButton_ignoresTapsRightAfterAppearing() {
        composeRule.mainClock.autoAdvance = false
        show(state(session(listOf(bench(SetStatus.COMPLETED)), SessionPosition(1, 1))))
        composeRule.mainClock.advanceTimeByFrame()

        repeat(3) { composeRule.onNodeWithText("운동 끝내기").performClick() }
        assertEquals(emptyList<String>(), calls)

        composeRule.mainClock.advanceTimeBy(QUIET_CLICK_MILLIS + 100)
        composeRule.onNodeWithText("운동 끝내기").performClick()
        assertEquals(listOf("finish"), calls)
    }

    /** 끝내기 확인은 누름이 이어지는 동안 확정하지 않고, 누름이 멈춘 뒤에 누르면 한 번 확정한다(S15P31E101-700) */
    @Test
    fun finishConfirm_ignoresTapsWhileMashing() {
        composeRule.mainClock.autoAdvance = false
        show(state().copy(finishSheet = FinishSheet(openedAt = now, endedAt = now)))
        composeRule.mainClock.advanceTimeByFrame()

        repeat(5) {
            composeRule.onNodeWithText("운동 끝내기 · 10분").performClick()
            composeRule.mainClock.advanceTimeBy(300)
        }
        assertEquals(emptyList<String>(), calls)

        composeRule.mainClock.advanceTimeBy(QUIET_CLICK_MILLIS + 100)
        composeRule.onNodeWithText("운동 끝내기 · 10분").performClick()
        assertEquals(listOf("finishConfirm"), calls)
    }

    /**
     * W31. 회원이 종목 건너뛰기로 건너뛴 세트는 "건너뜀"이고, 아직 하지 않은 세트는 "남음"·"안 함"이다.
     * 끝낸 세트가 없는 종목도 건너뛰었으면 "건너뜀", 그냥 하지 않았으면 회색 "안 함"이다
     */
    @Test
    fun finishReview_separatesSkippedFromNotDone() {
        val skippedBench = bench(SetStatus.COMPLETED, SetStatus.SKIPPED, SetStatus.SKIPPED).copy(skipped = true)
        val skippedPlank =
            plank().copy(skipped = true, sets = plank().sets.map { it.copy(status = SetStatus.SKIPPED) })
        show(
            state(session(listOf(skippedBench, skippedPlank), SessionPosition(1, 1)))
                .copy(finishSheet = FinishSheet(openedAt = now, endedAt = now)),
        )

        composeRule.onNodeWithText("부분 수행").assertIsDisplayed()
        composeRule.onNodeWithText("62.5×7 · 2세트 건너뜀").assertIsDisplayed()
        composeRule.onNodeWithText("건너뜀").assertIsDisplayed()
        composeRule.onNodeWithText("안 함").assertDoesNotExist()
    }

    /** W31. 아직 하지 않은 세트와 건너뛴 세트를 따로 센다. 건너뛰지 않은 종목에서 지운 세트는 어느 쪽에도 들지 않는다 */
    @Test
    fun reviewRemainder_countsPendingAndSkippedSeparately() {
        assertEquals(
            ReviewRemainder(pending = 2, skipped = 0),
            bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING).reviewRemainder(),
        )
        assertEquals(
            ReviewRemainder(pending = 1, skipped = 0),
            bench(SetStatus.COMPLETED, SetStatus.SKIPPED, SetStatus.PENDING).reviewRemainder(),
        )
        assertEquals(
            ReviewRemainder(pending = 0, skipped = 2),
            bench(SetStatus.COMPLETED, SetStatus.SKIPPED, SetStatus.SKIPPED).copy(skipped = true).reviewRemainder(),
        )
    }

    /** W32. 끝난 시각 창은 고를 수 있는 범위를 먼저 적고, 휠로 고른 시각을 알리며, 고른 시각으로 끝낸다 */
    @Test
    fun endTimeSheet_showsRangeAndFinishes() {
        show(state().copy(finishSheet = FinishSheet(openedAt = now, endedAt = now, endTimePicker = true)))

        composeRule.onNodeWithText("끝난 시각 고치기").assertIsDisplayed()
        composeRule
            .onNodeWithText("${timeText(now.minusSeconds(120))}(마지막 세트) ~ ${timeText(now)}(지금) 사이로 골라요")
            .assertIsDisplayed()
        composeRule.onNodeWithContentDescription("시").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        composeRule.onNodeWithText("${timeText(now)}로 끝내기").performClick()

        assertEquals("endTimeFinish", calls.last())
        assertTrue(calls.any { it.startsWith("endTime ") })
    }

    /** W32. 마지막 세트보다 이른 시각이면 이유를 빨간 글자로 적고 끝내기 단추를 끈다 */
    @Test
    fun endTimeSheet_beforeLastSet_showsReason() {
        val early = now.minusSeconds(300)
        show(state().copy(finishSheet = FinishSheet(openedAt = now, endedAt = early, endTimePicker = true)))

        composeRule.onNodeWithText("마지막 세트를 끝낸 ${timeText(now.minusSeconds(120))}보다 이를 수 없어요").assertIsDisplayed()
        composeRule.onNodeWithText("${timeText(early)}로 끝내기").assertIsNotEnabled()
    }

    /** W5′-3. 완료 취소 알림은 그 세트가 시작한 휴식이 멈췄는지까지 적고, 띄웠다고 알린다 */
    @Test
    fun uncompletedToast_mentionsStoppedRest() {
        var shown = -1L
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            GTheme {
                WorkoutSessionScreen(
                    state().copy(toast = SessionToast.Uncompleted(5, 2, restStopped = true)),
                    now,
                    RestAlertPermission.GRANTED,
                    WorkoutSessionActions(onToastShown = { shown = it }),
                )
            }
        }
        composeRule.mainClock.advanceTimeBy(500)

        composeRule.onNodeWithText("2세트 완료를 취소했어요. 진행 중이던 휴식도 멈췄어요.", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(5L, shown)
    }

    /** W6′-2. 떠나 있던 사이 끝난 휴식은 끝난 시각과 "N세트 하러 가기"를 보인다 */
    @Test
    fun restEnded_showsEndTimeAndGoButton() {
        show(state().copy(restEnded = now.minusSeconds(60)))

        composeRule.onNodeWithText("휴식이 끝났어요").assertIsDisplayed()
        composeRule.onNodeWithText("${timeText(now.minusSeconds(60))}에 끝났어요").assertIsDisplayed()
        composeRule.onNodeWithText("2세트 하러 가기").performClick()

        assertEquals(listOf("restEndedDismiss"), calls)
    }

    /** T9·T10(W6′-1). 휴식 화면은 큰 남은 시간, 전체 시간, +30초, 다음 세트, 방금 끝낸 세트 완료 취소, 휴식 건너뛰기를 보인다 */
    @Test
    fun rest_fullScreenControls() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING, completedAt = now.minusSeconds(30))
        val rest = SessionRest(now.plusSeconds(60), 1, 1)
        show(state(session(listOf(bench, plank()), SessionPosition(1, 2), rest), previous = mapOf(42L to previousBench())))

        composeRule.onNodeWithText("01:00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("휴식 1분 0초 남음").assertIsDisplayed()
        composeRule.onNodeWithText("1분 30초 중").assertIsDisplayed()
        composeRule.onNodeWithText("다음 · 2세트").assertIsDisplayed()
        // "다음" 카드는 휠이 시작할 값(지난번 기록이 있으면 그 값)을 보인다(S15P31E101-676)
        composeRule.onNodeWithText("바벨 벤치프레스 57.5kg × 8회").assertIsDisplayed()
        composeRule.onNodeWithText("지난번 57.5kg × 8회").assertIsDisplayed()
        composeRule.onNodeWithText("2세트 완료").assertDoesNotExist()
        composeRule.onNodeWithText("+30초").performClick()
        composeRule.onNodeWithText("방금 끝낸 1세트 완료 취소").performScrollTo().performClick()
        composeRule.onNodeWithText("휴식 건너뛰기").performClick()

        assertEquals(listOf("rest +30", "restUndo", "restSkip"), calls)
    }

    /** 플랜 S15P31E101-663 T6(W13). 종목을 다 마친 뒤의 휴식은 "N세트를 마쳤어요"와 다음 종목을 함께 보인다 */
    @Test
    fun rest_afterLastSetOfExercise_showsExerciseDone() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.COMPLETED, completedAt = now.minusSeconds(30))
        show(state(session(listOf(bench, plank()), SessionPosition(2, 1), SessionRest(now.plusSeconds(60), 1, 2))))

        composeRule.onNodeWithText("바벨 벤치프레스 2세트를 마쳤어요").assertIsDisplayed()
        composeRule.onNodeWithText("다음 · 1세트").assertIsDisplayed()
    }

    /** 플랜 S15P31E101-663 T7. 종목 안의 세트 사이 휴식에는 마친 줄이 없다 */
    @Test
    fun rest_betweenSets_hasNoExerciseDone() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, completedAt = now.minusSeconds(30))
        show(state(session(listOf(bench, plank()), SessionPosition(1, 2), SessionRest(now.plusSeconds(60), 1, 1))))

        composeRule.onNodeWithText("마쳤어요", substring = true).assertDoesNotExist()
    }

    /** S15P31E101-725. 휴식 중에도 앱바의 끝내기로 운동 끝내기를 연다 */
    @Test
    fun rest_showsFinishAction() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, completedAt = now.minusSeconds(30))
        show(state(session(listOf(bench, plank()), SessionPosition(1, 2), SessionRest(now.plusSeconds(60), 1, 1))))

        composeRule.onNodeWithText("끝내기").performClick()

        assertEquals("finish", calls.last())
    }

    /** S15P31E101-725. 휴식이 끝난 화면에서도 끝내기가 있다 */
    @Test
    fun restEnded_showsFinishAction() {
        show(state().copy(restEnded = now.minusSeconds(60)))

        composeRule.onNodeWithText("끝내기").performClick()

        assertEquals("finish", calls.last())
    }

    /** T9. 남은 시간이 3,600초면 +30초를 막는다 */
    @Test
    fun rest_adjustBounds() {
        var rest by mutableStateOf(SessionRest(now.plusSeconds(15), 1, 1))
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING)
        composeRule.setContent {
            GTheme {
                WorkoutSessionScreen(
                    state(session(listOf(bench, plank()), SessionPosition(1, 2), rest)),
                    now,
                    RestAlertPermission.GRANTED,
                    actions,
                )
            }
        }
        composeRule.onNodeWithText("+30초").assertIsEnabled()

        rest = SessionRest(now.plusSeconds(3600), 1, 1)
        composeRule.onNodeWithText("+30초").assertIsNotEnabled()
    }

    /** 플랜 S15P31E101-327 T17·T18, 리뷰 D. 휴식 중 알림이나 알람 권한이 없으면 휴식 화면에 안내와 버튼을 보인다 */
    @Test
    fun rest_permissionOff_showsCallout() {
        var permission by mutableStateOf(RestAlertPermission.NOTIFICATION_OFF)
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING)
        val uiState = state(session(listOf(bench, plank()), SessionPosition(1, 2), SessionRest(now.plusSeconds(60), 1, 1)))
        composeRule.setContent { GTheme { WorkoutSessionScreen(uiState, now, permission, actions) } }

        composeRule.onNodeWithText(NOTIFICATION_OFF).assertExists()
        composeRule.onNodeWithText("알림 허용").performScrollTo().performClick()
        permission = RestAlertPermission.EXACT_ALARM_OFF
        composeRule.onNodeWithText(EXACT_ALARM_OFF).assertExists()
        composeRule.onNodeWithText("권한 설정").performScrollTo().performClick()
        permission = RestAlertPermission.GRANTED
        composeRule.onNodeWithText(EXACT_ALARM_OFF).assertDoesNotExist()

        assertEquals(listOf("permission", "permission"), calls)
    }

    /** 리뷰 D. 채널 중요도가 NONE이면 권한 판정이 CHANNEL_OFF다. 채널이 아직 없으면 켜진 것으로 본다 */
    @Test
    fun restAlertPermission_detectsChannelOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertEquals(RestAlertPermission.GRANTED, restAlertPermission(context))

        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(RestEndNotifier.CHANNEL_ID, "휴식 알림", NotificationManager.IMPORTANCE_NONE),
        )

        assertEquals(RestAlertPermission.CHANNEL_OFF, restAlertPermission(context))
    }

    /** 360dp·글꼴 1.3에서 휴식 시간과 조절 단추가 잘리지 않고 누를 수 있다 */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun rest_largeFont_timerNotClipped() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING)
        show(state(session(listOf(bench, plank()), SessionPosition(1, 2), SessionRest(now.plusSeconds(600), 1, 1))), fontScale = 1.3f)

        val layout = textLayout("10:00")
        assertEquals(1, layout.lineCount)
        assertFalse(layout.isLineEllipsized(0))
        assertTrue(layout.getLineRight(0) <= layout.size.width)
        composeRule.onNodeWithText("휴식 건너뛰기").assertIsDisplayed()
        listOf("+30초").forEach { chip ->
            val node = composeRule.onNodeWithText(chip).performScrollTo().fetchSemanticsNode()
            // 누르는 영역은 G 배율과 상관없이 시스템 기준 48dp다
            val minimum = 48f * composeRule.density.density
            assertTrue(chip, node.touchBoundsInRoot.width >= minimum && node.touchBoundsInRoot.height >= minimum)
        }
    }

    /**
     * 360dp·글꼴 1.3과 2.0에서 지금 세트 카드의 휠이 글자 크기만큼 높아지고(세로로 눌리지 않고) 두 휠이 겹치지 않으며 완료 버튼이 보인다.
     * 휠 높이는 104 × 항목 높이 / 46이고 항목 높이는 28sp 글자 높이를 따른다. 카드 줄 높이를 고정하면 휠이 눌린다(리뷰 F1)
     */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun currentSet_largeFont_notClipped() {
        var fontScale by mutableStateOf(1.3f)
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING, target = SetValues(BigDecimal("999.5"), 999))
        val uiState = state(session(listOf(bench, plank()), SessionPosition(1, 2))).copy(input = SetInput("999.5", "999"))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                GTheme { WorkoutSessionScreen(uiState, now, RestAlertPermission.GRANTED, actions) }
            }
        }

        listOf(1.3f, 2.0f).forEach { scale ->
            fontScale = scale
            composeRule.waitForIdle()
            val weight =
                composeRule
                    .onNodeWithContentDescription("무게")
                    .performScrollTo()
                    .assertIsDisplayed()
                    .getBoundsInRoot()
            val reps = composeRule.onNodeWithContentDescription("횟수").getBoundsInRoot()
            // 바깥 dp 기준 하한: G 배율 1.2 × 104 × max(1, 28sp × 글꼴 / 46). 줄 높이는 빼고 글자 크기만으로 보수적으로 잡는다
            val expected = 1.2f * 104f * maxOf(1f, 28f * scale / 46f) * 0.95f
            // 보이는 경계는 스크롤 창에 잘릴 수 있으므로 휠이 받은 레이아웃 높이를 본다
            listOf("무게", "횟수").forEach { label ->
                val height =
                    composeRule
                        .onNodeWithContentDescription(label)
                        .fetchSemanticsNode()
                        .size.height / composeRule.density.density
                assertTrue("글꼴 $scale $label 휠 높이 $height", height >= expected)
            }
            assertTrue("글꼴 $scale 무게와 횟수 휠은 한 줄에 겹치지 않는다", weight.right <= reps.left)
            assertTrue("글꼴 $scale 휠은 화면 안에 있다", reps.right.value <= 360f)
            composeRule.onNodeWithText("2세트 완료").assertIsDisplayed()
        }
    }

    /** 플랜 S15P31E101-667 T2(W5′-6). 시간 세트의 타이머 안내는 어절 단위로 줄을 바꾼다 */
    @Test
    fun durationHint_wrapsByWord() {
        show(state(session(listOf(plank()), SessionPosition(2, 1))))

        val style = textLayout("타이머는 없어요. 직접 잰 시간을 확인하고 완료를 눌러 주세요.").layoutInput.style
        assertEquals(LineBreak.WordBreak.Phrase, style.lineBreak.wordBreak)
    }

    private fun keypadKey(key: String) = hasText(key) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private fun hasClickLabel(label: String) =
        SemanticsMatcher(label) { it.config.getOrElseNullable(SemanticsActions.OnClick) { null }?.label == label }

    private fun hasDeleteFor(number: Int) =
        SemanticsMatcher("${number}세트 지우기 작업") { node ->
            node.config.getOrElseNullable(SemanticsActions.CustomActions) { null }?.any { it.label == "${number}세트 지우기" } == true
        }

    private fun textLayout(text: String): TextLayoutResult {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    private var shown by mutableStateOf<WorkoutSessionUiState?>(null)

    /** 첫 호출은 화면을 그리고, [reset]이 false인 다음 호출은 같은 화면의 상태만 바꾼다(setContent는 한 번만 부를 수 있다) */
    private fun show(
        uiState: WorkoutSessionUiState,
        fontScale: Float = 1f,
        reset: Boolean = true,
    ) {
        shown = uiState
        if (!reset) {
            composeRule.waitForIdle()
            return
        }
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                GTheme { shown?.let { WorkoutSessionScreen(it, now, RestAlertPermission.GRANTED, actions) } }
            }
        }
    }

    private fun state(
        session: WorkoutSession =
            session(listOf(bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING), plank()), SessionPosition(1, 2)),
        previous: Map<Long, SessionExercise?> = emptyMap(),
    ) = WorkoutSessionUiState(isLoading = false, session = session, input = SetInput("60", "8"), previous = previous)

    private fun session(
        exercises: List<SessionExercise>,
        position: SessionPosition,
        rest: SessionRest? = null,
    ) = WorkoutSession(
        clientId = "screen",
        startedAt = now.minusSeconds(600),
        source = SessionSource(1, "상체 A"),
        startExercises = exercises,
        performedExercises = exercises,
        position = position,
        rest = rest,
    )

    private fun bench(
        vararg statuses: SetStatus,
        completedAt: Instant = now.minusSeconds(120),
        target: SetValues = SetValues(BigDecimal("60"), 8),
    ) = SessionExercise(
        sortOrder = 1,
        originStartOrder = 1,
        exerciseId = 42,
        exerciseName = "바벨 벤치프레스",
        recordType = RecordType.WEIGHT_REPS,
        weightType = WeightType.EXTERNAL,
        restSeconds = 90,
        skipped = false,
        sets =
            statuses.mapIndexed { i, status ->
                val done = status == SetStatus.COMPLETED
                SessionSet(
                    i + 1,
                    i + 1,
                    target,
                    if (done) SetValues(BigDecimal("62.5"), 7) else null,
                    status,
                    if (done) completedAt else null,
                )
            },
    )

    private fun plank() =
        SessionExercise(
            sortOrder = 2,
            originStartOrder = 2,
            exerciseId = 7,
            exerciseName = "플랭크",
            recordType = RecordType.DURATION,
            weightType = WeightType.NONE,
            restSeconds = 60,
            skipped = false,
            sets = listOf(SessionSet(1, 1, SetValues(durationSeconds = 30), null, SetStatus.PENDING, null)),
        )

    private fun previousBench() =
        SessionExercise(
            sortOrder = 1,
            originStartOrder = null,
            exerciseId = 42,
            exerciseName = "바벨 벤치프레스",
            recordType = RecordType.WEIGHT_REPS,
            weightType = WeightType.EXTERNAL,
            restSeconds = 90,
            skipped = false,
            sets =
                (1..3).map {
                    SessionSet(
                        it,
                        null,
                        SetValues(BigDecimal("55"), 8),
                        SetValues(BigDecimal("57.5"), 8),
                        SetStatus.COMPLETED,
                        now.minusSeconds(86_400),
                    )
                },
        )

    private companion object {
        const val NOTIFICATION_OFF = "알림을 허용하면 화면이 꺼져 있어도 휴식이 끝날 때 알려 드려요."
        const val EXACT_ALARM_OFF = "알람 권한을 허용하면 휴식이 끝나는 시각에 맞춰 알려 드려요. 허용하지 않으면 늦게 알릴 수 있어요."
    }
}
