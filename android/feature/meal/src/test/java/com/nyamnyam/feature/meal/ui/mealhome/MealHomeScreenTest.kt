package com.nyamnyam.feature.meal.ui.mealhome

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.FakeMealRepository.Companion.ZERO
import com.nyamnyam.feature.meal.data.FakeMealRepository.Companion.meal
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.Nutrition
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/** 플랜 S15P31E101-249의 인수 테스트 T12에서 T15까지와 S15P31E101-383의 T4·T5 */
@RunWith(RobolectricTestRunner::class)
class MealHomeScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 10, 26)

    private fun string(
        id: Int,
        vararg args: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun setScreen(
        state: MealHomeUiState,
        actions: MealHomeActions = MealHomeActions(),
    ) {
        composeRule.setContent { KkugiTheme { MealHomeScreen(uiState = state, actions = actions) } }
    }

    @Test
    fun showsGroupedMealsAndTotals() {
        val meals =
            listOf(
                meal(1, "BREAKFAST", LocalTime.of(8, 12), listOf("그릭요거트", "그래놀라"), kcal = 420),
                meal(2, "LUNCH", LocalTime.of(12, 31), listOf("비빔밥"), kcal = 560),
            )
        val total = Nutrition(BigDecimal(1840), BigDecimal("234.04"), BigDecimal("84.5"), BigDecimal("55"))
        setScreen(MealHomeUiState(today = today, day = DailyMeals(today, meals, total)))

        composeRule.onNodeWithText(string(R.string.meal_home_total_today)).assertExists()
        composeRule.onNodeWithText("1,840kcal").assertExists()
        composeRule.onNodeWithText("탄수화물 234g").assertExists()
        composeRule.onNodeWithText("단백질 84.5g").assertExists()
        composeRule.onNodeWithText("지방 55g").assertExists()
        composeRule.onNodeWithText("아침").assertExists()
        composeRule.onNodeWithText("그릭요거트, 그래놀라").assertExists()
        composeRule.onNodeWithText("08:12").assertExists()
        // 테스트 창이 작아 아래 항목은 스크롤해야 그려진다
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("비빔밥"))
        composeRule.onNodeWithText("점심").assertExists()
        // 점심 묶음 머리의 합계와 식사 줄의 칼로리
        composeRule.onAllNodesWithText("560kcal").assertCountEquals(2)
    }

    @Test
    fun totalShowsTarget() {
        val total = ZERO.copy(kcal = BigDecimal(1620))
        setScreen(MealHomeUiState(today = today, day = DailyMeals(today, emptyList(), total, targetKcal = BigDecimal("1850.4"))))

        composeRule.onNodeWithText("1,620 / 1,850kcal").assertExists()
    }

    @Test
    fun totalWithoutTarget() {
        val total = ZERO.copy(kcal = BigDecimal(1620))
        setScreen(MealHomeUiState(today = today, day = DailyMeals(today, emptyList(), total)))

        composeRule.onNodeWithText("1,620kcal").assertExists()
        composeRule.onAllNodesWithText("/", substring = true).assertCountEquals(0)
    }

    @Test
    fun recordButtonOnlyToday() {
        var recorded = 0
        var state by mutableStateOf(MealHomeUiState(today = today, day = DailyMeals(today, emptyList(), ZERO)))
        composeRule.setContent { KkugiTheme { MealHomeScreen(uiState = state, actions = MealHomeActions(onRecord = { recorded++ })) } }

        composeRule.onNodeWithText(string(R.string.meal_home_record)).performClick()
        assertEquals(1, recorded)

        val past = LocalDate.of(2026, 10, 20)
        state = MealHomeUiState(today = today, selectedDate = past, day = DailyMeals(past, emptyList(), ZERO))
        composeRule.waitForIdle()
        composeRule.onNodeWithText(string(R.string.meal_home_record)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_home_total_date, 10, 20)).assertExists()
    }

    @Test
    fun failureShowsRetry() {
        var retried = 0
        setScreen(MealHomeUiState(today = today, failure = MealHomeFailure.NETWORK), MealHomeActions(onRetry = { retried++ }))

        composeRule.onNodeWithText(string(R.string.meal_home_network_failed)).assertExists()
        composeRule.onNodeWithText(string(R.string.meal_home_retry)).performClick()
        assertEquals(1, retried)
    }

    @Test
    fun emptyShowsMessage() {
        setScreen(MealHomeUiState(today = today, day = DailyMeals(today, emptyList(), ZERO)))

        composeRule.onNodeWithText(string(R.string.meal_home_empty_today)).assertExists()
        composeRule.onNodeWithText("0kcal").assertExists()
    }

    @Test
    fun loadingIsAnnounced() {
        setScreen(MealHomeUiState(today = today, isLoading = true))

        composeRule.onNodeWithContentDescription(string(R.string.meal_home_loading)).assertExists()
    }

    @Test
    fun selectingDayCallsCallback() {
        val selected = mutableListOf<LocalDate>()
        setScreen(MealHomeUiState(today = today, isLoading = true), MealHomeActions(onDateSelected = { selected += it }))

        // 오늘은 2026-10-26(월)이라 같은 주의 화요일(10-27)은 미래다
        composeRule.onNodeWithContentDescription("10월 27일 화요일").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.meal_home_next_week)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.meal_home_previous_week)).performClick()
        composeRule.onNodeWithContentDescription("10월 26일 월요일").performClick()
        assertEquals(listOf(today), selected)
    }

    /** 플랜 S15P31E101-255의 인수 테스트 T17. 식사 줄을 누르면 그 식사 ID로 상세를 연다 */
    @Test
    fun mealRowOpensDetail() {
        val opened = mutableListOf<Long>()
        val meals = listOf(meal(41, "BREAKFAST", LocalTime.of(8, 12), listOf("김밥"), kcal = 210))
        setScreen(MealHomeUiState(today = today, day = DailyMeals(today, meals, ZERO)), MealHomeActions(onOpenMeal = { opened += it }))

        composeRule.onNodeWithText("김밥").performClick()

        assertEquals(listOf(41L), opened)
    }

    /**
     * 플랜 S15P31E101-402의 인수 테스트 T7. 오프라인이면 "기록하기"가 사용할 수 없다고 읽히되 누름은 받는다.
     * 누름을 받아야 ViewModel이 이유를 알릴 수 있다(REQ-MEAL-13)
     */
    @Test
    fun offlineRecordButtonLooksUnavailableAndStillClickable() {
        var recorded = 0
        setScreen(
            MealHomeUiState(today = today, day = DailyMeals(today, emptyList(), ZERO), isOffline = true),
            MealHomeActions(onRecord = { recorded++ }),
        )

        val record = composeRule.onNode(hasContentDescription(string(R.string.meal_home_record)) and hasClickAction())
        record.assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(R.string.meal_home_record_unavailable_state)),
        )
        record.performClick()

        assertEquals(1, recorded)
    }
}
