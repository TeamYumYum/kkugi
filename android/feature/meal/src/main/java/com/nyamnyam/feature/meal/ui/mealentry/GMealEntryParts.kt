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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GChip
import com.nyamnyam.designsystem.g.GSheet
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.GMealButton
import com.nyamnyam.feature.meal.ui.GMealField
import com.nyamnyam.feature.meal.ui.GMealNotice
import com.nyamnyam.feature.meal.ui.gGrams
import com.nyamnyam.feature.meal.ui.gKcal

/**
 * 담은 음식 한 줄. 목록 음식은 양 입력과 그 양의 영양을, 목록 밖 음식은 "영양 정보 없음"을 보인다.
 * 식사 입력(S15P31E101-247)과 사진 인식 확인(S15P31E101-262)이 함께 쓴다.
 *
 * @param onReplace 있으면 "바꾸기"를 보인다. 사진 인식 후보를 다른 음식으로 바꿀 때 쓴다
 */
@Composable
internal fun GMealFoodRow(
    food: MealEntryFood,
    showErrors: Boolean,
    onGramsChanged: (String) -> Unit,
    onRemove: () -> Unit,
    enabled: Boolean = true,
    onReplace: (() -> Unit)? = null,
) {
    val spacing = GTheme.spacing
    var editing by rememberSaveable(food.key) { mutableStateOf(false) }
    var draft by rememberSaveable(food.key) { mutableStateOf(food.gramsInput.orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
        Text(food.name, style = GTheme.typography.section)
        if (food.catalogId == null) {
            Text("영양 정보 없음", color = GTheme.colors.muted)
            if (onReplace != null) GMealButton("다른 음식으로", onReplace, enabled = enabled, tone = GButtonTone.Neutral)
            GMealButton("빼기", onRemove, enabled = enabled, tone = GButtonTone.Neutral)
        } else {
            if (onReplace != null) GMealButton("바꾸기", onReplace, enabled = enabled, tone = GButtonTone.Neutral)
            GMealButton(
                text = "${food.gramsInput.orEmpty()}g · 양 고치기",
                onClick = {
                    draft = food.gramsInput.orEmpty()
                    editing = true
                },
                enabled = enabled,
                tone = GButtonTone.Neutral,
            )
            if (showErrors && validGrams(food.gramsInput.orEmpty()) == null) GMealNotice("1~5000g의 정수를 입력해 주세요.")
            Text(
                "${food.nutrition.kcal.toPlainString()}kcal · 탄수화물 ${food.nutrition.carbohydrateG.toPlainString()}g",
                color = GTheme.colors.muted,
            )
            Text(
                "단백질 ${food.nutrition.proteinG.toPlainString()}g · 지방 ${food.nutrition.fatG.toPlainString()}g",
                color = GTheme.colors.muted,
            )
        }
    }
    if (editing && enabled) {
        GSheet(onDismiss = { editing = false }, title = food.name) {
            if (onReplace != null) {
                GMealButton("다른 음식으로", {
                    editing = false
                    onReplace()
                }, tone = GButtonTone.Neutral)
            }
            GMealField(
                value = draft,
                onValueChange = { draft = it },
                label = "${food.name} 양",
                unit = "g",
                errorMessage = if (validGrams(draft) == null) "1~5000g의 정수를 입력해 주세요." else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            val nutrition = validGrams(draft)?.let(food.nutritionPer100g::forGrams)
            if (nutrition != null) {
                GText("${nutrition.kcal.gKcal()}kcal", style = GTheme.typography.number)
                GText("탄수화물 ${nutrition.carbohydrateG.gGrams()}g · 단백질 ${nutrition.proteinG.gGrams()}g · 지방 ${nutrition.fatG.gGrams()}g")
            }
            GMealButton("빼기", {
                editing = false
                onRemove()
            }, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
            GMealButton("적용", {
                onGramsChanged(draft)
                editing = false
            }, Modifier.fillMaxWidth(), enabled = validGrams(draft) != null)
        }
    }
}

/** 음식 목록에 없는 음식을 이름만으로 담는 카드 */
@Composable
internal fun GDirectFoodCard(
    name: String,
    onNameChanged: (String) -> Unit,
    onAdd: () -> Unit,
    enabled: Boolean = true,
) {
    val spacing = GTheme.spacing
    GCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            Text("목록에 없는 음식 추가", style = GTheme.typography.section, fontWeight = FontWeight.Bold)
            Text("찾는 음식이 없을 때 이름만 입력해 기록할 수 있어요.", color = GTheme.colors.muted)
            GMealField(
                value = name,
                onValueChange = onNameChanged,
                label = "음식 이름",
                placeholder = "예: 집에서 만든 반찬",
                enabled = enabled,
            )
            GMealButton(
                text = "먹은 음식에 담기",
                onClick = onAdd,
                enabled = name.isNotBlank() && enabled,
                tone = GButtonTone.Neutral,
            )
        }
    }
}

/** 식사 구분과 오늘의 식사 시각을 고르는 카드 */
@Composable
internal fun GMealInfoCard(
    mealType: MealType,
    timeInput: String,
    showTimeError: Boolean,
    onMealTypeChanged: (MealType) -> Unit,
    onTimeChanged: (String) -> Unit,
    enabled: Boolean = true,
) {
    val spacing = GTheme.spacing
    GCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
            Text("식사 정보", style = GTheme.typography.section, fontWeight = FontWeight.Bold)
            Text("식사 구분", style = GTheme.typography.body, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                MealType.entries.forEach { type ->
                    GChip(
                        text = type.label,
                        selected = mealType == type,
                        onClick = { onMealTypeChanged(type) },
                        enabled = enabled,
                    )
                }
            }
            GMealField(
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
