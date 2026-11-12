package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/**
 * W18 내 루틴의 입구. 새 루틴 만들기와 추천받기는 앱 바 아이콘이고, 카드의 시작·메뉴·편집 입구는 [RoutineCardStyle]마다 다르다.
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
            onStartRoutine = { events += "start:$it" },
            onOpenMenu = { events += "menu:$it" },
            onMenuDismissed = { events += "dismiss" },
            onOpenDates = { events += "dates:$it" },
            onDeleteRequested = { events += "delete:$it" },
        )

    @Test
    fun appBarIconsCreateAndRecommend() {
        show(RoutineCardStyle.MENU)

        composeRule.onNodeWithContentDescription("새 루틴 만들기").performClick()
        composeRule.onNodeWithContentDescription("꾸기에게 루틴 추천받기").performClick()

        assertEquals(listOf("create", "recommend"), events)
        composeRule.onNodeWithText("새 루틴 직접 만들기").assertDoesNotExist()
        composeRule.onNodeWithText("루틴을 눌러 고쳐요").assertDoesNotExist()
    }

    /** A: 카드에 시작 단추가 없고 카드를 누르면 메뉴가 열린다 */
    @Test
    fun menuStyleCardOpensMenu() {
        show(RoutineCardStyle.MENU)

        composeRule.onNodeWithContentDescription("푸시 데이 시작").assertDoesNotExist()
        composeRule.onNodeWithText("푸시 데이").performClick()

        assertEquals(listOf("menu:1"), events)
    }

    /** A: 메뉴 맨 위의 "시작하기"가 메뉴를 닫고 시작한다 */
    @Test
    fun menuStyleSheetStarts() {
        show(RoutineCardStyle.MENU, menuRoutineId = 1)

        composeRule.onNodeWithText("시작하기").performClick()

        assertEquals(listOf("dismiss", "start:1"), events)
    }

    /** A·C: 연결이 없으면 메뉴의 날짜에 넣기·고치기·삭제를 막고 시작은 남긴다 */
    @Test
    fun menuOfflineKeepsOnlyStart() {
        show(RoutineCardStyle.MENU, menuRoutineId = 1, isOnline = false)

        composeRule.onNodeWithText("시작하기").assertIsEnabled()
        composeRule.onNodeWithText("날짜에 넣기").assertIsNotEnabled()
        composeRule.onNodeWithText("고치기").assertIsNotEnabled()
        composeRule.onNodeWithText("루틴 삭제").assertIsNotEnabled()
    }

    /** B: 카드를 누르면 편집, 카드의 시작과 달력 단추. 메뉴는 열리지 않는다 */
    @Test
    fun buttonsStyleCardActions() {
        show(RoutineCardStyle.BUTTONS, menuRoutineId = 1)

        composeRule.onNodeWithText("시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("푸시 데이").performClick()
        composeRule.onNodeWithContentDescription("푸시 데이 시작").performClick()
        composeRule.onNodeWithContentDescription("푸시 데이 날짜에 넣기").performClick()

        assertEquals(listOf("open:1", "start:1", "dates:1"), events)
    }

    /** B: 연결이 없으면 달력 단추를 막고 시작은 남긴다 */
    @Test
    fun buttonsStyleOfflineBlocksDates() {
        show(RoutineCardStyle.BUTTONS, isOnline = false)

        composeRule.onNodeWithContentDescription("푸시 데이 날짜에 넣기").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("푸시 데이 시작").assertIsEnabled()
    }

    /** C: 카드의 시작은 바로 시작하고, 카드를 누르면 시작이 없는 메뉴가 열린다 */
    @Test
    fun startAndMenuStyle() {
        show(RoutineCardStyle.START_AND_MENU)

        composeRule.onNodeWithContentDescription("푸시 데이 시작").performClick()
        composeRule.onNodeWithText("푸시 데이").performClick()

        assertEquals(listOf("start:1", "menu:1"), events)
    }

    @Test
    fun startAndMenuSheetHasNoStart() {
        show(RoutineCardStyle.START_AND_MENU, menuRoutineId = 1)

        composeRule.onNodeWithText("시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("루틴 삭제").performClick()

        assertEquals(listOf("delete:1"), events)
    }

    private fun show(
        style: RoutineCardStyle,
        menuRoutineId: Long? = null,
        isOnline: Boolean = true,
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
                        ),
                    actions = actions,
                    isOnline = isOnline,
                    cardStyle = style,
                )
            }
        }
    }

    private companion object {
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
