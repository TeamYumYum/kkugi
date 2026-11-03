package com.nyamnyam.feature.home.ui.home

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.LastMealStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
class GHomeLastMealTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun recommendationHasOneAccessibleNodeWithDescriptionAndClickAction() {
        val nutrition = HomeMealNutrition(BigDecimal("350"), BigDecimal("50"), BigDecimal("12.5"), BigDecimal("10"))
        val food = HomeLastMealFood(42, "김밥", 250, nutrition, nutrition)
        val recommendation = HomeLastMeal(LastMealStatus.RECOMMENDED, false, food, "부족한 영양 보충")
        val description =
            "오늘의 마지막 끼니. 김밥, 250g, 350 kcal, 탄수화물 50g, 단백질 12.5g, 지방 10g. " +
                "부족한 영양 보충. 이 음식으로 식사 기록"
        var selected: HomeLastMealFood? = null
        var clicks = 0
        compose.setContent {
            GTheme {
                GHomeLastMeal(recommendation) {
                    selected = it
                    clicks++
                }
            }
        }

        compose.onAllNodes(hasClickAction(), useUnmergedTree = true).assertCountEquals(1)
        compose.onAllNodes(hasContentDescription(description), useUnmergedTree = true).assertCountEquals(1)
        // 원시 트리에는 자식이 남아도 낭독용 트리에서는 카드 설명만 노출한다.
        compose.onAllNodesWithText("김밥", substring = true).assertCountEquals(0)
        assertTrue(
            compose
                .onNodeWithContentDescription(description)
                .fetchSemanticsNode()
                .config.isClearingSemantics,
        )
        compose.onNodeWithContentDescription(description).assertHasClickAction().performClick()
        assertEquals(food, selected)
        assertEquals(1, clicks)
        compose.onNodeWithContentDescription(description).performSemanticsAction(SemanticsActions.OnClick) { it() }
        assertEquals(2, clicks)
    }
}
