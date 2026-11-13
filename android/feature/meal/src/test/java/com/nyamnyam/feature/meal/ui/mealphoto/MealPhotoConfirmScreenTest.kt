package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.RecognizedRegion
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealedit.TestClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDateTime

/** [GMealPhotoConfirmContent]가 상태에 따라 M6·M5·M3를 고르고, 저장이 끝나면 완료 화면 없이 떠나는지 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealPhotoConfirmScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val saveRepository = MealPhotoConfirmViewModelTest.FakeSaveRepository()
    private val viewModel = MealPhotoConfirmViewModel(saveRepository, TestClock(LocalDateTime.of(2026, 10, 27, 12, 30)))
    private val searchViewModel = FoodSearchViewModel(FakeFoodSearchRepository())
    private val calls = mutableListOf<String>()
    private val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    private val tofu = RecognizedFood(rank = 2, foodId = 88, name = "순두부찌개", grams = 400, nutrition = zero, nutritionPer100g = zero)
    private val soybean = RecognizedFood(rank = 3, foodId = null, name = "된장찌개", grams = 0, nutrition = zero, nutritionPer100g = zero)
    private val rice =
        RecognizedFood(
            rank = 1,
            foodId = 1203,
            name = "공깃밥",
            grams = 210,
            nutrition = Nutrition(BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")),
            nutritionPer100g = Nutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
        )

    private fun setContent(
        recognition: MealPhotoRecognition,
        source: MealPhotoSource = MealPhotoSource.CAMERA,
    ) {
        composeRule.setContent {
            GTheme {
                GMealPhotoConfirmContent(
                    recognition = recognition,
                    preview = null,
                    onBack = { calls += "back" },
                    onSaved = { calls += "saved" },
                    viewModel = viewModel,
                    foodSearchViewModel = searchViewModel,
                    modifier = Modifier,
                    onRetake = { calls += "retake" },
                    source = source,
                )
            }
        }
    }

    @Test
    fun failedRecognitionShowsM6AndOpensSearch() {
        setContent(MealPhotoRecognition(7, recognized = false, regions = emptyList()))

        composeRule.onNodeWithText("어떤 음식인지 못 찾았어요").assertExists()
        composeRule.onNodeWithText("음식 이름으로 찾으면 이 사진에 붙여서 저장할게요").assertExists()
        composeRule.onAllNodesWithText("다시 고르기").assertCountEquals(0)
        composeRule.onNodeWithText("다시 찍기").performClick()
        composeRule.onNodeWithContentDescription("닫기").performClick()
        composeRule.onNodeWithText("이름으로 찾기").performClick()

        composeRule.onNodeWithText("다른 음식 찾기").assertExists()
        assertTrue(viewModel.uiState.value.isSearching)
        composeRule.onNodeWithContentDescription("뒤로").performClick()
        composeRule.onNodeWithText("어떤 음식인지 못 찾았어요").assertExists()
        assertEquals(listOf("retake", "back"), calls)
    }

    @Test
    fun failedRecognitionFromGalleryOffersRepickInsteadOfRetake() {
        setContent(MealPhotoRecognition(7, recognized = false, regions = emptyList()), MealPhotoSource.GALLERY)

        composeRule.onNodeWithText("어떤 음식인지 못 찾았어요").assertExists()
        composeRule.onAllNodesWithText("다시 찍기").assertCountEquals(0)
        composeRule.onNodeWithText("다시 고르기").performClick()
        assertEquals(listOf("retake"), calls)
    }

    @Test
    fun recognizedShowsM3AndLeavesRightAfterSave() {
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))))

        composeRule.onNodeWithText("사진에서 찾은 음식").assertExists()
        composeRule.onNodeWithText("공깃밥이 맞나요?").assertExists()
        composeRule.onNodeWithText("210g").assertExists()
        composeRule.onNodeWithText("저장하기").performClick()
        composeRule.waitForIdle()

        assertEquals(1, saveRepository.inputs.size)
        assertEquals("완료 화면 없이 곧바로 떠난다", listOf("saved"), calls)
        composeRule.onAllNodesWithText("저장했어요", substring = true).assertCountEquals(0)
    }

    @Test
    fun sheetSearchRowOpensSearchWithReplaceTitle() {
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))))

        // 이름을 눌러도 바꾸기가 바로 열리지 않고 음식 시트가 열린다. 시트의 `다른 음식 검색`이 바꾸기를 연다
        composeRule.onNodeWithText("공깃밥").performClick()
        composeRule.onNodeWithText("다른 음식 검색").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("음식 바꾸기").assertExists()
        assertEquals("photo-item:0", viewModel.uiState.value.replacingKey)
    }

    // S15P31E101-660 T21. 대안이 있는 행의 시트에서 후보를 고르고 `확인`하면 그 후보로 행을 바꾼다
    @Test
    fun choosingCandidateInSheetReplacesRowOnlyAfterConfirm() {
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice, tofu, soybean)))))

        composeRule.onNodeWithText("공깃밥").performClick()
        composeRule.onNodeWithText("100g당 130kcal", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("영양 정보 없음", useUnmergedTree = true).assertExists()
        composeRule.onNode(hasText("순두부찌개") and isSelectable()).performClick()
        // 시트 안 이름·그램만 바뀌고 목록은 그대로다
        composeRule.onNodeWithText("400").assertExists()
        assertEquals(
            "공깃밥",
            viewModel.uiState.value.foods
                .single()
                .name,
        )

        composeRule.onNodeWithText("확인").performClick()
        composeRule.waitForIdle()

        val food =
            viewModel.uiState.value.foods
                .single()
        assertEquals("순두부찌개", food.name)
        assertEquals(2, food.candidateRank)
        composeRule.onNodeWithText("저장하기").performClick()
        composeRule.waitForIdle()
        assertEquals(
            listOf(MealSaveItem(foodId = 88, grams = 400, candidateRegionNo = 1, candidateRank = 2)),
            saveRepository.inputs.single().items,
        )
    }

    @Test
    fun outsideCloseKeepsCandidate() {
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice, tofu, soybean)))))

        composeRule.onNodeWithText("공깃밥").performClick()
        composeRule.onNode(hasText("순두부찌개") and isSelectable()).performClick()
        composeRule.onNode(clickLabel("닫기")).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("다른 음식 검색").assertDoesNotExist()
        val food =
            viewModel.uiState.value.foods
                .single()
        assertEquals("바깥을 눌러 닫으면 아무것도 바뀌지 않는다", "공깃밥", food.name)
    }

    // 확인 전 표시(빨간 점·초록 체크)는 쓰지 않는다. 사진 인식이 담은 행에도, 시트에서 확인한 뒤에도 표시가 없다
    @Test
    fun recognizedRowHasNoReviewMarkBeforeOrAfterConfirm() {
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))))

        composeRule.onNodeWithContentDescription("확인 전", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("공깃밥").performClick()
        composeRule.onNodeWithText("확인").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("공깃밥").assertExists()
        composeRule.onNodeWithContentDescription("확인 전", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("확인함", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun clickLabel(label: String) =
        SemanticsMatcher("누름 설명 $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }
}
