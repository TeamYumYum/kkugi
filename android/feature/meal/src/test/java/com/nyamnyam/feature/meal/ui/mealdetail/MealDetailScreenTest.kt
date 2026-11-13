package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.NUTRITION
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.detail
import com.nyamnyam.feature.meal.data.FakeMealDetailRepository.Companion.photo
import com.nyamnyam.feature.meal.data.model.MealDetailItem
import com.nyamnyam.feature.meal.data.model.RecognitionCandidate
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

/** 식사 상세 M8의 배치와 동작 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealDetailScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val today = LocalDate.of(2026, 10, 26)

    private fun setScreen(
        state: MealDetailUiState,
        actions: MealDetailActions = MealDetailActions(),
    ) {
        composeRule.setContent { GTheme { MealDetailScreen(uiState = state, actions = actions) } }
    }

    @Test
    fun showsTitleMacrosItemsAndSource() {
        val items =
            listOf(
                MealDetailItem("비빔밥", 300, NUTRITION, candidateRegionNo = null, candidateRank = null),
                MealDetailItem("집 반찬", null, null, candidateRegionNo = null, candidateRank = null),
            )
        setScreen(MealDetailUiState(today = today, detail = detail(items = items)))

        composeRule.onNodeWithText("점심 · 오늘 오후 12:31").assertExists()
        composeRule.onNodeWithText("비빔밥 외 1개").assertExists()
        composeRule.onNodeWithText("560kcal").assertExists()
        composeRule.onNodeWithText("86g").assertExists()
        composeRule.onNodeWithText("22g").assertExists()
        composeRule.onNodeWithText("14.3g").assertExists()
        composeRule.onNodeWithText("300g").assertExists()
        composeRule.onNodeWithText("영양 정보 없음").assertExists()
        composeRule.onNodeWithText("직접 기록").assertExists()
        composeRule.onNodeWithText("오늘 기록만", substring = true).assertDoesNotExist()
    }

    @Test
    fun recognizedItemShowsGramsAndChangedAmount() {
        val candidates = listOf(RecognitionCandidate(1, 1, "제육덮밥", 450, NUTRITION))
        val meal =
            detail(
                items = listOf(MealDetailItem("제육덮밥", 225, NUTRITION, candidateRegionNo = 1, candidateRank = 1)),
                photo = photo().copy(candidates = candidates),
            )
        setScreen(MealDetailUiState(today = today, detail = meal))

        // 인분은 쓰지 않고 그램만 쓴다(Q-MEAL-03)
        composeRule.onNodeWithText("225g").assertExists()
        composeRule.onNodeWithText("인분", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("사진 인식으로 기록 · 양을 고침").assertExists()
    }

    @Test
    fun sourceLine() {
        val candidates = listOf(RecognitionCandidate(1, 1, "제육덮밥", 450, NUTRITION))
        val same = listOf(MealDetailItem("제육덮밥", 450, NUTRITION, candidateRegionNo = 1, candidateRank = 1))
        val odd = listOf(MealDetailItem("제육덮밥", 400, NUTRITION, candidateRegionNo = 1, candidateRank = 1))
        val recognized = photo().copy(candidates = candidates)

        assertEquals("사진 인식으로 기록", recordSource(detail(items = same, photo = recognized)))
        assertEquals("사진 인식으로 기록 · 양을 고침", recordSource(detail(items = odd, photo = recognized)))
        assertEquals("사진 인식으로 기록 · 음식을 고침", recordSource(detail(items = same, photo = recognized.copy(corrected = true))))
        assertEquals("사진으로 기록", recordSource(detail(photo = photo(status = RecognitionStatus.FAILED))))
        assertEquals("직접 기록", recordSource(detail(photo = null)))
        assertEquals("450g", itemAmount(same.first()))
        assertEquals("400g", itemAmount(odd.first()))
    }

    @Test
    fun todayMealEditsAndDeletes() {
        val calls = mutableListOf<String>()
        setScreen(
            MealDetailUiState(today = today, detail = detail()),
            MealDetailActions(onBack = { calls += "back" }, onEdit = { calls += "edit" }, onDelete = { calls += "delete" }),
        )

        composeRule.onNodeWithText("고치기").assertIsEnabled().performClick()
        composeRule.onNodeWithContentDescription("삭제").performClick()
        composeRule.onNodeWithContentDescription("뒤로").performClick()

        assertEquals(listOf("edit", "delete", "back"), calls)
    }

    @Test
    fun pastMealCannotChange() {
        val calls = mutableListOf<String>()
        val yesterday = detail(eatenAt = LocalDateTime.of(2026, 10, 25, 19, 5))
        setScreen(
            MealDetailUiState(today = today, detail = yesterday),
            MealDetailActions(onEdit = { calls += "edit" }, onDelete = { calls += "delete" }),
        )

        composeRule.onNodeWithText("점심 · 10월 25일 오후 7:05").assertExists()
        // 고칠 수 없다는 것은 설명 문장 없이 꺼진 고치기와 숨긴 휴지통으로 드러낸다
        composeRule.onNodeWithText("고치기").assertIsNotEnabled().performClick()
        composeRule.onNodeWithContentDescription("삭제").assertDoesNotExist()
        composeRule.onNodeWithText("오늘 기록만", substring = true).assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun offlineHidesTrashAndDisablesEdit() {
        setScreen(
            MealDetailUiState(today = today, detail = detail(), offline = true),
            MealDetailActions(onEdit = {}, onDelete = {}),
        )

        composeRule.onNodeWithText("고치기").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("삭제").assertDoesNotExist()
    }

    @Test
    fun failedPhotoRetriesOnTap() {
        var retried = 0
        setScreen(
            MealDetailUiState(today = today, detail = detail(photo = photo()), photo = MealPhotoState.Failed),
            MealDetailActions(onRetryPhoto = { retried++ }),
        )

        composeRule
            .onNode(SemanticsMatcher("사진 다시 받기") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "사진 다시 받기" })
            .performClick()

        assertEquals(1, retried)
    }

    @Test
    fun goneShowsBackToList() {
        var back = 0
        setScreen(MealDetailUiState(today = today, gone = true), MealDetailActions(onBack = { back++ }))

        composeRule.onNodeWithText("잠깐 문제가 생겼어요").assertExists()
        composeRule.onNodeWithText("목록으로").performClick()

        assertEquals(1, back)
    }

    @Test
    fun loadFailureShowsErrorAndRetries() {
        var retried = 0
        setScreen(MealDetailUiState(today = today, failure = MealDetailFailure.OTHER), MealDetailActions(onRetry = { retried++ }))

        composeRule.onNodeWithText("다시 시도").performClick()

        assertEquals(1, retried)
    }
}
