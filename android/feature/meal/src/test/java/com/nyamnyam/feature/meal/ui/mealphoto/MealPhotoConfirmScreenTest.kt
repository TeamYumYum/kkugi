package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

// 음식 줄을 한 화면에 모두 그려 바꾸기·빼기 버튼 수를 셀 수 있게 세로로 긴 화면을 쓴다
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h2400dp")
class MealPhotoConfirmScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val now = LocalDateTime.of(2026, 10, 27, 12, 30)
    private val preview = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
    private val rice =
        MealEntryFood(
            key = "photo-item:0",
            catalogId = 1203,
            name = "쌀밥",
            nutritionPer100g = MealNutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
            gramsInput = "210",
            candidateRank = 1,
        )
    private val stew = MealEntryFood(key = "photo-item:1", catalogId = null, name = "돼지고기김치찌개", candidateRank = 2)
    private val added = MealEntryFood(key = "photo-item:2", catalogId = null, name = "집 반찬")
    private val recognized =
        MealPhotoConfirmUiState(
            recognitionId = 42,
            recognized = true,
            foods = listOf(rice, stew, added),
            mealType = MealType.LUNCH,
            mealDate = LocalDate.of(2026, 10, 27),
            timeInput = "12:30",
        )
    private val state = mutableStateOf(MealPhotoConfirmUiState())
    private val calls = mutableListOf<String>()

    private fun setContent(initial: MealPhotoConfirmUiState) {
        state.value = initial
        composeRule.setContent {
            KkugiTheme {
                MealPhotoConfirmScreen(
                    uiState = state.value,
                    preview = preview,
                    actions =
                        MealPhotoConfirmActions(
                            onBack = { calls += "back" },
                            onGramsChanged = { key, grams -> calls += "grams:$key:$grams" },
                            onFoodRemoved = { calls += "remove:$it" },
                            onFoodReplace = { calls += "replace:$it" },
                            onSearchFoods = { calls += "search" },
                            onSave = { calls += "save" },
                            onDiscardConfirmed = { calls += "discard" },
                            onDiscardDismissed = { calls += "keep" },
                        ),
                    now = now,
                )
            }
        }
    }

    // T18
    @Test
    fun recognizedFoodsAreEditable() {
        setContent(recognized)

        composeRule.onNodeWithContentDescription(text(R.string.meal_photo_preview_description)).assertExists()
        scrollTo("쌀밥").assertExists()
        scrollTo("273kcal · 탄수화물 59.0g").assertExists()
        scrollTo("단백질 5.3g · 지방 0.6g").assertExists()
        scrollTo("210").performTextReplacement("105")
        scrollTo("돼지고기김치찌개").assertExists()
        // 후보 두 개만 바꿀 수 있고, 더한 음식까지 세 개 모두 뺄 수 있다
        composeRule.onAllNodesWithText("바꾸기").assertCountEquals(2)
        composeRule.onAllNodesWithText("빼기").assertCountEquals(3)
        composeRule.onAllNodesWithText("바꾸기")[0].performClick()
        composeRule.onAllNodesWithText("빼기")[1].performClick()
        scrollTo(text(R.string.meal_photo_confirm_search)).performClick()
        composeRule.onAllNodesWithText(text(R.string.meal_photo_not_recognized)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_save)).performClick()

        assertEquals(
            listOf("grams:photo-item:0:105", "replace:photo-item:0", "remove:photo-item:1", "search", "save"),
            calls,
        )
    }

    // T19
    @Test
    fun failedRecognitionGuidesSearch() {
        setContent(recognized.copy(recognitionId = 7, recognized = false, foods = emptyList(), showErrors = true))

        composeRule.onNodeWithText(text(R.string.meal_photo_not_recognized)).assertExists()
        scrollTo(text(R.string.meal_photo_confirm_empty)).assertExists()
        scrollTo(text(R.string.meal_photo_confirm_search)).performClick()
        scrollTo("목록에 없는 음식 추가").assertExists()
        composeRule.onAllNodesWithText("바꾸기").assertCountEquals(0)
        assertEquals(listOf("search"), calls)
    }

    // T20
    @Test
    fun savingAndErrorStates() {
        setContent(recognized.copy(isSaving = true))

        scrollTo(text(R.string.meal_photo_confirm_search)).assertIsNotEnabled()
        composeRule.onAllNodesWithText("빼기")[0].assertIsNotEnabled()
        // 저장 중에는 식사 구분 칩도 비활성으로 그리고 알린다(리뷰 F3)
        scrollTo("저녁").assertIsNotEnabled()
        // 저장 중에는 버튼 글자 대신 진행 표시가 나와 다시 누를 수 없다
        composeRule.onAllNodesWithText(text(R.string.meal_photo_confirm_save)).assertCountEquals(0)

        val shown =
            PhotoMealSaveError.entries.map { error ->
                state.value = recognized.copy(saveError = error)
                composeRule.waitForIdle()
                saveErrorTexts.getValue(error).also { composeRule.onNodeWithText(text(it)).assertExists() }
            }
        assertEquals("오류마다 다른 문구", shown.size, shown.toSet().size)
        composeRule.onNodeWithText(text(R.string.meal_photo_confirm_save)).performClick()
        assertEquals(listOf("save"), calls)
    }

    // T21
    @Test
    fun discardDialog() {
        setContent(recognized.copy(showDiscardConfirm = true))

        composeRule.onNodeWithText(text(R.string.meal_photo_discard_title)).assertExists()
        composeRule.onNodeWithText(text(R.string.meal_photo_discard_dismiss)).performClick()
        composeRule.onNodeWithText(text(R.string.meal_photo_discard_confirm)).performClick()
        assertEquals(listOf("keep", "discard"), calls)
    }

    private val saveErrorTexts =
        mapOf(
            PhotoMealSaveError.NETWORK to R.string.meal_photo_save_network,
            PhotoMealSaveError.TIME to R.string.meal_photo_save_time,
            PhotoMealSaveError.ALREADY_SAVED to R.string.meal_photo_save_already_saved,
            PhotoMealSaveError.NO_ITEMS to R.string.meal_photo_save_no_items,
            PhotoMealSaveError.INVALID to R.string.meal_photo_save_invalid,
            PhotoMealSaveError.NOT_ONBOARDED to R.string.meal_photo_save_not_onboarded,
            PhotoMealSaveError.OTHER to R.string.meal_photo_save_failed,
        )

    /** 지연 목록은 화면 밖 항목을 아직 그리지 않으므로 목록을 그 항목까지 굴린 뒤 찾는다 */
    private fun scrollTo(text: String): SemanticsNodeInteraction {
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        return composeRule.onNodeWithText(text)
    }

    private fun text(
        @StringRes id: Int,
    ): String = RuntimeEnvironment.getApplication().getString(id)
}
