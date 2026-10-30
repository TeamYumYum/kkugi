package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.NUTRITION
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.detail
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.photo
import com.nyamnyam.feature.meal.data.model.MealDetailItem
import com.nyamnyam.feature.meal.data.model.MealPhoto
import com.nyamnyam.feature.meal.data.model.RecognitionCandidate
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

/** 플랜 S15P31E101-255의 인수 테스트 T13에서 T16까지와 S15P31E101-388의 T8 */
@RunWith(RobolectricTestRunner::class)
class MealDetailScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 10, 26)

    private fun string(
        id: Int,
        vararg args: Any,
    ): String = RuntimeEnvironment.getApplication().getString(id, *args)

    private fun setScreen(
        state: MealDetailUiState,
        actions: MealDetailActions = MealDetailActions(),
    ) {
        composeRule.setContent { KkugiTheme { MealDetailScreen(uiState = state, actions = actions) } }
    }

    private fun scrollTo(text: String) {
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun showsItemsAndTotals() {
        val items =
            listOf(
                MealDetailItem("비빔밥", 300, NUTRITION, candidateRank = null),
                MealDetailItem("집 반찬", null, null, candidateRank = null),
            )
        setScreen(MealDetailUiState(today = today, detail = detail(items = items)))

        composeRule.onNodeWithText("점심").assertExists()
        composeRule.onNodeWithText("10월 26일 (월) 12:31").assertExists()
        composeRule.onNodeWithText("비빔밥, 집 반찬").assertExists()
        composeRule.onNodeWithText("560kcal").assertExists()
        composeRule.onNodeWithText("탄수화물 86g").assertExists()
        composeRule.onNodeWithText("지방 14.3g").assertExists()
        scrollTo("300g · 560kcal")
        composeRule.onNodeWithText("탄 86g · 단 22g · 지 14.3g").assertExists()
        scrollTo(string(R.string.meal_detail_no_nutrition))
        composeRule.onNodeWithText("집 반찬").assertExists()
    }

    @Test
    fun showsRecognitionCandidates() {
        val recognized =
            MealPhoto(
                recognitionId = 7,
                photoUrl = "https://photos.test/meal-photos/7.jpeg",
                status = RecognitionStatus.RECOGNIZED,
                corrected = true,
                candidates =
                    listOf(
                        RecognitionCandidate(1, "돌솥비빔밥", 300, NUTRITION.copy(kcal = BigDecimal(620))),
                        RecognitionCandidate(2, "된장국", 200, NUTRITION.copy(kcal = BigDecimal(80))),
                    ),
            )
        val items = listOf(MealDetailItem("비빔밥", 300, NUTRITION, candidateRank = 1))
        setScreen(MealDetailUiState(today = today, detail = detail(items = items, photo = recognized), photo = MealPhotoState.Failed))

        composeRule.onNodeWithText(string(R.string.meal_detail_photo_failed)).assertExists()
        scrollTo("돌솥비빔밥")
        composeRule.onNodeWithText(string(R.string.meal_detail_recognition_corrected)).assertExists()
        composeRule.onNodeWithText("300g · 620kcal").assertExists()
        composeRule.onNodeWithText("내 기록: 비빔밥").assertExists()
        scrollTo("된장국")
        composeRule.onNodeWithText(string(R.string.meal_detail_candidate_removed)).assertExists()
    }

    @Test
    fun failedRecognitionShowsNotice() {
        val failed = photo(status = RecognitionStatus.FAILED)
        setScreen(MealDetailUiState(today = today, detail = detail(photo = failed), photo = MealPhotoState.Loading))

        composeRule.onNodeWithText(string(R.string.meal_detail_no_photo)).assertDoesNotExist()
        scrollTo(string(R.string.meal_detail_recognition_failed))
        composeRule.onNodeWithText(string(R.string.meal_detail_recognition_corrected)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_recognition_kept)).assertDoesNotExist()
    }

    @Test
    fun legacyPhotoShowsPreparing() {
        val legacy = photo(photoUrl = null)
        setScreen(MealDetailUiState(today = today, detail = detail(photo = legacy), photo = MealPhotoState.Preparing))

        composeRule.onNodeWithText(string(R.string.meal_detail_photo_preparing)).assertExists()
        composeRule.onNodeWithText(string(R.string.meal_detail_photo_failed)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_no_photo)).assertDoesNotExist()
    }

    @Test
    fun noPhotoShowsNotice() {
        setScreen(MealDetailUiState(today = today, detail = detail(photo = null)))

        composeRule.onNodeWithText(string(R.string.meal_detail_no_photo)).assertExists()
        composeRule.onNodeWithText(string(R.string.meal_detail_recognition_header)).assertDoesNotExist()
    }

    @Test
    fun changeButtonsHiddenWithoutCallbacks() {
        setScreen(MealDetailUiState(today = today, detail = detail()))

        composeRule.onNodeWithText(string(R.string.meal_detail_edit)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_delete)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_past_readonly)).assertDoesNotExist()
    }

    @Test
    fun changeButtonsCallCallbacksToday() {
        var edited = 0
        var deleted = 0
        setScreen(
            MealDetailUiState(today = today, detail = detail()),
            MealDetailActions(onEdit = { edited++ }, onDelete = { deleted++ }),
        )

        composeRule.onNodeWithText(string(R.string.meal_detail_edit)).performClick()
        composeRule.onNodeWithText(string(R.string.meal_detail_delete)).performClick()

        assertEquals(1, edited)
        assertEquals(1, deleted)
    }

    @Test
    fun changeButtonsDisabledWhileOffline() {
        setScreen(
            MealDetailUiState(today = today, detail = detail(), offline = true),
            MealDetailActions(onEdit = {}, onDelete = {}),
        )

        composeRule.onNodeWithText(string(R.string.meal_detail_edit)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.meal_detail_delete)).assertIsNotEnabled()
    }

    @Test
    fun pastMealIsReadOnly() {
        setScreen(
            MealDetailUiState(today = today, detail = detail(eatenAt = LocalDateTime.of(2026, 10, 25, 12, 0))),
            MealDetailActions(onEdit = {}, onDelete = {}),
        )

        composeRule.onNodeWithText(string(R.string.meal_detail_edit)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_delete)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_past_readonly)).assertExists()
    }

    @Test
    fun failureShowsRetry() {
        var retried = 0
        setScreen(MealDetailUiState(today = today, failure = MealDetailFailure.NETWORK), MealDetailActions(onRetry = { retried++ }))

        composeRule.onNodeWithText(string(R.string.meal_detail_network_failed)).assertExists()
        composeRule.onNodeWithText(string(R.string.meal_detail_retry)).performClick()

        assertEquals(1, retried)
    }

    @Test
    fun goneShowsBackToList() {
        var back = 0
        setScreen(MealDetailUiState(today = today, gone = true), MealDetailActions(onBack = { back++ }))

        composeRule.onNodeWithText(string(R.string.meal_detail_gone_title)).assertExists()
        composeRule.onNodeWithText(string(R.string.meal_detail_retry)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.meal_detail_back_to_list)).performClick()

        assertEquals(1, back)
    }
}
