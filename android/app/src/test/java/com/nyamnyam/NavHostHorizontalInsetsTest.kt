package com.nyamnyam

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** app은 Compose JVM 테스트 설정이 없어 기존 NavHostStatusBarTest처럼 화면 조립 코드를 검사한다. */
class NavHostHorizontalInsetsTest {
    private fun source(name: String): String = File("src/main/java/com/nyamnyam/$name.kt").readText()

    @Test
    fun activityOnlyInsetsBottomSoHomeBackgroundCanFillCutout() {
        val activity = source("MainActivity")
        assertTrue(activity.contains("WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)"))
        assertFalse(activity.contains("WindowInsetsSides.Horizontal"))
    }

    @Test
    fun ordinaryScreensPaintSideBackgroundBeforePaddingContent() {
        val screen =
            source(
                "NyamNavHost",
            ).substringAfter("private fun NavGraphBuilder.screen(").substringBefore("private fun NyamNavGraph(")
        assertTrue(screen.contains("\"meal-home\", \"workout-home\", \"my\" -> GTheme.colors.background"))
        assertTrue(
            screen.contains("NutritionChatNavigation.ROUTE, WeeklyReportNavigation.ROUTE, WEIGHT_RECORDS_ROUTE, TARGET_CALORIE_ROUTE ->"),
        )
        assertTrue(screen.contains("else -> KkugiTheme.colors.bgLayerDefault"))
        assertTrue(screen.indexOf(".drawBehind") < screen.indexOf(".windowInsetsPadding"))
        assertTrue(screen.contains("Size(left, size.height)"))
        assertTrue(screen.contains("Offset(size.width - right, 0f)"))
        assertTrue(screen.contains("WindowInsetsSides.Horizontal + WindowInsetsSides.Top"))
    }

    @Test
    fun bottomTabsAndGrowthRetainHorizontalSafety() {
        val navHost = source("NyamNavHost")
        val tabs = navHost.substringAfter("GBottomBar(").substringBefore("/**")
        val growth = navHost.substringAfter("composable(route = \"growth-home\")").substringBefore("// 주간 리포트")
        assertTrue(tabs.contains(".windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))"))
        assertTrue(growth.contains("modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))"))
    }
}
