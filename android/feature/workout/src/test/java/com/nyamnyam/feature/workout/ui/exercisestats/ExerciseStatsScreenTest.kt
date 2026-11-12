package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.ExercisePick
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/** 무게 의미별 PR 표시(D25·D26). 맨몸 추가는 "+10kg"·"맨몸"이고 추정 최대 1회가 없으며, 보조 무게는 PR 대신 이유를 적는다 */
@RunWith(RobolectricTestRunner::class)
class ExerciseStatsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val records =
        listOf(
            PersonalRecordResponse(8, BigDecimal("10"), PersonalRecordResponse.Kind.RECORD, "2026-11-03T20:00:00+09:00", 30),
            PersonalRecordResponse(12, BigDecimal("0"), PersonalRecordResponse.Kind.RECORD, "2026-11-10T20:00:00+09:00", 31),
        )

    private fun prTab(weightType: WeightType) =
        ExerciseStatsUiState(
            exerciseId = 2,
            isLoading = false,
            name = "딥스",
            weightType = weightType,
            tab = StatsTab.PR,
            prs = StatsPrs(isLoading = false, records = if (weightType == WeightType.ASSISTANCE) emptyList() else records),
        )

    @Test
    fun additionalPrsShowAddedWeightAndBodyweight() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(prTab(WeightType.ADDITIONAL)) } }

        composeRule.onNodeWithContentDescription("8회, +10kg, 11월 3일").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("12회, 맨몸, 11월 10일").assertIsDisplayed()
        composeRule.onNodeWithText("추정 최대 1회", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("맨몸 운동은 더한 무게끼리 비교해요. 몸무게는 더하지 않아요.").assertIsDisplayed()
    }

    @Test
    fun externalPrsShowKgAndOneRepMax() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(prTab(WeightType.EXTERNAL)) } }

        composeRule.onNodeWithContentDescription("8회, 10kg, 11월 3일").assertIsDisplayed()
        composeRule.onNodeWithText("추정 최대 1회", substring = true).assertIsDisplayed()
    }

    @Test
    fun assistanceShowsReasonInsteadOfPrs() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(prTab(WeightType.ASSISTANCE)) } }

        composeRule.onNodeWithText("보조 무게 운동은 아직 기록을 세지 않아요").assertIsDisplayed()
        composeRule.onNodeWithText("반복 횟수마다 가장 무거운 기록이에요", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("아직 기록이 없어요").assertDoesNotExist()
    }

    /** W53 줄 오른쪽: 맨몸 추가는 "12회 맨몸", 보조 무게는 "—" */
    @Test
    fun pickRowsFormatByWeightType() {
        fun row(
            id: Long,
            name: String,
            weightType: WeightType,
            pr: PersonalRecordResponse?,
        ) = ExercisePickRow(
            ExercisePick(id, name, RecordType.WEIGHT_REPS, weightType, LocalDate.of(2026, 11, 10)),
            bodyPart = null,
            pr = pr,
            prLoaded = true,
        )
        val state =
            ExercisePickUiState(
                isLoading = false,
                rows =
                    listOf(
                        row(1, "딥스", WeightType.ADDITIONAL, records[1]),
                        row(2, "중량 풀업", WeightType.ADDITIONAL, records[0]),
                        row(3, "어시스트 풀업", WeightType.ASSISTANCE, null),
                    ),
            )
        composeRule.setContent { GTheme { ExercisePickScreen(state) } }

        composeRule.onNodeWithText("12회 맨몸", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("8회 +10kg", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("—", useUnmergedTree = true).assertIsDisplayed()
    }
}
