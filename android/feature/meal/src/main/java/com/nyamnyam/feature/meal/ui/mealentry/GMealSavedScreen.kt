package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.ui.GMealPage
import com.nyamnyam.feature.meal.ui.gKcal

@Composable
fun GMealSavedScreen(
    savedMeal: SavedMeal,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GMealPage("저장 완료", modifier) {
        GCharacter("f-smile", Modifier.size(128.dp), contentDescription = null)
        val mealType = MealType.entries.firstOrNull { it.name == savedMeal.mealType }?.label ?: "식사"
        GText("$mealType 기록 완료!", style = GTheme.typography.title)
        GText(savedMeal.foodNames.joinToString(", "))
        GCard(Modifier.fillMaxWidth()) {
            GText("이번 식사", color = GTheme.colors.muted)
            GText("${savedMeal.totalKcal.gKcal()}kcal", style = GTheme.typography.number)
        }
        GButton("확인", onDone, Modifier.fillMaxWidth())
    }
}
