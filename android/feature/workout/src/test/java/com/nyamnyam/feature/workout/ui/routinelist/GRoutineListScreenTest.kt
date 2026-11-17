package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.GToastState
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/**
 * W18 내 루틴의 입구. 새 루틴 만들기와 추천받기는 앱 바 아이콘이고, 카드를 누르면 날짜에 넣기·고치기·삭제가 있는 메뉴가 열린다. 시작은 운동 탭에서만 한다(S15P31E101-670).
 * 테스트마다 setContent는 한 번이다.
 */
@RunWith(RobolectricTestRunner::class)
class GRoutineListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private val actions =
        RoutineListActions(
            onCreateRoutine = { events += "create" },
            onOpenRecommend = { events += "recommend" },
            onOpenRoutine = { events += "open:$it" },
            onOpenMenu = { events += "menu:$it" },
            onMenuDismissed = { events += "dismiss" },
            onOpenDates = { events += "dates:$it" },
            onDeleteRequested = { events += "delete:$it" },
            onStartRoutine = { events += "start:$it" },
        )

    @Test
    fun appBarIconsCreateAndRecommend() {
        show()

        composeRule.onNodeWithContentDescription("새 루틴 만들기").performClick()
        composeRule.onNodeWithContentDescription("꾸기에게 루틴 추천받기").performClick()

        assertEquals(listOf("create", "recommend"), events)
        composeRule.onNodeWithText("새 루틴 직접 만들기").assertDoesNotExist()
        composeRule.onNodeWithText("루틴을 눌러 고쳐요").assertDoesNotExist()
    }

    /** 카드를 누르면 메뉴가 열린다. 재생 버튼은 따로 눌린다(S15P31E101-762) */
    @Test
    fun cardOpensMenu() {
        show()

        composeRule.onNodeWithText("푸시 데이").performClick()

        assertEquals(listOf("menu:1"), events)
    }

    // T1(S15P31E101-762). 카드의 재생 버튼은 메뉴를 열지 않고 그 루틴으로 바로 시작한다
    @Test
    fun cardPlayStartsRoutine() {
        show()

        composeRule.onNodeWithContentDescription("푸시 데이 루틴으로 지금 운동 시작").performClick()

        assertEquals(listOf("start:1"), events)
    }

    // T2(S15P31E101-762). 메뉴 맨 위의 "지금 운동 시작"으로 그 루틴을 시작한다. 연결이 없어도 막지 않는다
    @Test
    fun menuSheetStartsRoutine() {
        show(menuRoutineId = 1, isOnline = false)

        composeRule.onNodeWithText("지금 운동 시작").assertIsEnabled().performClick()

        assertEquals(listOf("start:1"), events)
    }

    // T3(S15P31E101-762). 진행 중인 운동이 있으면 재생 버튼을 숨기고 메뉴의 시작을 막아 이유를 알린다
    @Test
    fun activeSessionBlocksStart() {
        show(menuRoutineId = 1, hasActiveSession = true)

        composeRule.onNodeWithContentDescription("푸시 데이 루틴으로 지금 운동 시작").assertDoesNotExist()
        composeRule.onNodeWithText("진행 중인 운동이 있어요").assertIsNotEnabled()
        composeRule.onNodeWithText("하던 운동을 끝내면 시작할 수 있어요").assertExists()
    }

    /** 연결이 없으면 메뉴의 날짜에 넣기·고치기·삭제를 모두 막는다 */
    @Test
    fun menuOfflineBlocksAll() {
        show(menuRoutineId = 1, isOnline = false)

        composeRule.onNodeWithText("날짜에 넣기").assertIsNotEnabled()
        composeRule.onNodeWithText("고치기").assertIsNotEnabled()
        composeRule.onNodeWithText("루틴 삭제").assertIsNotEnabled()
    }

    /** 내 루틴에는 탭 바와 아래 단추가 없으므로 알림은 화면 맨 아래에 뜬다(S15P31E101-732) */
    @Test
    fun toastSitsAtBottom() {
        val toast = GToastState()
        show(toastState = toast)

        toast.show("루틴을 삭제했어요")
        composeRule.waitForIdle()

        val screenBottom = composeRule.onNodeWithTag(SCREEN_TAG).getBoundsInRoot().bottom
        val textBottom = composeRule.onNodeWithText("루틴을 삭제했어요").getBoundsInRoot().bottom
        assertTrue("알림 아래 여백 ${screenBottom - textBottom}", screenBottom - textBottom < 40.dp)
    }

    private fun show(
        menuRoutineId: Long? = null,
        isOnline: Boolean = true,
        toastState: GToastState? = null,
        hasActiveSession: Boolean = false,
    ) {
        composeRule.setContent {
            GTheme {
                GRoutineListScreen(
                    uiState =
                        RoutineListUiState(
                            routines = listOf(routine(1, "푸시 데이")),
                            isLoading = false,
                            today = TODAY,
                            upcoming = mapOf(1L to listOf(TODAY)),
                            menuRoutineId = menuRoutineId,
                            hasActiveSession = hasActiveSession,
                        ),
                    actions = actions,
                    modifier = Modifier.testTag(SCREEN_TAG),
                    isOnline = isOnline,
                    toastState = toastState,
                )
            }
        }
    }

    private companion object {
        const val SCREEN_TAG = "routineList"
        val TODAY: LocalDate = LocalDate.of(2026, 10, 27)

        fun routine(
            id: Long,
            name: String,
        ) = Routine(
            id = id,
            name = name,
            exercises =
                listOf(
                    RoutineExercise(
                        routineExerciseId = id * 10,
                        exerciseId = 1,
                        sortOrder = 0,
                        restSeconds = 90,
                        recordType = RecordType.WEIGHT_REPS,
                        weightType = WeightType.EXTERNAL,
                        targets = listOf(SetTarget(1, BigDecimal("50"), 10, null)),
                    ),
                ),
        )
    }
}
