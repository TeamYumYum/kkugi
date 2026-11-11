package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.completeSet
import com.nyamnyam.feature.workout.data.model.extendRest
import com.nyamnyam.feature.workout.data.model.setAt
import com.nyamnyam.feature.workout.data.model.skipRest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class GWorkoutSessionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-11-02T06:00:00Z")

    @Test
    fun currentSetAtLargeFont() {
        show()
        val title = composeRule.onNodeWithText("1세트")
        title.performScrollTo().assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.runOnIdle {
            title
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)
        }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().hasVisualOverflow)
        composeRule.onNodeWithText("999.5 kg").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("999 회").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("세트 완료").assertIsDisplayed()
    }

    @Test
    fun restUsesExistingExtension() {
        var extended = 0
        show(rest = SessionRest(now.plusSeconds(90), 1, 1), onExtend = { extended++ })
        composeRule.onNodeWithText("+30초").assertIsDisplayed().performClick()
        assertEquals(1, extended)
        composeRule.onNodeWithText("+15초").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restStart_atTop_showsRestCard() {
        showRestTest()
        completeCurrentSet()
        assertRestVisible("1:00")
        assertEquals(SessionPosition(1, 2), restState.position)
        assertEquals(SetStatus.COMPLETED, restState.session!!.setAt(SessionPosition(1, 1))!!.status)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp")
    fun restStart_scrolledToThirdExercise_showsRestCardAndCurrentSet() {
        showRestTest(exerciseOrder = 3)
        alignCurrentInput()
        completeCurrentSet()
        assertRestAndCurrentInput()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun restStart_atTop_smallScreenLargeFont() {
        showRestTest(fontScale = 1.3f)
        completeCurrentSet()
        assertRestVisible("1:00")
        composeRule.onAllNodesWithText("2세트")[0].assertIsDisplayed()
        println("rest layout: card=${restCard().boundsInRoot.height / testDensity}dp, listAfterSystemInsets=${listHeight().value - 48f}dp")
        // 높이 예산(리뷰 S15P31E101-485 D5)을 G 테마의 1.2배율(G_DESIGN_SCALE, S15P31E101-567)에 맞춘다.
        // 카드 예산 208dp는 G 단위 그대로 1.2배(250dp)다. 화면 안이 모두 1.2배가 되어 목록 순높이는 약 164dp로 줄어든다.
        // 다음 세트 줄이 보이는지는 위의 "2세트" 표시 검사가 지킨다
        assertTrue("휴식 카드 높이", restCard().boundsInRoot.height / testDensity <= 250f)
        assertTrue("시스템 여백 48dp를 뺀 목록 높이", listHeight().value - 48f >= 150f)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun restStart_scrolledToThirdExercise_smallScreenLargeFont() {
        showRestTest(exerciseOrder = 3, fontScale = 1.3f)
        alignCurrentInput()
        completeCurrentSet()
        assertRestAndCurrentInput()
        composeRule.onNodeWithText("8 회").performScrollTo().assertIsDisplayed()
        assertRestVisible("1:00")
    }

    @Test
    fun rest_countdownExtendSkip_keepsCallbacks() {
        showRestTest()
        val fullListHeight = listHeight()
        completeCurrentSet()
        assertRestVisible("1:00")
        composeRule.runOnIdle { tick = now.plusSeconds(1) }
        composeRule.onNodeWithText("0:59").assertIsDisplayed()
        composeRule.onNodeWithText("+30초").performClick()
        assertEquals(1, extendCalls)
        composeRule.onNodeWithText("1:29").assertIsDisplayed()
        restSkip().performClick()
        assertEquals(1, skipCalls)
        assertNull(restState.session!!.rest)
        composeRule.onNodeWithText("1:29").assertDoesNotExist()
        assertEquals(fullListHeight, listHeight())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun restStart_permissionOff_atTop_keepsNoticeVisible() {
        showRestTest(fontScale = 1.3f)
        listOf(RestAlertPermission.NOTIFICATION_OFF, RestAlertPermission.EXACT_ALARM_OFF).forEach { permission ->
            resetRestTest(permission)
            list().performScrollToIndex(0)
            completeCurrentSet()
            assertRestVisible("1:00")
            composeRule.onNodeWithText(permissionMessage(permission)).assertIsDisplayed()
            composeRule.onNodeWithText(permissionButton(permission)).performScrollTo().performClick()
        }
        assertEquals(2, permissionCalls)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun restStart_permissionOff_scrolled_keepsExercise() {
        showRestTest(exerciseOrder = 3, fontScale = 1.3f)
        listOf(RestAlertPermission.NOTIFICATION_OFF, RestAlertPermission.EXACT_ALARM_OFF).forEach { permission ->
            resetRestTest(permission, exerciseOrder = 3)
            alignCurrentInput()
            completeCurrentSet()
            assertRestAndCurrentInput()
            list().performScrollToIndex(0)
            composeRule.onNodeWithText(permissionMessage(permission)).assertIsDisplayed()
            composeRule.onNodeWithText(permissionButton(permission)).performScrollTo().performClick()
        }
        assertEquals(2, permissionCalls)
    }

    @Test
    fun restAbsent_keepsListSpace() {
        showRestTest()
        val fullListHeight = listHeight()
        composeRule.onNodeWithText("휴식").assertDoesNotExist()
        completeCurrentSet()
        assertTrue(listHeight() < fullListHeight)
        restSkip().performClick()
        assertEquals(fullListHeight, listHeight())
        composeRule.runOnIdle { restState = restState.copy(restOver = true) }
        assertEquals(fullListHeight, listHeight())
        list().performScrollToIndex(0)
        composeRule.onNodeWithText("휴식이 끝났어요. 다음 세트를 시작하세요.").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun rest_largeFont_controlsAndTimerNotClipped() {
        showRestTest(fontScale = 1.3f)
        completeCurrentSet()
        composeRule.runOnIdle {
            restState = restState.copy(session = restState.session!!.copy(rest = SessionRest(now.plusSeconds(600), 1, 1)))
        }
        assertRestVisible("10:00")
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("10:00").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        // 문단 최대 폭과 실제 노드 폭이 달라 넘침 플래그 대신 실제 글자 경계를 검사한다.
        assertEquals(1, layout.lineCount)
        assertEquals(5, layout.getLineEnd(0))
        assertFalse(layout.isLineEllipsized(0))
        assertTrue(layout.getLineRight(0) <= layout.size.width)
        assertTrue(layout.getBoundingBox(4).right <= layout.size.width)
        assertTrue(layout.multiParagraph.height <= layout.size.height)
        listOf(composeRule.onNodeWithText("+30초"), restSkip()).forEach { button ->
            val bounds = button.getBoundsInRoot()
            assertTrue((bounds.right - bounds.left).value >= 48f)
            assertTrue((bounds.bottom - bounds.top).value >= 48f)
        }
        composeRule.onNodeWithContentDescription("휴식 10분 0초 남음").assertIsDisplayed()
        composeRule.onNodeWithText("세트 완료").assertIsDisplayed()
    }

    private var restState by mutableStateOf(WorkoutSessionUiState())
    private var tick by mutableStateOf(now)
    private var permission by mutableStateOf(RestAlertPermission.GRANTED)
    private var testDensity = 1f
    private var extendCalls = 0
    private var skipCalls = 0
    private var permissionCalls = 0

    private fun showRestTest(
        exerciseOrder: Int = 1,
        fontScale: Float = 1f,
    ) {
        restState = WorkoutSessionUiState(isLoading = false, session = threeExercises(exerciseOrder), input = SetInput("60", "8"))
        composeRule.setContent {
            val density = LocalDensity.current
            testDensity = density.density
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                GTheme {
                    GWorkoutSessionScreen(
                        uiState = restState,
                        now = tick,
                        onBack = {},
                        onStep = { _, _ -> },
                        onInputChanged = { _, _ -> },
                        onEditField = {},
                        onCompleteSet = { position ->
                            restState =
                                restState.copy(
                                    session = restState.session!!.completeSet(position, SetValues(BigDecimal("60"), 8), tick)!!,
                                )
                        },
                        onSetSelected = {},
                        onUncomplete = {},
                        onRestExtend = {
                            extendCalls++
                            restState = restState.copy(session = restState.session!!.extendRest(tick))
                        },
                        onRestSkip = {
                            skipCalls++
                            restState = restState.copy(session = restState.session!!.skipRest())
                        },
                        onAddSet = {},
                        onAddExercise = {},
                        onRetrySave = {},
                        restAlert = permission,
                        onRestAlertPermission = { permissionCalls++ },
                        editActions = SessionEditActions(),
                    )
                }
            }
        }
    }

    private fun threeExercises(currentOrder: Int): WorkoutSession {
        val exercises =
            listOf("벤치프레스", "데드리프트", "스쿼트").mapIndexed { index, name ->
                SessionExercise(
                    sortOrder = index + 1,
                    originStartOrder = index + 1,
                    exerciseId = (index + 1).toLong(),
                    exerciseName = name,
                    recordType = RecordType.WEIGHT_REPS,
                    weightType = WeightType.EXTERNAL,
                    restSeconds = 60,
                    skipped = false,
                    sets = (1..3).map { SessionSet(it, it, SetValues(BigDecimal("60"), 8), null, SetStatus.PENDING, null) },
                )
            }
        return WorkoutSession("rest-test", now, null, exercises, exercises, position = SessionPosition(currentOrder, 1))
    }

    private fun resetRestTest(
        alert: RestAlertPermission,
        exerciseOrder: Int = 1,
    ) {
        composeRule.runOnIdle {
            permission = alert
            restState = restState.copy(session = threeExercises(exerciseOrder))
        }
    }

    private fun list() = composeRule.onNode(hasScrollAction())

    private fun listHeight() = list().getBoundsInRoot().let { it.bottom - it.top }

    private fun completeCurrentSet() {
        composeRule.onNodeWithText("세트 완료").performClick()
        composeRule.waitForIdle()
    }

    private fun alignCurrentInput() {
        list().performScrollToIndex(restState.position!!.exerciseOrder - 1)
        val input = composeRule.onNodeWithText("60 kg")
        input.performScrollTo()
        val delta = (input.getBoundsInRoot().top - list().getBoundsInRoot().top).value * testDensity
        list().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
        input.assertIsDisplayed()
    }

    private fun assertRestVisible(time: String) {
        composeRule.onNodeWithText(time).assertIsDisplayed()
        composeRule.onNodeWithText("+30초").assertIsDisplayed()
        restSkip().assertIsDisplayed()
    }

    private fun assertRestAndCurrentInput() {
        assertRestVisible("1:00")
        assertEquals(SessionPosition(3, 2), restState.position)
        composeRule.onNodeWithText("60 kg").assertIsDisplayed()
        assertTrue(composeRule.onNodeWithText("60 kg").getBoundsInRoot().top >= list().getBoundsInRoot().top)
    }

    private fun restCard(): SemanticsNode {
        var node = composeRule.onNodeWithText("+30초").fetchSemanticsNode().parent!!
        while (!node.children.any { hasText("건너뛰기").matches(it) }) {
            node = checkNotNull(node.parent) { "휴식 조작을 함께 담은 카드를 찾지 못했다" }
        }
        return node
    }

    private fun restSkip(): SemanticsNodeInteraction {
        val cardId = restCard().id
        return composeRule.onNode(hasText("건너뛰기") and hasAnyAncestor(SemanticsMatcher("휴식 카드") { it.id == cardId }))
    }

    private fun permissionMessage(alert: RestAlertPermission) =
        if (alert == RestAlertPermission.NOTIFICATION_OFF) {
            "알림을 허용하면 화면이 꺼져 있어도 휴식이 끝날 때 알려 드려요."
        } else {
            "알람 권한을 허용하면 휴식이 끝나는 시각에 맞춰 알려 드려요. 허용하지 않으면 늦게 알릴 수 있어요."
        }

    private fun permissionButton(alert: RestAlertPermission) = if (alert == RestAlertPermission.NOTIFICATION_OFF) "알림 허용" else "권한 설정"

    private fun show(
        rest: SessionRest? = null,
        onExtend: () -> Unit = {},
    ) {
        val exercise =
            SessionExercise(
                sortOrder = 1,
                originStartOrder = 1,
                exerciseId = 42,
                exerciseName = "벤치프레스",
                recordType = RecordType.WEIGHT_REPS,
                weightType = WeightType.EXTERNAL,
                restSeconds = 90,
                skipped = false,
                sets = listOf(SessionSet(1, 1, SetValues(BigDecimal("999.5"), 999), null, SetStatus.PENDING, null)),
            )
        val session = WorkoutSession("g-test", now, null, listOf(exercise), listOf(exercise), position = SessionPosition(1, 1), rest = rest)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                GTheme {
                    GWorkoutSessionScreen(
                        WorkoutSessionUiState(isLoading = false, session = session, input = SetInput("999.5", "999")),
                        now,
                        onBack = {},
                        onStep = { _, _ -> },
                        onInputChanged = { _, _ -> },
                        onEditField = {},
                        onCompleteSet = {},
                        onSetSelected = {},
                        onUncomplete = {},
                        onRestExtend = onExtend,
                        onRestSkip = {},
                        onAddSet = {},
                        onAddExercise = {},
                        onRetrySave = {},
                        restAlert = RestAlertPermission.GRANTED,
                        onRestAlertPermission = {},
                        editActions = SessionEditActions(),
                    )
                }
            }
        }
    }
}
