package com.nyamnyam.feature.meal.ui.mealentry

import android.os.Bundle
import android.os.Parcel
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.EarnedBadge
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class GMealSavedScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val firstBadge = EarnedBadge("DIET_FIRST_RECORD", "첫 식사", "첫 식사를 기록했어요.", "2026-11-10T12:30:00+09:00")

    @Test
    fun `첫_식사를_저장하면_뱃지_시트가_뜬다`() {
        show(listOf(firstBadge))

        composeRule.onNodeWithText("첫 식사 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText(firstBadge.description).assertIsDisplayed()
        composeRule.onNodeWithText("11월 10일").assertIsDisplayed()
    }

    @Test
    fun `뱃지가_없으면_시트가_뜨지_않는다`() {
        show(emptyList())

        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.onNodeWithText("점심 기록 완료!").assertIsDisplayed()
    }

    @Test
    fun `시트를_닫아도_완료_화면은_남는다`() {
        var done = 0
        show(listOf(firstBadge), onDone = { done++ })

        sheetConfirm().performClick()

        composeRule.onNodeWithText("첫 식사 뱃지를 받았어요").assertDoesNotExist()
        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("점심 기록 완료!").assertIsDisplayed()
        composeRule.onNodeWithText("김밥, 집 반찬").assertIsDisplayed()
        composeRule.onNodeWithText("210kcal").assertIsDisplayed()
        assertEquals(0, done)
        composeRule.onNodeWithText("확인").performClick()
        assertEquals(1, done)
    }

    @Test
    fun `뱃지가_둘이면_차례로_띄운다`() {
        val second = firstBadge.copy(code = "SECOND", name = "서버가 준 둘째 이름", description = "둘째 설명")
        show(listOf(firstBadge, second))

        composeRule.onNodeWithText("첫 식사 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText("${second.name} 뱃지를 받았어요").assertDoesNotExist()
        sheetConfirm().performClick()
        composeRule.onNodeWithText("첫 식사 뱃지를 받았어요").assertDoesNotExist()
        composeRule.onNodeWithText("${second.name} 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText(second.description).assertIsDisplayed()
        sheetConfirm().performClick()
        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("점심 기록 완료!").assertIsDisplayed()
    }

    @Test
    fun `보조_버튼_없이_확인만_그린다`() {
        show(listOf(firstBadge))

        composeRule.onAllNodesWithText("뱃지 모음 보기").assertCountEquals(0)
        composeRule
            .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and hasAnyAncestor(isDialog()))
            .assertCountEquals(1)
        sheetConfirm().assertIsDisplayed()
    }

    @Test
    fun `복원_뒤에도_뱃지_목록이_남는다`() {
        restoreAfterDismissing(0)

        composeRule.onNodeWithText("첫 식사 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText(firstBadge.description).assertIsDisplayed()
        composeRule.onNodeWithText("11월 10일").assertIsDisplayed()
    }

    @Test
    fun `첫째를_닫고_복원하면_둘째가_뜬다`() {
        restoreAfterDismissing(1)

        composeRule.onNodeWithText("첫 식사 뱃지를 받았어요").assertDoesNotExist()
        composeRule.onNodeWithText("둘째 뱃지를 받았어요").assertIsDisplayed()
        composeRule.onNodeWithText("둘째 설명").assertIsDisplayed()
        composeRule.onNodeWithText("11월 11일").assertIsDisplayed()
    }

    @Test
    fun `모두_닫고_복원하면_시트가_뜨지_않는다`() {
        restoreAfterDismissing(2)

        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.onNodeWithText("새 뱃지").assertDoesNotExist()
        composeRule.onNodeWithText("김밥").assertIsDisplayed()
        composeRule.onNodeWithText("210kcal").assertIsDisplayed()
    }

    private fun restoreAfterDismissing(count: Int) {
        val badges =
            listOf(
                firstBadge,
                EarnedBadge("SECOND", "둘째", "둘째 설명", "2026-11-11T08:00:00+09:00"),
            )
        val repository =
            object : MealSaveRepository {
                override suspend fun save(input: MealSaveInput) = SavedMeal(42, input.mealType, listOf("김밥"), BigDecimal("210"), badges)
            }
        val state = SavedStateHandle()
        var viewModel = MealEntryViewModel(repository, state)
        composeRule.runOnIdle {
            viewModel.setInitialFood(MealEntryFood("catalog:1", 1, "김밥"), 100)
            viewModel.save()
        }
        composeRule.waitUntil { viewModel.uiState.value.savedMeal != null }
        val savedMeal = requireNotNull(viewModel.uiState.value.savedMeal)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            val currentViewModel = remember { viewModel }
            val uiState by currentViewModel.uiState.collectAsState()
            GTheme {
                GMealSavedScreen(savedMeal = requireNotNull(uiState.savedMeal), onDone = {})
            }
        }
        repeat(count) { sheetConfirm().performClick() }

        // 완료 정보는 Parcel을 거쳐 새 ViewModel에 전달하고, 소비 순번은 Compose 저장 상태에서 복원한다.
        composeRule.runOnIdle {
            val parcel = Parcel.obtain()
            val restoredState =
                try {
                    parcel.writeBundle(state.savedStateProvider().saveState())
                    val bytes = parcel.marshall()
                    parcel.unmarshall(bytes, 0, bytes.size)
                    parcel.setDataPosition(0)
                    requireNotNull(parcel.readBundle(Bundle::class.java.classLoader))
                } finally {
                    parcel.recycle()
                }
            viewModel = MealEntryViewModel(repository, SavedStateHandle.createHandle(restoredState, null))
            assertEquals(savedMeal, viewModel.uiState.value.savedMeal)
            assertEquals(
                badges,
                viewModel.uiState.value.savedMeal
                    ?.newBadges,
            )
        }
        restoration.emulateSavedInstanceStateRestore()
    }

    private fun sheetConfirm() = composeRule.onNode(hasText("확인") and hasAnyAncestor(isDialog()))

    private fun show(
        badges: List<EarnedBadge>,
        onDone: () -> Unit = {},
    ) {
        composeRule.setContent {
            GTheme {
                GMealSavedScreen(
                    savedMeal = SavedMeal(42, "LUNCH", listOf("김밥", "집 반찬"), BigDecimal("210"), badges),
                    onDone = onDone,
                )
            }
        }
    }
}
