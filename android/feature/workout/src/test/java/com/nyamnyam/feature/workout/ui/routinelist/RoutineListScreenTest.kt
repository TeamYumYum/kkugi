package com.nyamnyam.feature.workout.ui.routinelist

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 리뷰 F7(플랜 S15P31E101-358 T9·T11 보강). 진행 횟수를 모르는 응답에서도 첫 주·다음 주 목표 안내는 보인다 */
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
