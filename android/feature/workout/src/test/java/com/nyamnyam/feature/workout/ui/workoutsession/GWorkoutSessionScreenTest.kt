package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        composeRule.onNodeWithText("+30초").performScrollTo().performClick()
        assertEquals(1, extended)
        composeRule.onNodeWithText("+15초").assertDoesNotExist()
    }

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
