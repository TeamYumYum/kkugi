package com.nyamnyam.feature.meal.ui.mealphoto

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.FakeMealPhotoRepository
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.model.FoodPage
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealedit.TestClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDateTime

/**
 * Route가 사진·확인·검색 ViewModel을 잇는 부분(S15P31E101-262 리뷰 F1·F2). 서버가 지금 인식 실패만 돌려주어
 * 실기기에서 확인할 수 없는 후보 바꾸기와, 검색 선택이 남아 바꾸기가 더하기로 바뀌는 경우를 실제 ViewModel로 확인한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h2400dp")
class MealPhotoRouteTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    private val rice =
        RecognizedFood(
            1,
            1203,
            "쌀밥",
            210,
            Nutrition(BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")),
            Nutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
        )
    private val stew = RecognizedFood(2, null, "돼지고기김치찌개", 0, zero, zero)
    private val photoRepository = FakeMealPhotoRepository()
    private val saveRepository = MealPhotoConfirmViewModelTest.FakeSaveRepository()
    private val searchRepository =
        FakeFoodSearchRepository { _, page ->
            FoodPage(listOf(FakeFoodSearchRepository.food(55, "현미밥"), FakeFoodSearchRepository.food(7, "김밥")), page, 2)
        }
    private val confirmViewModel = MealPhotoConfirmViewModel(saveRepository, TestClock(LocalDateTime.of(2026, 10, 27, 12, 30)))
    private val searchViewModel = FoodSearchViewModel(searchRepository)
    private var backs = 0
    private var saved = 0

    private fun showRecognized() {
        val photoViewModel = MealPhotoViewModel(photoRepository, SavedStateHandle())
        photoRepository.recognizeResults += { MealPhotoRecognition(42, recognized = true, foods = listOf(rice, stew)) }
        composeRule.setContent {
            KkugiTheme {
                MealPhotoRoute(
                    onBack = { backs++ },
                    onSaved = { saved++ },
                    viewModel = photoViewModel,
                    confirmViewModel = confirmViewModel,
                    foodSearchViewModel = searchViewModel,
                )
            }
        }
        photoViewModel.onPhotoPicked("content://picked/1")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.meal_photo_send)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_title)).assertExists()
    }

    /** 검색은 입력이 멈춘 뒤 읽으므로 메인 루퍼의 시간을 넘긴다 */
    private fun search(keyword: String) {
        searchViewModel.onKeywordChanged(keyword)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        composeRule.waitForIdle()
    }

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    @Test
    fun replacingCandidateKeepsRankEvenAfterAbandonedAddSearch() {
        showRecognized()

        // 더하려고 음식을 골랐다가 뒤로 닫는다. 이 선택은 남지 않아야 한다
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_search)).performClick()
        search("밥")
        composeRule.onNodeWithText("현미밥").performClick()
        composeRule.onNodeWithText(text(R.string.food_search_continue)).assertExists()
        pressBack()
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_title)).assertExists()
        assertEquals(2, confirmViewModel.uiState.value.foods.size)
        assertEquals("닫으면 고른 음식을 비운다", emptyList<Any>(), searchViewModel.uiState.value.selectedFoods)

        // 쌀밥 후보를 바꾼다. 바꾸기 검색에는 담기 표시와 "계속"이 없고, 누르면 바로 바뀐다
        composeRule.onAllNodesWithText("바꾸기")[0].performClick()
        search("현미")
        composeRule.onAllNodesWithText(text(R.string.food_search_continue)).assertCountEquals(0)
        composeRule.onNodeWithText("현미밥").performClick()

        val foods = confirmViewModel.uiState.value.foods
        assertEquals(listOf("현미밥", "돼지고기김치찌개"), foods.map { it.name })
        assertEquals(listOf(1, 2), foods.map { it.candidateRank })
        assertEquals(55L, foods[0].catalogId)
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_title)).assertExists()
    }

    @Test
    fun addedFoodsComeWithoutRankAndSaveLeadsToMealTab() {
        showRecognized()

        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_search)).performClick()
        search("김")
        composeRule.onNodeWithText("김밥").performClick()
        composeRule.onNodeWithText(text(R.string.food_search_continue)).performClick()
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_save)).performClick()
        composeRule.waitForIdle()

        val input = saveRepository.inputs.single()
        assertEquals(42L, input.photoRecognitionId)
        assertEquals(listOf(1, 2, null), input.items.map { it.candidateRank })
        assertEquals(7L, input.items[2].foodId)
        composeRule.onNodeWithText("점심 기록 완료!").assertExists()
        // 완료 화면의 뒤로 가기와 확인 모두 식단 탭으로 보낸다
        pressBack()
        composeRule.onNodeWithText("확인").performClick()
        assertEquals(2, saved)
        assertEquals(0, backs)
    }

    @Test
    fun backAsksBeforeLeavingAndSearchBackOnlyClosesSearch() {
        showRecognized()

        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_search)).performClick()
        pressBack()
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_title)).assertExists()
        assertFalse(confirmViewModel.uiState.value.isSearching)

        pressBack()
        composeRule.onNodeWithText(text(R.string.meal_photo_discard_dismiss)).performClick()
        assertEquals(0, backs)
        pressBack()
        composeRule.onNodeWithText(text(R.string.meal_photo_discard_confirm)).performClick()
        assertEquals(1, backs)
        assertEquals(0, saved)
        assertEquals(0, saveRepository.inputs.size)
    }

    private fun text(
        @StringRes id: Int,
    ): String = composeRule.activity.getString(id)
}
