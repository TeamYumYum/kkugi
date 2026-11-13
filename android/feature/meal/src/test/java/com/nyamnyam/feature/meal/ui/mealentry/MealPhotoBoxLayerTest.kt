package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [MealPhotoBoxLayer]의 탭이 호출자가 그때그때 넘긴 동작으로 이어지는지 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealPhotoBoxLayerTest {
    @get:Rule val composeRule = createComposeRule()

    private val detections = listOf(MealPhotoDetection(key = "a", number = 1, label = "공깃밥", bounds = Rect(0.1f, 0.1f, 0.9f, 0.9f)))

    /** 확인 화면은 저장 중이면 상자 탭을 무시하는 람다로 바꿔 넘긴다. 처음 받은 람다를 계속 쓰면 저장 중에도 시트가 열린다 */
    @Test
    fun tapIsIgnoredOnceCallerStartsIgnoringIt() {
        var saving by mutableStateOf(false)
        val opened = mutableListOf<String>()
        composeRule.setContent {
            val ignore = saving
            GTheme {
                MealPhotoBoxLayer(detections, onBoxClick = { key -> if (!ignore) opened += key }, Modifier.size(200.dp).testTag(LAYER))
            }
        }

        composeRule.onNodeWithTag(LAYER).performTouchInput { click(center) }
        composeRule.waitForIdle()
        assertEquals(listOf("a"), opened)

        saving = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LAYER).performTouchInput { click(center) }
        composeRule.waitForIdle()
        assertEquals("저장 중에 누른 상자는 열리지 않는다", listOf("a"), opened)

        saving = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LAYER).performTouchInput { click(center) }
        composeRule.waitForIdle()
        assertEquals(listOf("a", "a"), opened)
    }

    private companion object {
        const val LAYER = "box-layer"
    }
}
