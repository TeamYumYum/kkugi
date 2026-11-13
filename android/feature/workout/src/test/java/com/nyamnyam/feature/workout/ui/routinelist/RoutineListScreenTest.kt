package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 리뷰 F7(플랜 S15P31E101-358 T9·T11 보강). 진행 횟수를 모르는 응답에서도 첫 주·다음 주 목표 안내는 보인다.
 * 플랜 S15P31E101-670 T6: 내 루틴(W18·W19)에는 운동 시작 입구가 없다
 */
@RunWith(RobolectricTestRunner::class)
class RoutineListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun unknownProgressKeepsNextWeekGuide() {
        show(FakeWeeklyWorkoutRepository.configured(thisWeek = 3, nextWeek = 4, counted = null))

        composeRule.onNodeWithText("목표 주 3회").assertExists()
        composeRule.onNodeWithText("이번 주 운동 횟수를 지금 확인할 수 없어요. 잠시 뒤 다시 확인해 주세요.").assertExists()
        composeRule.onNodeWithText("다음 주부터 주 4회").assertExists()
    }

    @Test
    fun unknownProgressKeepsFirstWeekGuide() {
        show(FakeWeeklyWorkoutRepository.configured(thisWeek = 1, nextWeek = 4, counted = null, firstWeek = true))

        composeRule.onNodeWithText("첫 주는 1회만 운동해도 달성이에요.").assertExists()
        composeRule.onNodeWithText("다음 주부터 주 4회").assertExists()
    }

    /** T6: 루틴 줄에 "시작"이 없고, ⋯ 메뉴에 "바로 시작하기"가 없다. 날짜에 넣기·고치기·루틴 삭제는 남는다 */
    @Test
    fun routineListHasNoStart() {
        val routines =
            listOf(Routine(id = 1, name = "푸시 데이", exercises = emptyList()), Routine(id = 2, name = "풀 데이", exercises = emptyList()))
        composeRule.setContent {
            GTheme {
                GRoutineListScreen(
                    uiState = RoutineListUiState(routines = routines, isLoading = false, menuRoutineId = 1),
                    actions = RoutineListActions(),
                )
            }
        }

        composeRule.onNodeWithContentDescription("푸시 데이 시작").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("풀 데이 시작").assertDoesNotExist()
        composeRule.onNodeWithText("시작").assertDoesNotExist()
        composeRule.onNodeWithText("바로 시작하기").assertDoesNotExist()
        composeRule.onNodeWithText("날짜에 넣기").assertExists()
        composeRule.onNodeWithText("고치기").assertExists()
        composeRule.onNodeWithText("루틴 삭제").assertExists()
    }

    private fun show(goal: WeeklyGoal) {
        composeRule.setContent {
            KkugiTheme {
                RoutineListScreen(
                    uiState = RoutineListUiState(isLoading = false, goal = GoalCard.Loaded(goal)),
                    onBack = {},
                    onRefresh = {},
                    onOpenRoutine = {},
                    onCreateRoutine = {},
                )
            }
        }
    }
}
