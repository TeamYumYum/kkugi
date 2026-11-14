package com.nyamnyam.feature.home.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.designsystem.g.GBottomBar
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.designsystem.g.LocalGTabBarInset
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 홈 모듈의 Compose/Robolectric 환경에서 공통 탭 바의 선택 동작을 검사한다. */
@RunWith(RobolectricTestRunner::class)
class GBottomBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun barContainsFourTabsWithoutCaptureButton() {
        compose.setContent { GTheme { GBottomBar(KkugiTab.Home, {}) } }

        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertCountEquals(4)
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup)).assertCountEquals(1)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertCountEquals(0)
        compose.onNodeWithContentDescription("식사 촬영").assertDoesNotExist()
        compose.onNodeWithText("마이").assertDoesNotExist()
        compose.onNodeWithText("홈").assertIsSelected()
        listOf("식사", "운동", "성장").forEach { compose.onNodeWithText(it).assertIsNotSelected() }
    }

    @Test
    fun tabsSelectIndependently() {
        val selected = mutableListOf<KkugiTab>()
        compose.setContent { GTheme { GBottomBar(KkugiTab.Home, selected::add) } }

        listOf("홈", "식사", "운동", "성장").forEach { compose.onNodeWithText(it).performClick() }

        assertEquals(listOf(KkugiTab.Home, KkugiTab.Meal, KkugiTab.Workout, KkugiTab.Growth), selected)
    }

    @Test
    fun selectionFollowsSelectedTab() {
        var selected by mutableStateOf(KkugiTab.Home)
        compose.setContent { GTheme { GBottomBar(selected, { selected = it }) } }

        listOf("식사", "운동", "성장", "홈").forEach { label ->
            compose.onNodeWithText(label).performClick()
            compose.onNodeWithText(label).assertIsSelected()
            listOf("홈", "식사", "운동", "성장").filter { it != label }.forEach {
                compose.onNodeWithText(it).assertIsNotSelected()
            }
        }
    }

    @Test
    fun floatingBarPreservesDpDimensionsAndScreenInsetAcrossGThemeDensity() {
        var expectedInsetPx = 0f
        compose.setContent {
            val density = LocalDensity.current
            val insetPx = with(density) { 96.dp.toPx() }
            expectedInsetPx = insetPx
            CompositionLocalProvider(
                LocalGTabBarInset providesComputed { with(LocalDensity.currentValue) { insetPx.toDp() } },
            ) {
                Box(Modifier.fillMaxSize().testTag("viewport")) {
                    GTheme {
                        Box(Modifier.fillMaxSize().testTag("content")) {
                            Spacer(Modifier.fillMaxWidth().height(LocalGTabBarInset.current).testTag("clearance"))
                        }
                        CompositionLocalProvider(LocalDensity provides density) {
                            GBottomBar(KkugiTab.Home, {}, Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
            }
        }

        val viewport = compose.onNodeWithTag("viewport").getUnclippedBoundsInRoot()
        val bar = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
        bar
            .assertHeightIsEqualTo(62.dp)
            .assertWidthIsEqualTo(viewport.right - viewport.left - 88.dp)
            .assertPositionInRootIsEqualTo(44.dp, viewport.bottom - viewport.top - 84.dp)
        val viewportPx =
            compose
                .onNodeWithTag("viewport")
                .fetchSemanticsNode()
                .boundsInRoot
        val contentPx =
            compose
                .onNodeWithTag("content")
                .fetchSemanticsNode()
                .boundsInRoot
        val clearancePx =
            compose
                .onNodeWithTag("clearance")
                .fetchSemanticsNode()
                .boundsInRoot
        assertEquals(viewportPx.height, contentPx.height, 0.5f)
        assertEquals(expectedInsetPx, clearancePx.height, 0.5f)
        listOf("홈", "식사", "운동", "성장").forEach {
            compose.onNodeWithText(it).assertWidthIsAtLeast(48.dp)
        }
    }
}
