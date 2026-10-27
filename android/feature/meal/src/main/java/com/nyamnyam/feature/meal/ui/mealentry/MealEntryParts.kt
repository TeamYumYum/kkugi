package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 담은 음식 한 줄. 목록 음식은 양 입력과 그 양의 영양을, 목록 밖 음식은 "영양 정보 없음"을 보인다.
 * 식사 입력(S15P31E101-247)과 사진 인식 확인(S15P31E101-262)이 함께 쓴다.
 *
 * @param onReplace 있으면 "바꾸기"를 보인다. 사진 인식 후보를 다른 음식으로 바꿀 때 쓴다
 */
@Composable
internal fun MealFoodRow(
    food: MealEntryFood,
    showErrors: Boolean,
    onGramsChanged: (String) -> Unit,
    onRemove: () -> Unit,
    enabled: Boolean = true,
    onReplace: (() -> Unit)? = null,
) {
    val spacing = KkugiTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
            Text(food.name, style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (onReplace != null) {
                KkugiButton(text = "바꾸기", onClick = onReplace, enabled = enabled, variant = KkugiButtonVariant.NeutralWeak)
            }
            KkugiButton(text = "빼기", onClick = onRemove, enabled = enabled, variant = KkugiButtonVariant.NeutralWeak)
        }
        if (food.catalogId == null) {
            Text("영양 정보 없음", color = KkugiTheme.colors.fgNeutralMuted)
        } else {
            KkugiTextField(
                value = food.gramsInput.orEmpty(),
                onValueChange = onGramsChanged,
                label = "${food.name} 양",
                unit = "g",
                errorMessage = if (showErrors && validGrams(food.gramsInput.orEmpty()) == null) "1~5000g의 정수를 입력해 주세요." else null,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            Text(
                "${food.nutrition.kcal.toPlainString()}kcal · 탄수화물 ${food.nutrition.carbohydrateG.toPlainString()}g",
                color = KkugiTheme.colors.fgNeutralMuted,
            )
            Text(
                "단백질 ${food.nutrition.proteinG.toPlainString()}g · 지방 ${food.nutrition.fatG.toPlainString()}g",
                color = KkugiTheme.colors.fgNeutralMuted,
            )
        }
    }
}

/** 음식 목록에 없는 음식을 이름만으로 담는 카드 */
@Composable
internal fun DirectFoodCard(
    name: String,
    onNameChanged: (String) -> Unit,
    onAdd: () -> Unit,
    enabled: Boolean = true,
) {
    val spacing = KkugiTheme.spacing
    KkugiCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
            Text("목록에 없는 음식 추가", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
            Text("찾는 음식이 없을 때 이름만 입력해 기록할 수 있어요.", color = KkugiTheme.colors.fgNeutralMuted)
            KkugiTextField(
                value = name,
                onValueChange = onNameChanged,
                label = "음식 이름",
                placeholder = "예: 집에서 만든 반찬",
                enabled = enabled,
            )
            KkugiButton(
                text = "먹은 음식에 담기",
                onClick = onAdd,
                enabled = name.isNotBlank() && enabled,
                variant = KkugiButtonVariant.NeutralWeak,
            )
        }
    }
}

/** 식사 구분과 오늘의 식사 시각을 고르는 카드 */
@Composable
internal fun MealInfoCard(
    mealType: MealType,
    timeInput: String,
    showTimeError: Boolean,
    onMealTypeChanged: (MealType) -> Unit,
    onTimeChanged: (String) -> Unit,
    enabled: Boolean = true,
) {
    val spacing = KkugiTheme.spacing
    KkugiCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
            Text("식사 정보", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
            Text("식사 구분", style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.x2),
            ) {
                MealType.entries.forEach { type ->
                    KkugiChip(
                        text = type.label,
                        selected = mealType == type,
                        onClick = { onMealTypeChanged(type) },
                        enabled = enabled,
                        role = Role.RadioButton,
                    )
                }
            }
            KkugiTextField(
                value = timeInput,
                onValueChange = onTimeChanged,
                label = "식사한 시각",
                placeholder = "HH:mm",
                description = "오늘 00:00부터 현재 시각까지만 선택할 수 있어요.",
                errorMessage = if (showTimeError) "오늘의 현재 시각 이전으로 입력해 주세요." else null,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            )
        }
    }
}
