package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.designsystem.R as DesignR

/** 서버 저장 성공 응답이 있을 때만 표시한다. 목표·스트릭 값은 별도 조회 전까지 추측해서 표시하지 않는다. */
@Composable
fun MealSavedScreen(
    savedMeal: SavedMeal,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val mealType = MealType.entries.firstOrNull { it.name == savedMeal.mealType }?.label ?: "식사"
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(title = "저장 완료")
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(spacing.globalGutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.x4),
        ) {
            Image(
                painter = painterResource(DesignR.drawable.kkugi_character_front),
                contentDescription = "꾸기",
                modifier = Modifier.size(128.dp),
            )
            Text("$mealType 기록 완료!", style = KkugiTheme.typography.t9, fontWeight = FontWeight.Bold)
            Text(savedMeal.foodNames.joinToString(", "), style = KkugiTheme.typography.t5)
            KkugiCard(modifier = Modifier.fillMaxWidth()) {
                Text("이번 식사", style = KkugiTheme.typography.t4, color = KkugiTheme.colors.fgNeutralMuted)
                Text(
                    "${savedMeal.totalKcal.toPlainString()}kcal",
                    style = KkugiTheme.typography.t9,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            KkugiButton(
                text = "확인",
                onClick = onDone,
                variant = KkugiButtonVariant.NeutralWeak,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
