package com.nyamnyam.feature.workout.ui.workoutsession

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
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

/** 플랜 S15P31E101-642의 화면 인수 테스트. 시안 G의 W5·W11·W16·W13·W12·W6을 상태와 콜백으로 확인한다 */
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
            onRestAdjust = { calls += "rest ${if (it) "+" else "-"}" },
            onRestSkip = { calls += "restSkip" },
            onRestAlertPermission = { calls += "permission" },
            onFinishRequest = { calls += "finish" },
            onEndConfirm = { calls += "endConfirm" },
            onEndConfirmDismiss = { calls += "endDismiss" },
        )

    /** T1·T4. 지금 세트 카드에 지난 기록과 차이가 늘 보이고, 하단 "N세트 완료" 한 번으로 그 세트를 완료한다. 앱바는 경과 시간을 보인다 */
    @Test
    fun currentSet_showsPreviousAndCompletesInOneTap() {
        show(state(previous = mapOf(42L to previousBench())))

        composeRule.onNodeWithText("상체 A · 10:00").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2 종목").assertIsDisplayed()
        composeRule.onNodeWithText("지난번 57.5kg × 8회").assertIsDisplayed()
        composeRule.onNodeWithText("+2.5kg").assertIsDisplayed()
        composeRule.onNodeWithText("2세트 완료").assertIsDisplayed().performClick()

        assertEquals(listOf("complete 1-2"), calls)
    }

    /**
     * 에뮬레이터 확인 1·2. 기본 글꼴에서 휠은 위·가운데·아래 세 줄(46 × 3)이 들어가는 높이이고 머리줄과 단위 단추 사이에 온전히 놓인다.
     * 무게 × 횟수 묶음과 단위 단추는 카드(화면) 가운데에 놓인다
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun currentSet_wheelShowsThreeRowsAndGroupCentered() {
        show(state().copy(input = SetInput("0", "10")))

        val weightNode = composeRule.onNodeWithContentDescription("무게").fetchSemanticsNode()
        val rowsHeight = weightNode.size.height / composeRule.density.density
        assertTrue("세 줄 높이 $rowsHeight", rowsHeight >= 1.2f * 46f * 3f * 0.99f)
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
        val segmentRow =
            composeRule
                .onNodeWithText("1.25kg")
                .getBoundsInRoot()
                .left.value to
                composeRule
                    .onNodeWithText("10kg")
                    .getBoundsInRoot()
                    .right.value
        assertEquals("휠 묶음 가운데", screenCenter, groupCenter, 5f)
        assertEquals("단위 단추 가운데", screenCenter, (segmentRow.first + segmentRow.second) / 2, 5f)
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

    /** T8(W12). 끝내기 확인은 남는 것과 빠지는 것을 숫자로 적고, 계속하기·끝내기를 둔다 */
    @Test
    fun endConfirm_showsCountsAndActions() {
        show(state().copy(endConfirm = true))

        composeRule.onNodeWithText("운동을 끝낼까요?").assertIsDisplayed()
        composeRule
            .onNodeWithText("끝낸 1세트까지만 기록해요. 바벨 벤치프레스의 남은 2세트와 다른 종목 1개는 기록하지 않아요.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("끝내기").performClick()
        composeRule.onNodeWithText("계속하기").performClick()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.waitForIdle()

        assertEquals(listOf("endConfirm", "endDismiss"), calls)
    }

    /** T8. 앱바 "종료"는 끝내기 요청을 보낸다 */
    @Test
    fun appBarFinish_requestsFinish() {
        show(state())

        composeRule.onNodeWithText("종료").performClick()

        assertEquals(listOf("finish"), calls)
    }

    /** T9·T10(W6). 휴식 화면은 큰 남은 시간, 전체 시간, ±15초, 다음 세트, 휴식 건너뛰기를 보인다 */
    @Test
    fun rest_fullScreenControls() {
        val bench = bench(SetStatus.COMPLETED, SetStatus.PENDING, SetStatus.PENDING, completedAt = now.minusSeconds(30))
        val rest = SessionRest(now.plusSeconds(60), 1, 1)
        show(state(session(listOf(bench, plank()), SessionPosition(1, 2), rest), previous = mapOf(42L to previousBench())))

        composeRule.onNodeWithText("01:00").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("휴식 1분 0초 남음").assertIsDisplayed()
        composeRule.onNodeWithText("1분 30초 중").assertIsDisplayed()
        composeRule.onNodeWithText("다음 · 2세트").assertIsDisplayed()
        composeRule.onNodeWithText("바벨 벤치프레스 60kg × 8회").assertIsDisplayed()
        composeRule.onNodeWithText("지난번 57.5kg × 8회").assertIsDisplayed()
        composeRule.onNodeWithText("2세트 완료").assertDoesNotExist()
        composeRule.onNodeWithText("−15초").performClick()
        composeRule.onNodeWithText("+15초").performClick()
        composeRule.onNodeWithText("휴식 건너뛰기").performClick()

        assertEquals(listOf("rest -", "rest +", "restSkip"), calls)
    }

    /** T9. 남은 시간이 15초 이하면 −15초를, 3,600초면 +15초를 막는다 */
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
        composeRule.onNodeWithText("−15초").assertIsNotEnabled()
        composeRule.onNodeWithText("+15초").assertIsEnabled()

        rest = SessionRest(now.plusSeconds(3600), 1, 1)
        composeRule.onNodeWithText("−15초").assertIsEnabled()
        composeRule.onNodeWithText("+15초").assertIsNotEnabled()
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
        listOf("−15초", "+15초").forEach { chip ->
            val node = composeRule.onNodeWithText(chip).performScrollTo().fetchSemanticsNode()
            // 누르는 영역은 G 배율과 상관없이 시스템 기준 48dp다
            val minimum = 48f * composeRule.density.density
            assertTrue(chip, node.touchBoundsInRoot.width >= minimum && node.touchBoundsInRoot.height >= minimum)
        }
    }

    /**
     * 360dp·글꼴 1.3과 2.0에서 지금 세트 카드의 휠이 글자 크기만큼 높아지고(세로로 눌리지 않고) 두 휠이 겹치지 않으며 완료 버튼이 보인다.
     * 휠 높이는 138(세 줄) × 항목 높이 / 46이고 항목 높이는 28sp 글자 높이를 따른다. 카드 줄 높이를 고정하면 휠이 눌린다(리뷰 F1)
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
            // 바깥 dp 기준 하한: G 배율 1.2 × 138 × max(1, 28sp × 글꼴 / 46). 줄 높이는 빼고 글자 크기만으로 보수적으로 잡는다
            val expected = 1.2f * 138f * maxOf(1f, 28f * scale / 46f) * 0.95f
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

    private fun show(
        uiState: WorkoutSessionUiState,
        fontScale: Float = 1f,
    ) = composeRule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            GTheme { WorkoutSessionScreen(uiState, now, RestAlertPermission.GRANTED, actions) }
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
