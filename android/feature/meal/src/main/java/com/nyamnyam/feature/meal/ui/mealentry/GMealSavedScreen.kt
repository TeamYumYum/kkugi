package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GBadgeEarnedSheet
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.ui.GMealPage
import com.nyamnyam.feature.meal.ui.gKcal
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun GMealSavedScreen(
    savedMeal: SavedMeal,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var badgeIndex by rememberSaveable(savedMeal.id) { mutableIntStateOf(0) }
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
    savedMeal.newBadges.getOrNull(badgeIndex)?.let { badge ->
        key(badgeIndex) {
            GBadgeEarnedSheet(
                title = "${badge.name} 뱃지를 받았어요",
                description = badge.description,
                earnedOn = OffsetDateTime.parse(badge.earnedAt).format(DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)),
                onDismiss = { badgeIndex++ },
            )
        }
    }
}
