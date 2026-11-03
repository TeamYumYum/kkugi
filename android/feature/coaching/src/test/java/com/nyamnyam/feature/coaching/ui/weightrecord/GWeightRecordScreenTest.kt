package com.nyamnyam.feature.coaching.ui.weightrecord

import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class GWeightRecordScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun inputAndSaveAtLargeFont() {
        var typed = ""
        var saved = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.3f)) {
                GTheme {
                    GWeightRecordScreen(
                        WeightRecordUiState(
                            status = WeightRecordStatus.LOADED,
                            value = BigDecimal("70"),
                            editing = WeightEditing("301", WeightError.OUT_OF_RANGE),
                        ),
                        WeightRecordActions(onEditingChange = { typed = it }, onSave = { saved++ }),
                        SnackbarHostState(),
                        modifier = Modifier.width(360.dp),
                    )
                }
            }
        }
        composeRule.onNodeWithText("301").performTextReplacement("72")
        composeRule.onNodeWithText(WeightRecordTexts.inputError(WeightError.OUT_OF_RANGE)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("오늘 체중 기록").performScrollTo().performClick()
        assertEquals("72", typed)
        assertEquals(1, saved)
    }

    @Test
    fun loadFailureCanRetry() {
        var retried = 0
        composeRule.setContent {
            GTheme {
                GWeightRecordScreen(
                    WeightRecordUiState(status = WeightRecordStatus.LOAD_FAILED),
                    WeightRecordActions(onRetryLoad = { retried++ }),
                    SnackbarHostState(),
                )
            }
        }
        composeRule.onNodeWithText(WeightRecordTexts.RETRY).performClick()
        assertEquals(1, retried)
    }
}
