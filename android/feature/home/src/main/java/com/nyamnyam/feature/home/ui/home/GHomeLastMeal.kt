package com.nyamnyam.feature.home.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.LastMealStatus

@Composable
internal fun GHomeLastMeal(
    lastMeal: HomeLastMeal,
    onRecord: (HomeLastMealFood) -> Unit,
) {
    val food = lastMeal.food.takeIf { lastMeal.status == LastMealStatus.RECOMMENDED }
    val details =
        food?.let {
            val n = it.nutrition
            "${it.name}, ${it.grams}g, ${n.kcal.toPlainString()} kcal, " +
                "탄수화물 ${n.carbohydrateG.toPlainString()}g, 단백질 ${n.proteinG.toPlainString()}g, 지방 ${n.fatG.toPlainString()}g"
        }
    val message = HomeTexts.lastMealMessage(lastMeal.status)
    val clickModifier =
        if (food != null) {
            Modifier.clickable(onClickLabel = HomeTexts.LAST_MEAL_RECORD, role = Role.Button) { onRecord(food) }
        } else {
            Modifier
        }
    GCard(
        modifier =
            Modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget).then(clickModifier).clearAndSetSemantics {
                contentDescription =
                    listOfNotNull(message, details, lastMeal.reason, food?.let { HomeTexts.LAST_MEAL_RECORD }).joinToString(". ")
                if (food != null) {
                    role = Role.Button
                    onClick(label = HomeTexts.LAST_MEAL_RECORD) {
                        onRecord(food)
                        true
                    }
                }
            },
    ) {
        GText(HomeTexts.LAST_MEAL_TITLE, style = GTheme.typography.section)
        if (food == null) {
            GText(message)
        } else {
            GText("${food.name} · ${food.grams}g", style = GTheme.typography.section)
            GText("${food.nutrition.kcal.toPlainString()} kcal")
            GText(
                "탄 ${food.nutrition.carbohydrateG.toPlainString()}g · 단 ${food.nutrition.proteinG.toPlainString()}g · 지 ${food.nutrition.fatG.toPlainString()}g",
            )
            lastMeal.reason?.let { GText(it) }
            GText(HomeTexts.LAST_MEAL_RECORD)
        }
    }
}
