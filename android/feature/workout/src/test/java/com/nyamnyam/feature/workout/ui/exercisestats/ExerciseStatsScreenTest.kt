package com.nyamnyam.feature.workout.ui.exercisestats

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.workout.data.ExerciseDay
import com.nyamnyam.feature.workout.data.ExercisePick
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.LocalDate

/**
 * 무게 의미별 PR 표시(D25·D26). 맨몸 추가는 "+10kg"·"맨몸"이고 추정 최대 1회가 없으며, 보조 무게는 PR 대신 이유를 적는다.
 * 변화 탭은 큰 숫자 옆 차이 칩, 그래프 기간 안내, 날짜별 다섯 날과 더 보기를 본다(T11-T13)
 */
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

    /** 1일부터 하루씩 운동한 날들. 최고 무게는 [weights] 순서다 */
    private fun days(vararg weights: String) =
        weights.mapIndexed { index, weight ->
            val kg = BigDecimal(weight)
            ExerciseDay(LocalDate.of(2026, 11, index + 1), kg, kg.multiply(BigDecimal.TEN), listOf(10), "s$index", null)
        }

    private fun changeTab(days: List<ExerciseDay>) = ExerciseStatsUiState(exerciseId = 1, isLoading = false, name = "벤치프레스", days = days)

    /** T11: 최근 두 날 80 → 82.5kg이면 "지난번보다 +2.5kg" */
    @Test
    fun changePillShowsIncrease() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(changeTab(days("80", "82.5"))) } }

        composeRule.onNodeWithText("지난번보다 +2.5kg").assertIsDisplayed()
    }

    /** T11: 최근 두 날 80 → 80kg이면 "지난번과 같아요" */
    @Test
    fun changePillShowsSame() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(changeTab(days("80", "80"))) } }

        composeRule.onNodeWithText("지난번과 같아요").assertIsDisplayed()
    }

    /** T11: 최근 두 날 82.5 → 80kg이면 회색 "지난번보다 −2.5kg" */
    @Test
    fun changePillShowsDecrease() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(changeTab(days("82.5", "80"))) } }

        composeRule.onNodeWithText("지난번보다 −2.5kg").assertIsDisplayed()
    }

    /** T11: 기록이 하루뿐이면 칩이 없다 */
    @Test
    fun changePillHiddenForSingleDay() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(changeTab(days("80"))) } }

        composeRule.onNodeWithText("지난번", substring = true).assertDoesNotExist()
    }

    /** 차이는 큰 숫자의 날에서 앞 날을 뺀 값이다. 볼륨은 볼륨끼리, 앞 날이 없으면 null */
    @Test
    fun selectedChangeComparesWithPreviousDay() {
        val state = changeTab(days("80", "85", "82.5"))

        assertEquals(BigDecimal("-2.5"), state.selectedChange)
        assertEquals(BigDecimal("50"), state.copy(metric = StatsMetric.VOLUME, selectedIndex = 1).selectedChange)
        assertNull(state.copy(selectedIndex = 0).selectedChange)
    }

    /** T12: 그래프 아래 "최근 10번 · 운동한 날마다" */
    @Test
    fun chartShowsRange() {
        composeRule.setContent { GTheme { ExerciseStatsScreen(changeTab(days("80", "82.5"))) } }

        composeRule.onNodeWithText("최근 10번 · 운동한 날마다").assertExists()
    }

    /** T13: 운동한 날이 7번이면 최근 5줄과 "날짜 더 보기 · 2개", 누르면 7줄 모두 */
    @Test
    fun dayListShowsFiveThenAll() {
        val days = days("60", "62.5", "65", "67.5", "70", "72.5", "75")
        composeRule.setContent { GTheme { ExerciseStatsScreen(changeTab(days)) } }
        val scroll = composeRule.onNode(hasScrollToNodeAction())

        scroll.performScrollToNode(hasText("날짜 더 보기 · 2개"))
        days.drop(2).forEach { composeRule.onNodeWithText(it.date.statsShortWithDay()).assertExists() }
        days.take(2).forEach { composeRule.onNodeWithText(it.date.statsShortWithDay()).assertDoesNotExist() }

        composeRule.onNodeWithText("날짜 더 보기 · 2개").performClick()
        days.forEach { composeRule.onNodeWithText(it.date.statsShortWithDay()).assertExists() }
        composeRule.onNodeWithText("날짜 더 보기", substring = true).assertDoesNotExist()
    }
}
