package com.nyamnyam.feature.meal.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.MealDetail
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchActions
import com.nyamnyam.feature.meal.ui.foodsearch.FoodSearchUiState
import com.nyamnyam.feature.meal.ui.foodsearch.GFoodSearchScreen
import com.nyamnyam.feature.meal.ui.mealdetail.GMealDetailScreen
import com.nyamnyam.feature.meal.ui.mealdetail.MealDetailActions
import com.nyamnyam.feature.meal.ui.mealdetail.MealDetailUiState
import com.nyamnyam.feature.meal.ui.mealentry.GMealFoodRow
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealhome.GMealHomeScreen
import com.nyamnyam.feature.meal.ui.mealhome.MealHomeActions
import com.nyamnyam.feature.meal.ui.mealhome.MealHomeUiState
import com.nyamnyam.feature.meal.ui.mealphoto.GMealPhotoConfirmScreen
import com.nyamnyam.feature.meal.ui.mealphoto.GMealPhotoScreen
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoActions
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoConfirmActions
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoConfirmUiState
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoStatus
import com.nyamnyam.feature.meal.ui.mealphoto.MealPhotoUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.time.LocalDate

/** G 화면의 정책·콜백과 작은 화면에서의 조작 접근을 확인한다. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class GMealScreensTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 2)
    private val zero = Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)

    @Test
    fun photoEntry() {
        var camera = 0
        var album = 0
        show {
            GMealPhotoScreen(MealPhotoUiState(), MealPhotoActions(onTakePhoto = { camera++ }, onPickPhoto = { album++ }))
        }
        scrollTo("카메라로 찍기")
        compose.onNodeWithText("카메라로 찍기").performClick()
        scrollTo("앨범에서 고르기")
        compose.onNodeWithText("앨범에서 고르기").performClick()
        assertEquals(1, camera)
        assertEquals(1, album)
    }

    @Test
    fun indeterminateRecognition() {
        var sends = 0
        show { GMealPhotoScreen(MealPhotoUiState(status = MealPhotoStatus.UPLOADING), MealPhotoActions(onSend = { sends++ })) }
        compose
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate),
            ).assertExists()
        scrollTo("사진 보내기")
        compose.onNodeWithText("사진 보내기").assertIsNotEnabled()
        scrollTo("카메라로 찍기")
        compose.onNodeWithText("카메라로 찍기").assertIsNotEnabled()
        assertEquals(0, sends)
        compose.onNodeWithText("62%").assertDoesNotExist()
    }

    @Test
    fun gramsSheet() {
        var applied: String? = null
        show { GMealFoodRow(MealEntryFood("food", 1, "김밥"), false, { applied = it }, {}) }
        compose.onNodeWithText("100g · 양 고치기").performClick()
        compose.onNodeWithContentDescription("김밥 양").performTextReplacement("5001")
        compose.onNodeWithText("적용").assertIsNotEnabled()
        compose.onNodeWithContentDescription("김밥 양").performTextReplacement("250")
        compose.onNodeWithText("적용").performClick()
        assertEquals("250", applied)
    }

    @Test
    fun searchSelection() {
        val food = Food(1, "김밥", BigDecimal("140"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
        var selected: Long? = null
        var more = 0
        show {
            GFoodSearchScreen(
                FoodSearchUiState(keyword = "김", searchedKeyword = "김", foods = listOf(food), totalCount = 2),
                FoodSearchActions(onFoodToggled = { selected = it.id }, onLoadMore = { more++ }),
            )
        }
        compose.onNodeWithText("김밥").performClick()
        scrollTo("더 보기")
        compose.onNodeWithText("더 보기").performClick()
        assertEquals(1L, selected)
        assertEquals(1, more)
    }

    @Test
    fun pastMealLocked() {
        val detail = MealDetail(1, "LUNCH", today.minusDays(1).atTime(12, 0), emptyList(), zero, null)
        show { GMealDetailScreen(MealDetailUiState(today, detail), MealDetailActions(onEdit = {}, onDelete = {})) }
        scrollTo("수정하기")
        compose.onNodeWithText("수정하기").assertIsNotEnabled()
        scrollTo("삭제")
        compose.onNodeWithText("삭제").assertIsNotEnabled()
    }

    @Test
    fun pastGoalHidden() {
        val yesterday = today.minusDays(1)
        show {
            GMealHomeScreen(
                MealHomeUiState(today, yesterday, DailyMeals(yesterday, emptyList(), zero, BigDecimal("1850"))),
                MealHomeActions(),
            )
        }
        compose.onNodeWithText("목표 1850kcal").assertDoesNotExist()
        compose.onNodeWithText("기록하기").assertDoesNotExist()
        compose.onNodeWithText("하루 섭취 0kcal").assertExists()
    }

    @Test
    fun recognitionFailureOffersSearchAndRetake() {
        var searches = 0
        var retakes = 0
        show {
            GMealPhotoConfirmScreen(
                MealPhotoConfirmUiState(recognitionId = 42, recognized = false),
                null,
                MealPhotoConfirmActions(onSearchFoods = { searches++ }),
                onRetake = { retakes++ },
            )
        }
        scrollTo("이름으로 찾기")
        compose.onNodeWithText("이름으로 찾기").performClick()
        scrollTo("다른 사진 고르기")
        compose.onNodeWithText("다른 사진 고르기").performClick()
        assertEquals(1, searches)
        assertEquals(1, retakes)
    }

    @Test
    fun offlineRecordExplainsWithoutDisablingCallback() {
        var clicks = 0
        show {
            GMealHomeScreen(
                MealHomeUiState(today, day = DailyMeals(today, emptyList(), zero), isOffline = true),
                MealHomeActions(onRecord = { clicks++ }),
            )
        }
        scrollTo("기록하기")
        compose.onNodeWithText("기록하기").performClick()
        assertEquals(1, clicks)
        scrollTo("인터넷에 연결되면 기록할 수 있어요")
        compose.onNodeWithText("인터넷에 연결되면 기록할 수 있어요").assertExists()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                GTheme(content)
            }
        }
    }

    private fun scrollTo(text: String) {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText(text))
    }
}
