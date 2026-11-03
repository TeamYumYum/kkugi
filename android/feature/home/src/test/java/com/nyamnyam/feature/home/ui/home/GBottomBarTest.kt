package com.nyamnyam.feature.home.ui.home

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.designsystem.g.GBottomBar
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Lives here because home already provides Compose/Robolectric test dependencies. */
@RunWith(RobolectricTestRunner::class)
class GBottomBarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun captureDoesNotSelectTab() {
        var captures = 0
        val selected = mutableListOf<KkugiTab>()
        compose.setContent {
            GTheme { GBottomBar(KkugiTab.Home, selected::add, { captures++ }, captureAvailable = false) }
        }
        compose.onNodeWithContentDescription("식사 촬영").performClick()
        compose.onNodeWithText("홈").assertIsSelected()
        assertEquals(1, captures)
        assertEquals(emptyList<KkugiTab>(), selected)
    }

    @Test
    fun tabsSelectIndependently() {
        var captures = 0
        val selected = mutableListOf<KkugiTab>()
        compose.setContent { GTheme { GBottomBar(KkugiTab.Home, selected::add, { captures++ }) } }
        listOf("홈", "식사", "운동", "마이").forEach { compose.onNodeWithText(it).performClick() }
        assertEquals(listOf(KkugiTab.Home, KkugiTab.Meal, KkugiTab.Workout, KkugiTab.My), selected)
        assertEquals(0, captures)
        compose.onNodeWithText("성장").assertDoesNotExist()
    }
}
