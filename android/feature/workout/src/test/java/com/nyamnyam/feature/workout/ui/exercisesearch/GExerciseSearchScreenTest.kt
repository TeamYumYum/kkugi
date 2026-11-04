package com.nyamnyam.feature.workout.ui.exercisesearch

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GExerciseSearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectsSingleExercise() {
        val selected = mutableListOf<Long>()
        val exercise = Exercise(42, "벤치프레스", "Bench Press", BodyPart.CHEST, Equipment.BARBELL, RecordType.WEIGHT_REPS, WeightType.EXTERNAL)
        composeRule.setContent {
            GTheme {
                GExerciseSearchScreen(
                    ExerciseSearchUiState(isLoading = false, hasCatalog = true, exercises = listOf(exercise)),
                    onBack = {},
                    onKeywordChanged = {},
                    onBodyPartSelected = {},
                    onRefresh = {},
                    onExerciseSelected = { selected += it },
                )
            }
        }
        composeRule.onNodeWithText("벤치프레스").performClick()
        assertEquals(listOf(42L), selected)
    }

    /** 플랜 S15P31E101-487의 T10. 칩 줄은 가로로 넘기므로 끝에 있는 유산소 칩까지 넘겨서 누른다 */
    @Test
    fun cardioChipShown() {
        val selected = mutableListOf<BodyPart?>()
        composeRule.setContent {
            GTheme {
                GExerciseSearchScreen(
                    ExerciseSearchUiState(isLoading = false, hasCatalog = true, exercises = emptyList()),
                    onBack = {},
                    onKeywordChanged = {},
                    onBodyPartSelected = { selected += it },
                    onRefresh = {},
                    onExerciseSelected = {},
                )
            }
        }
        composeRule.onNodeWithText("유산소").performScrollTo().performClick()
        assertEquals(listOf(BodyPart.CARDIO), selected)
    }
}
