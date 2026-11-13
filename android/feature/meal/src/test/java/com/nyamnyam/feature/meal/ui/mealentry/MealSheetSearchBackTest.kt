package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.RecognizedRegion
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.FoodPage
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealedit.FakeMealMutationRepository
import com.nyamnyam.feature.meal.ui.mealedit.MealEditNavigation
import com.nyamnyam.feature.meal.ui.mealedit.MealEditRoute
import com.nyamnyam.feature.meal.ui.mealedit.MealEditViewModel
import com.nyamnyam.feature.meal.ui.mealedit.TestClock
import com.nyamnyam.feature.meal.ui.mealphoto.GMealPhotoConfirmContent
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoConfirmViewModel
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoConfirmViewModelTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/**
 * 음식 시트의 `다른 음식 검색`으로 음식 찾기에 갔다가 돌아오는 흐름. 사진 확인, 추천 기록, 식사 고치기 세 경로가 같게 동작하는지 본다.
 * 뒤로 돌아오면 같은 음식의 시트가 친 그램째 다시 열리고, 화면을 돌려도 같다. 찾기에서 음식을 고르면 행이 바뀌고 시트 없이 돌아온다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealSheetSearchBackTest {
    @get:Rule val composeRule = createComposeRule()

    private val tuna = Food(77, "참치김밥", BigDecimal("180"), BigDecimal("25"), BigDecimal("7"), BigDecimal("6"))
    private val searchViewModel =
        FoodSearchViewModel(FakeFoodSearchRepository { _, page -> FoodPage(listOf(tuna), page, 1) })
    private val restoration = StateRestorationTester(composeRule)

    // 사진 확인
    private val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    private val rice =
        RecognizedFood(
            rank = 1,
            foodId = 1203,
            name = "공깃밥",
            grams = 210,
            nutrition = zero,
            nutritionPer100g = Nutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
        )
    private val tofu = RecognizedFood(rank = 2, foodId = 88, name = "순두부찌개", grams = 400, nutrition = zero, nutritionPer100g = zero)
    private val photoViewModel =
        MealPhotoConfirmViewModel(MealPhotoConfirmViewModelTest.FakeSaveRepository(), TestClock(LocalDateTime.of(2026, 10, 27, 12, 30)))

    private fun setPhoto() {
        val recognition = MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice, tofu))))
        restoration.setContent {
            GTheme { GMealPhotoConfirmContent(recognition, null, {}, {}, photoViewModel, searchViewModel, Modifier) }
        }
    }

    // 추천 기록
    private val entryViewModel = MealEntryViewModel(MealPhotoConfirmViewModelTest.FakeSaveRepository())
    private val bibimbap =
        MealEntryFood(
            key = "suggested:0",
            catalogId = 7,
            name = "비빔밥",
            nutritionPer100g = MealNutrition(BigDecimal("150"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4")),
        )

    private fun setEntry() {
        restoration.setContent {
            PrefilledMealEntryRoute(bibimbap, 250, {}, {}, viewModel = entryViewModel, foodSearchViewModel = searchViewModel)
        }
    }

    // 식사 고치기. 기록은 비빔밥 300g, 집 반찬, 된장국 200g이다
    private val editViewModel =
        MealEditViewModel(SavedStateHandle(mapOf(MealEditNavigation.ARG_MEAL_ID to 42L)), FakeMealMutationRepository(), TestClock())

    private fun setEdit() {
        restoration.setContent {
            MealEditRoute({}, {}, {}, viewModel = editViewModel, foodSearchViewModel = searchViewModel)
        }
    }

    @Test
    fun photoBackFromSearchReopensSheetWithChosenCandidateAndTypedGrams() {
        setPhoto()
        composeRule.onNodeWithText("공깃밥").performClick()
        composeRule.onNode(hasText("순두부찌개") and isSelectable()).performClick()
        typeGramsAndGoBack("325")

        composeRule.onNode(hasText("순두부찌개") and isSelectable()).assertIsSelected()
        assertEquals(
            "시트에서 확인하기 전이라 목록은 그대로다",
            "공깃밥",
            photoViewModel.uiState.value.foods
                .single()
                .name,
        )
        confirmSheet()
        val food =
            photoViewModel.uiState.value.foods
                .single()
        assertEquals("순두부찌개", food.name)
        assertEquals("325", food.gramsInput)
    }

    @Test
    fun entryBackFromSearchReopensSheetWithTypedGrams() {
        setEntry()
        composeRule.onNodeWithText("비빔밥").performClick()
        typeGramsAndGoBack("185")

        confirmSheet()
        assertEquals(
            "185",
            entryViewModel.uiState.value.foods
                .single()
                .gramsInput,
        )
    }

    @Test
    fun editBackFromSearchReopensSheetWithTypedGrams() {
        setEdit()
        composeRule.onNodeWithText("비빔밥").performClick()
        typeGramsAndGoBack("225")

        confirmSheet()
        assertEquals(
            "225",
            editViewModel.uiState.value.items
                .first()
                .gramsInput,
        )
    }

    @Test
    fun photoPickInSearchReplacesRowAndReturnsWithoutSheet() {
        setPhoto()
        composeRule.onNodeWithText("공깃밥").performClick()
        pickTunaInSearch()

        assertEquals(
            "참치김밥",
            photoViewModel.uiState.value.foods
                .single()
                .name,
        )
    }

    @Test
    fun entryPickInSearchReplacesRowAndReturnsWithoutSheet() {
        setEntry()
        composeRule.onNodeWithText("비빔밥").performClick()
        pickTunaInSearch()

        assertEquals(
            "참치김밥",
            entryViewModel.uiState.value.foods
                .single()
                .name,
        )
    }

    @Test
    fun editPickInSearchReplacesRowAndReturnsWithoutSheet() {
        setEdit()
        composeRule.onNodeWithText("비빔밥").performClick()
        pickTunaInSearch()

        assertEquals(
            "참치김밥",
            editViewModel.uiState.value.items
                .first()
                .name,
        )
    }

    /** 열린 시트에서 [grams]를 키패드로 치고 음식 찾기로 간 뒤, 화면을 돌리고 상단 ←로 돌아온다. 같은 시트가 친 그램째 열려 있어야 한다 */
    private fun typeGramsAndGoBack(grams: String) {
        grams.forEach { composeRule.onNode(hasText(it.toString()) and hasClickAction()).performClick() }
        composeRule.onNodeWithText(grams).assertExists()
        composeRule.onNodeWithText("다른 음식 검색").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("음식 바꾸기").assertExists()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("음식 바꾸기").assertExists()
        composeRule.onNodeWithContentDescription("뒤로").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("음식 바꾸기").assertDoesNotExist()
        composeRule.onNodeWithText("다른 음식 검색").assertExists()
        composeRule.onNodeWithText(grams).assertExists()
    }

    private fun confirmSheet() {
        composeRule.onNodeWithText("확인").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("다른 음식 검색").assertDoesNotExist()
    }

    /** 열린 시트에서 음식 찾기로 가 `참치김밥`을 고른다. 확인 화면으로 돌아오며 시트는 열리지 않는다 */
    private fun pickTunaInSearch() {
        composeRule.onNodeWithText("다른 음식 검색").performClick()
        composeRule.waitForIdle()
        searchViewModel.onKeywordChanged("참치")
        // 검색어 입력은 잠깐 기다렸다가 찾는다
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        composeRule.waitForIdle()
        composeRule.onNode(hasText("참치김밥") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("음식 바꾸기").assertDoesNotExist()
        composeRule.onNodeWithText("참치김밥").assertExists()
        composeRule.onNodeWithText("다른 음식 검색").assertDoesNotExist()
        assertTrue(
            searchViewModel.uiState.value.keyword
                .isEmpty(),
        )
    }
}
