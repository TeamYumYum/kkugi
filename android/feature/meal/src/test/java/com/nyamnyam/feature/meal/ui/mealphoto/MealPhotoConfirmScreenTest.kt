package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.MealPhotoRecognition
import com.nyamnyam.feature.meal.data.MealSaveItem
import com.nyamnyam.feature.meal.data.RecognizedFood
import com.nyamnyam.feature.meal.data.RecognizedRegion
import com.nyamnyam.feature.meal.data.RegionBox
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchViewModel
import com.nyamnyam.feature.meal.ui.mealedit.TestClock
import com.nyamnyam.feature.meal.ui.mealentry.PHOTO_BOX_BADGE_TAG
import com.nyamnyam.feature.meal.ui.mealentry.PHOTO_BOX_TAG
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
        preview: Bitmap? = null,
    ) {
        composeRule.setContent {
            GTheme {
                GMealPhotoConfirmContent(
                    recognition = recognition,
                    preview = preview,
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

    // S15P31E101-718 T5. 저장 응답이 끊긴 뒤 뒤로 가기를 누르면 이미 저장됐을 수 있다고 묻고, `나가기`를 눌러야 떠난다
    @Test
    fun replyLostSaveShowsLeaveDialog() {
        saveRepository.failures += ApiException(null, ApiException.NETWORK)
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))))

        composeRule.onNodeWithText("저장하기").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("뒤로").performClick()

        composeRule.onNodeWithText("저장됐는지 확인하지 못했어요").assertExists()
        assertEquals("묻는 동안은 떠나지 않는다", emptyList<String>(), calls)
        composeRule.onNodeWithText("나가기").performClick()
        assertEquals(listOf("back"), calls)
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

    private val zeroNutrition = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
    private val photo = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)

    private fun food(
        rank: Int,
        name: String,
    ) = RecognizedFood(
        rank = rank,
        foodId = 100L + rank,
        name = name,
        grams = 100,
        nutrition = zeroNutrition,
        nutritionPer100g = zeroNutrition,
    )

    private val boxedRecognition =
        MealPhotoRecognition(
            recognitionId = 71,
            recognized = true,
            regions =
                listOf(
                    RecognizedRegion(1, listOf(food(1, "공깃밥")), RegionBox(0.05f, 0.1f, 0.3f, 0.4f)),
                    RecognizedRegion(2, listOf(food(1, "김치찌개"), food(2, "된장찌개")), RegionBox(0.5f, 0.1f, 0.4f, 0.4f)),
                    RecognizedRegion(3, listOf(food(1, "계란말이")), RegionBox(0.1f, 0.6f, 0.3f, 0.3f)),
                ),
        )

    // S15P31E101-661 T35
    @Test
    fun boxlessRecognitionLooksAsBefore() {
        setContent(MealPhotoRecognition(42, recognized = true, regions = listOf(RecognizedRegion(1, listOf(rice)))), preview = photo)

        composeRule.onNodeWithContentDescription("식사 사진").assertIsDisplayed()
        composeRule.onAllNodesWithTag(PHOTO_BOX_TAG).assertCountEquals(0)
        composeRule.onAllNodesWithTag(PHOTO_BOX_BADGE_TAG, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("1", useUnmergedTree = true).assertCountEquals(0)
    }

    // S15P31E101-661 T36
    @Test
    fun boxesHaveNumberBadgesAndDescriptions() {
        setContent(boxedRecognition, preview = photo)

        composeRule.onAllNodesWithTag(PHOTO_BOX_TAG).assertCountEquals(3)
        composeRule.onAllNodesWithTag(PHOTO_BOX_BADGE_TAG, useUnmergedTree = true).assertCountEquals(3)
        listOf("1번 음식, 공깃밥", "2번 음식, 김치찌개", "3번 음식, 계란말이").forEach {
            composeRule.onNodeWithContentDescription(it).assertExists()
        }
        // 상자 배지와 음식 행 배지에 같은 번호가 하나씩 있다
        listOf("1", "2", "3").forEach { composeRule.onAllNodesWithText(it, useUnmergedTree = true).assertCountEquals(2) }
    }

    // S15P31E101-661 T33
    @Test
    fun tappingPhotoInsideBoxOpensThatRegionsCandidateSheet() {
        setContent(boxedRecognition, preview = photo)

        composeRule.onNodeWithContentDescription("식사 사진").performTouchInput { click(percentOffset(0.7f, 0.3f)) }
        composeRule.waitForIdle()

        // 그 영역 행을 누른 것과 같은 음식 시트가 그 영역의 후보와 함께 열리고, 그 상자만 고른 상태다
        composeRule.onNodeWithText("다른 음식 검색").assertExists()
        composeRule.onNode(hasText("된장찌개") and isSelectable()).assertExists()
        composeRule.onNodeWithContentDescription("2번 음식, 김치찌개").assertIsSelected()
        composeRule.onNodeWithContentDescription("1번 음식, 공깃밥").assertIsNotSelected()
    }

    // S15P31E101-661 T33. 화면 읽기 도구가 누르는 동작도 같은 행으로 이어진다
    @Test
    fun boxSemanticClickOpensCandidateSheet() {
        setContent(boxedRecognition, preview = photo)

        composeRule.onNodeWithContentDescription("2번 음식, 김치찌개").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("다른 음식 검색").assertExists()
        composeRule.onNode(hasText("된장찌개") and isSelectable()).assertExists()
    }

    // S15P31E101-661 T34
    @Test
    fun removeFromCandidateSheetRemovesRowAndBox() {
        setContent(boxedRecognition, preview = photo)
        composeRule.onNodeWithContentDescription("2번 음식, 김치찌개").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("빼기").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag(PHOTO_BOX_TAG).assertCountEquals(2)
        composeRule.onAllNodesWithContentDescription("2번 음식, 계란말이").assertCountEquals(1)
        assertEquals(
            listOf("공깃밥", "계란말이"),
            viewModel.uiState.value.foods
                .map { it.name },
        )
    }

    // S15P31E101-661 T35a
    @Test
    fun findFoodIsAvailableWithBoxes() {
        setContent(boxedRecognition, preview = photo)

        composeRule.onNodeWithText("다른 음식 찾기").performClick()

        assertTrue(viewModel.uiState.value.isSearching)
        assertEquals(null, viewModel.uiState.value.replacingKey)
        composeRule.onNodeWithText("다른 음식 찾기").assertExists()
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
