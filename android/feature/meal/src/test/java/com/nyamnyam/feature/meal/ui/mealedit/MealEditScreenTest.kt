package com.nyamnyam.feature.meal.ui.mealedit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.mealentry.MealConfirmActions
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** 식사 수정 화면. 상태 없는 [MealEditScreen]을 상태별로 그려 보이는 글자와 부른 동작을 확인한다 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealEditScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val rice =
        MealEditItem(
            key = "item:0",
            foodId = 1203,
            name = "쌀밥",
            candidateRank = 1,
            gramsInput = "210",
            nutritionPer100g = MealNutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")),
            baseGrams = 210,
        )
    private val side = MealEditItem(key = "item:1", foodId = null, name = "집 반찬")
    private val editing =
        MealEditUiState(status = MealEditStatus.EDITING, items = listOf(rice, side), mealType = MealType.LUNCH, timeInput = "12:30")
            .let { it.copy(original = it.snapshot()) }
    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(editing)

    private fun setScreen() {
        composeRule.setContent {
            GTheme {
                MealEditScreen(
                    uiState = state,
                    actions =
                        MealConfirmActions(
                            onBack = { calls += "back" },
                            onMealTimeApplied = { type, time -> calls += "time:$type:$time" },
                            isTimeValid = { true },
                            onFoodConfirmed = { key, choice -> calls += "confirm:$key:${choice.rank}:${choice.grams}" },
                            onFoodRemoved = { calls += "remove:$it" },
                            onFoodReplace = { calls += "replace:$it" },
                            onFindFood = { calls += "find" },
                            onSave = { calls += "save" },
                        ),
                    onRetry = { calls += "retry" },
                    onGone = { calls += "gone" },
                )
            }
        }
    }

    @Test
    fun editingShowsConfirmLayoutAndSaveOnlyWhenDirty() {
        state = editing.copy(todayKcalWithoutMeal = BigDecimal("1000"), targetKcal = BigDecimal("1850"))
        setScreen()

        composeRule.onNodeWithText("기록한 음식").assertExists()
        composeRule.onNodeWithText("쌀밥과 집 반찬이 맞나요?").assertExists()
        composeRule.onNodeWithText("점심 · 오후 12:30").assertExists()
        composeRule.onNodeWithText("210g").assertExists()
        composeRule.onNodeWithText("영양 정보 없음").assertExists()
        // 이미 확인해 저장한 기록이라 확인 표시가 없다
        composeRule.onNodeWithContentDescription("확인 전", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithContentDescription("확인함", useUnmergedTree = true).assertDoesNotExist()
        // 오늘 합계와 목표를 읽어도 카드 아래 설명 문장은 쓰지 않는다
        composeRule.onNodeWithText("저장하면", substring = true).assertDoesNotExist()
        // 사진이 없는 식사는 사진 영역이 없다
        composeRule.onNodeWithContentDescription("식사 사진").assertDoesNotExist()
        composeRule.onNodeWithText("저장하기").assertIsNotEnabled()

        state = editing.copy(items = listOf(rice.copy(gramsInput = "105"), side))
        composeRule.onNodeWithText("105g").assertExists()
        composeRule.onNodeWithText("저장하기").assertIsEnabled().performClick()
        composeRule.onNodeWithText("다른 음식 찾기").performClick()
        assertEquals(listOf("save", "find"), calls)
    }

    @Test
    fun savingKeepsTextAndShowsFailureBanner() {
        state = editing.copy(items = listOf(rice), isSaving = true)
        setScreen()
        composeRule.onNodeWithText("저장하기").assertIsNotEnabled()

        state = editing.copy(items = listOf(rice), saveError = "다른 변경과 겹쳐 저장하지 못했어요. 바뀐 것은 없으니 다시 시도해 주세요.")
        composeRule.onNodeWithText("다른 변경과 겹쳐 저장하지 못했어요. 바뀐 것은 없으니 다시 시도해 주세요.").assertExists()
        composeRule.onNodeWithText("저장하기").assertIsEnabled()
    }

    @Test
    fun photoMealShowsHeroEvenBeforeBytesArrive() {
        state = editing.copy(photo = MealEditPhoto())
        setScreen()

        // 사진 바이트가 아직 없으면 같은 자리에 모눈 바탕만 있다
        composeRule.onNodeWithText("기록한 음식").assertExists()
        composeRule.onNodeWithContentDescription("식사 사진").assertDoesNotExist()
    }

    @Test
    fun loadFailureOffersRetryAndBack() {
        state = MealEditUiState(status = MealEditStatus.LOAD_FAILED, loadFailedByNetwork = true)
        setScreen()

        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onNodeWithText("기록은 그대로 있어요.\n인터넷 연결을 확인한 뒤 다시 시도해 주세요.").assertExists()
        composeRule.onNodeWithText("다시 시도").performClick()
        composeRule.onNodeWithText("돌아가기").performClick()
        assertEquals(listOf("retry", "back"), calls)
    }

    @Test
    fun goneOffersList() {
        state = MealEditUiState(status = MealEditStatus.GONE)
        setScreen()

        composeRule.onNodeWithText("이미 지웠거나 찾을 수 없는 기록이에요.").assertExists()
        composeRule.onNodeWithText("다시 시도").assertDoesNotExist()
        composeRule.onNodeWithText("목록으로").performClick()
        assertEquals(listOf("gone"), calls)
    }

    @Test
    fun lockedOffersBackOnly() {
        state = editing.copy(status = MealEditStatus.LOCKED)
        setScreen()

        composeRule.onNodeWithText("오늘 기록만 고칠 수 있어요").assertExists()
        composeRule.onNodeWithText("저장하기").assertDoesNotExist()
        composeRule.onNodeWithText("돌아가기").performClick()
        assertEquals(listOf("back"), calls)
    }
}
