package com.nyamnyam.feature.workout.ui.workoutsession

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SessionSet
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

/** 플랜 S15P31E101-327 T17·T18, 리뷰 D. 휴식 중 권한이 없을 때만 휴식 카드 아래에 안내와 버튼을 보인다(시안 1-1·1-2) */
@RunWith(RobolectricTestRunner::class)
class WorkoutSessionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-10-29T10:00:00Z")

    @Test
    fun restWithNotificationsOff_showsPermissionCallout() {
        var requests = 0
        show(session(SessionRest(now.plusSeconds(88), 1, 1)), RestAlertPermission.NOTIFICATION_OFF) { requests++ }

        composeRule.onNodeWithText(NOTIFICATION_OFF).assertExists()
        composeRule.onNodeWithText("알림 허용").performClick()
        assertEquals(1, requests)
    }

    /** 리뷰 D. "휴식 알림" 채널만 꺼져 있으면 알림 꺼짐과 같은 안내와 버튼을 보인다 */
    @Test
    fun channelOff_showsNotificationCallout() {
        var requests = 0
        show(session(SessionRest(now.plusSeconds(88), 1, 1)), RestAlertPermission.CHANNEL_OFF) { requests++ }

        composeRule.onNodeWithText(NOTIFICATION_OFF).assertExists()
        composeRule.onNodeWithText("알림 허용").performClick()
        assertEquals(1, requests)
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

    @Test
    fun exactAlarmOff_showsAlarmCallout_noRestHidesCallout() {
        var state by mutableStateOf(session(SessionRest(now.plusSeconds(88), 1, 1)))
        var permission by mutableStateOf(RestAlertPermission.EXACT_ALARM_OFF)
        composeRule.setContent {
            KkugiTheme { screen(state, permission) {} }
        }
        composeRule.onNodeWithText(EXACT_ALARM_OFF).assertExists()
        composeRule.onNodeWithText("권한 설정").assertExists()
        composeRule.onNodeWithText(NOTIFICATION_OFF).assertDoesNotExist()

        permission = RestAlertPermission.GRANTED
        composeRule.onNodeWithText(EXACT_ALARM_OFF).assertDoesNotExist()

        permission = RestAlertPermission.NOTIFICATION_OFF
        state = session(rest = null)
        composeRule.onNodeWithText(NOTIFICATION_OFF).assertDoesNotExist()
        composeRule.onNodeWithText("알림 허용").assertDoesNotExist()
    }

    /** 플랜 S15P31E101-399 T1. 목록 맨 위에서 휴식이 시작되면 휴식 카드가 스크롤 없이 보인다 */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restStart_atTop_showsRestCard() {
        var state by mutableStateOf(threeExercises(SessionPosition(1, 2), rest = null))
        composeRule.setContent { KkugiTheme { screen(state, RestAlertPermission.GRANTED) {} } }

        state = state.copy(rest = SessionRest(now.plusSeconds(88), 1, 1))

        composeRule.onNodeWithText("1:28").assertIsDisplayed()
    }

    /** 플랜 S15P31E101-399 T2. 셋째 종목까지 스크롤한 중에 휴식이 시작되어도 휴식 카드와 현재 세트가 함께 보인다(시안 3-2) */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restStart_scrolledToThirdExercise_showsRestCardAndCurrentSet() {
        var state by mutableStateOf(threeExercises(SessionPosition(3, 2), rest = null))
        composeRule.setContent { KkugiTheme { screen(state, RestAlertPermission.GRANTED) {} } }
        composeRule.onNode(hasScrollAction()).performScrollToIndex(2)

        state = state.copy(rest = SessionRest(now.plusSeconds(88), 3, 1))

        composeRule.onNodeWithText("1:28").assertIsDisplayed()
        composeRule.onNodeWithText("무게").assertIsDisplayed()
    }

    /** 플랜 S15P31E101-399 T3. 목록 맨 위에서 휴식이 시작되면 목록 첫 항목의 권한 안내가 화면 위 밖으로 밀리지 않는다(시안 3-3) */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restStart_notificationOff_atTop_showsPermissionCallout() {
        var state by mutableStateOf(threeExercises(SessionPosition(1, 2), rest = null))
        composeRule.setContent { KkugiTheme { screen(state, RestAlertPermission.NOTIFICATION_OFF) {} } }

        state = state.copy(rest = SessionRest(now.plusSeconds(88), 1, 1))

        composeRule.onNodeWithText(NOTIFICATION_OFF).assertIsDisplayed()
    }

    /** 플랜 S15P31E101-399 T4. 360dp, 글꼴 1.3에서 가장 긴 무게·횟수 값도 잘리지 않는다. 글자 폭을 실제로 재려고 네이티브 그래픽을 쓴다 */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun weightReps_largeFont_valuesNotTruncated() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                KkugiTheme {
                    screen(threeExercises(SessionPosition(1, 2), rest = null), RestAlertPermission.GRANTED, SetInput("999.5", "999")) {}
                }
            }
        }

        // 한 줄 말줄임 글자는 문단을 최대 폭으로 잡고 크기는 내용 폭이라 hasVisualOverflow가 늘 참이다. 그래서 말줄임 여부와 글자 폭을 본다
        listOf("999.5 kg", "999 회").forEach { value ->
            val layout = textLayout(value)
            assertFalse(value, layout.isLineEllipsized(0))
            assertTrue(value, layout.multiParagraph.intrinsics.maxIntrinsicWidth <= layout.layoutInput.constraints.maxWidth)
        }
    }

    /** S15P31E101-401 T1. 긴 목표가 현재 세트 번호의 폭을 빼앗지 않는다. */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun currentSet_largeFont_keepsSetNumberOnOneLine() {
        showCurrentSet(1.3f, SetValues(BigDecimal("999.5"), 999))

        composeRule.onNodeWithText("2세트").assertIsDisplayed()
        assertEquals(1, textLayout("2세트").lineCount)
    }

    /** S15P31E101-401 T2. 목표 전체가 첫 줄 아래에서 잘림 없이 보인다. */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun currentSet_largeFont_keepsTargetReadable() {
        val skipped = mutableListOf<SessionPosition>()
        showCurrentSet(1.3f, SetValues(BigDecimal("999.5"), 999), skipped::add)

        val target = "목표 999.5kg × 999회"
        val targetBounds = composeRule.onNodeWithText(target).assertIsDisplayed().getBoundsInRoot()
        val setBounds = composeRule.onNodeWithText("2세트").getBoundsInRoot()
        val skipBounds = composeRule.onNodeWithText("건너뛰기").assertIsDisplayed().getBoundsInRoot()
        assertTrue("목표는 세트 번호와 건너뛰기 아래에 있어야 한다", targetBounds.top >= maxOf(setBounds.bottom, skipBounds.bottom))
        val layout = textLayout(target)
        assertFalse("목표 전체가 넘침 없이 보여야 한다", layout.hasVisualOverflow)
        repeat(layout.lineCount) { assertFalse(layout.isLineEllipsized(it)) }
        composeRule.onNodeWithText("건너뛰기").performTouchInput { click() }
        assertEquals(listOf(SessionPosition(1, 2)), skipped)
    }

    /** S15P31E101-401 T3. 기본·큰 글꼴에서 건너뛰기를 읽고 누를 수 있다. */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun currentSet_shortTarget_keepsSkipReachable() {
        var fontScale by mutableStateOf(1f)
        val skipped = mutableListOf<SessionPosition>()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                KkugiTheme {
                    screen(currentSetSession(SetValues(BigDecimal(20), 10)), RestAlertPermission.GRANTED, onSkipSet = skipped::add) {}
                }
            }
        }

        listOf(1f, 1.3f).forEachIndexed { index, scale ->
            fontScale = scale
            val skip =
                composeRule
                    .onNodeWithText("건너뛰기")
                    .assertIsDisplayed()
                    .assertIsEnabled()
                    .assertHasClickAction()
            val node = skip.fetchSemanticsNode()
            val touch = node.touchBoundsInRoot
            val minimumTouchSize = with(node.layoutInfo.density) { 48.dp.toPx() }
            assertTrue("건너뛰기의 터치 영역은 48dp 이상이어야 한다", touch.width >= minimumTouchSize && touch.height >= minimumTouchSize)
            assertFalse(textLayout("건너뛰기").isLineEllipsized(0))
            skip.performTouchInput { click() }
            assertEquals(List(index + 1) { SessionPosition(1, 2) }, skipped)
        }
    }

    private fun showCurrentSet(
        fontScale: Float,
        target: SetValues,
        onSkipSet: (SessionPosition) -> Unit = {},
    ) = composeRule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
            KkugiTheme { screen(currentSetSession(target), RestAlertPermission.GRANTED, onSkipSet = onSkipSet) {} }
        }
    }

    private fun currentSetSession(target: SetValues): WorkoutSession {
        val session = threeExercises(SessionPosition(1, 2), rest = null)
        return session.copy(
            performedExercises =
                session.performedExercises.take(1).map { exercise ->
                    exercise.copy(sets = exercise.sets.map { if (it.setNo == 2) it.copy(target = target) else it })
                },
        )
    }

    /** 플랜 S15P31E101-399 T5. 무게·횟수 수량 선택을 세로로 쌓는다(시안 4-1) */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun weightReps_inputsStacked() {
        composeRule.setContent {
            KkugiTheme {
                screen(threeExercises(SessionPosition(1, 2), rest = null), RestAlertPermission.GRANTED, SetInput("20", "10")) {}
            }
        }

        val weight = composeRule.onNodeWithContentDescription("무게, 20 kg").getBoundsInRoot()
        val reps = composeRule.onNodeWithContentDescription("횟수, 10 회").getBoundsInRoot()
        assertTrue("횟수 칸이 무게 칸 아래에 있어야 한다", reps.top >= weight.bottom)
    }

    /** 리뷰 F1. 360×780, 글꼴 1.3에서 휴식 전후로 두 입력이 스크롤로 닿고 하단 "세트 완료"와 겹치지 않는다 */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restStart_largeFont_inputsReachableAboveCta() = assertInputsReachableAroundRest()

    /** 리뷰 F1. 더 낮은 360×640 화면에서도 같다 */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun restStart_largeFont_shortScreen_inputsReachableAboveCta() = assertInputsReachableAroundRest()

    /** 리뷰 F2. 셋째 종목을 보던 중 휴식이 끝나면 고정 영역에 끝 안내가 보이고, 새 휴식이 시작되면 사라진다(시안 3-4) */
    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restOver_whileScrolled_showsOverCalloutUntilNextRest() {
        var state by mutableStateOf(threeExercises(SessionPosition(3, 2), rest = null))
        var restOver by mutableStateOf(false)
        composeRule.setContent {
            KkugiTheme { screen(state, RestAlertPermission.NOTIFICATION_OFF, restOver = restOver) {} }
        }
        composeRule.onNode(hasScrollAction()).performScrollToIndex(2)
        state = state.copy(rest = SessionRest(now.plusSeconds(88), 3, 1))
        composeRule.onNodeWithText("1:28").assertIsDisplayed()

        state = state.copy(rest = null)
        restOver = true

        composeRule.onNodeWithText(REST_OVER).assertIsDisplayed()
        composeRule.onNodeWithText("1:28").assertDoesNotExist()
        composeRule.onNodeWithText(NOTIFICATION_OFF).assertDoesNotExist()

        state = state.copy(rest = SessionRest(now.plusSeconds(88), 3, 2))
        restOver = false

        composeRule.onNodeWithText(REST_OVER).assertDoesNotExist()
        composeRule.onNodeWithText("1:28").assertIsDisplayed()
    }

    private fun assertInputsReachableAroundRest() {
        val previous = threeExercises(SessionPosition(4, 1), rest = null).performedExercises.associateBy { it.exerciseId }
        var state by mutableStateOf(threeExercises(SessionPosition(1, 2), rest = null))
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.3f)) {
                KkugiTheme {
                    screen(state, RestAlertPermission.GRANTED, SetInput("20", "10"), previous = previous) {}
                }
            }
        }
        assertInputsReachable()

        state = state.copy(rest = SessionRest(now.plusSeconds(88), 1, 1))
        composeRule.onNodeWithText("1:28").assertIsDisplayed()
        assertInputsReachable()
    }

    /** 두 입력을 차례로 스크롤해 오면 목록 안에 온전히 보이고, 하단 버튼은 보이며 그보다 아래에 있다 */
    private fun assertInputsReachable() {
        composeRule.onNodeWithText("지난 기록", substring = true).assertExists()
        val list = composeRule.onNode(hasScrollAction()).getBoundsInRoot()
        val cta = composeRule.onNodeWithText("세트 완료").assertIsDisplayed().getBoundsInRoot()
        listOf("무게, 20 kg", "횟수, 10 회").forEach { description ->
            val input = composeRule.onNodeWithContentDescription(description).performScrollTo().getBoundsInRoot()
            assertTrue(description, input.top >= list.top && input.bottom <= list.bottom)
            assertTrue(description, input.bottom <= cta.top)
        }
    }

    private fun textLayout(text: String): TextLayoutResult {
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    private fun show(
        session: WorkoutSession,
        permission: RestAlertPermission,
        onPermission: () -> Unit,
    ) = composeRule.setContent { KkugiTheme { screen(session, permission, onPermission = onPermission) } }

    @Composable
    private fun screen(
        session: WorkoutSession,
        permission: RestAlertPermission,
        input: SetInput = SetInput(),
        restOver: Boolean = false,
        previous: Map<Long, SessionExercise?> = emptyMap(),
        onSkipSet: (SessionPosition) -> Unit = {},
        onPermission: () -> Unit,
    ) = WorkoutSessionScreen(
        uiState =
            WorkoutSessionUiState(
                isLoading = false,
                session = session,
                input = input,
                restOver = restOver,
                previous = previous,
            ),
        now = now,
        onBack = {},
        onStep = { _, _ -> },
        onInputChanged = { _, _ -> },
        onEditField = {},
        onCompleteSet = {},
        onSetSelected = {},
        onUncomplete = {},
        onRestExtend = {},
        onRestSkip = {},
        onAddSet = {},
        onAddExercise = {},
        onRetrySave = {},
        restAlert = permission,
        onRestAlertPermission = onPermission,
        editActions = SessionEditActions(onSkipSet = onSkipSet),
    )

    private fun session(rest: SessionRest?) =
        WorkoutSession(
            clientId = "active",
            startedAt = now.minusSeconds(600),
            source = null,
            startExercises = emptyList(),
            performedExercises = emptyList(),
            rest = rest,
        )

    /** 무게·횟수 종목 셋. [position] 앞의 세트는 완료, 나머지는 예정이다 */
    private fun threeExercises(
        position: SessionPosition,
        rest: SessionRest?,
    ): WorkoutSession {
        val exercises =
            listOf("내로우 스탠스 바벨 스쿼트", "내로우·와이드 푸시업", "원 암 덤벨 로우").mapIndexed { i, name ->
                val order = i + 1
                SessionExercise(
                    sortOrder = order,
                    originStartOrder = order,
                    exerciseId = order.toLong(),
                    exerciseName = name,
                    recordType = RecordType.WEIGHT_REPS,
                    weightType = WeightType.EXTERNAL,
                    restSeconds = 60,
                    skipped = false,
                    sets =
                        (1..3).map { no ->
                            val target = SetValues(BigDecimal(20), 10)
                            val done = order < position.exerciseOrder || (order == position.exerciseOrder && no < position.setNo)
                            if (done) {
                                SessionSet(no, no, target, target, SetStatus.COMPLETED, now.minusSeconds(60))
                            } else {
                                SessionSet(no, no, target, null, SetStatus.PENDING, null)
                            }
                        },
                )
            }
        return WorkoutSession(
            clientId = "active",
            startedAt = now.minusSeconds(600),
            source = null,
            startExercises = exercises,
            performedExercises = exercises,
            position = position,
            rest = rest,
        )
    }

    private companion object {
        const val REST_OVER = "휴식이 끝났어요. 다음 세트를 시작하세요."
        const val NOTIFICATION_OFF = "알림을 허용하면 화면이 꺼져 있어도 휴식이 끝날 때 알려 드려요."
        const val EXACT_ALARM_OFF = "알람 권한을 허용하면 휴식이 끝나는 시각에 맞춰 알려 드려요. 허용하지 않으면 늦게 알릴 수 있어요."
    }
}
