package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.component.KkugiChip
import com.nyamnyam.designsystem.component.KkugiTextField
import com.nyamnyam.designsystem.theme.KkugiTheme
import java.math.BigDecimal
import java.time.LocalDateTime

data class MealEntryActions(
    val onBack: () -> Unit = {},
    val onGramsChanged: (String, String) -> Unit = { _, _ -> },
    val onDirectNameChanged: (String) -> Unit = {},
    val onDirectFoodAdded: () -> Unit = {},
    val onFoodRemoved: (String) -> Unit = {},
    val onMealTypeChanged: (MealType) -> Unit = {},
    val onTimeChanged: (String) -> Unit = {},
    val onNext: () -> Unit = {},
)

/** 검색과 저장 사이의 식사 편집 화면. 서버에 저장하기 전까지의 입력값만 보여 준다. */
@Composable
fun MealEntryScreen(
    uiState: MealEntryUiState,
    actions: MealEntryActions,
    modifier: Modifier = Modifier,
    now: LocalDateTime = currentMealTime(),
) {
    val spacing = KkugiTheme.spacing
    val parsedTime = parseMealTime(uiState.timeInput)
    val invalidTime =
        parsedTime == null ||
            !validMealDateTime(LocalDateTime.of(uiState.mealDate, parsedTime), now)

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkugiAppBar(title = "식사 내용 입력", onBack = actions.onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(spacing.x4),
        ) {
            item {
                Text("먹은 음식", style = KkugiTheme.typography.t7, fontWeight = FontWeight.Bold)
            }
            if (uiState.foods.isEmpty()) {
                item {
                    KkugiCard(modifier = Modifier.fillMaxWidth(), style = KkugiCardStyle.Weak) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                            Text("아직 담은 음식이 없어요", style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold)
                            Text("아래에서 음식 이름을 입력해 담아 주세요.", color = KkugiTheme.colors.fgNeutralMuted)
                        }
                    }
                }
            }
            items(uiState.foods, key = { it.key }) { food ->
                KkugiCard(modifier = Modifier.fillMaxWidth()) {
                    FoodEntryRow(food, uiState.showErrors, actions)
                }
            }
            if (uiState.foods.isEmpty() && uiState.showErrors) {
                item { Text("음식을 한 개 이상 담아 주세요.", color = KkugiTheme.colors.fgCritical) }
            }
            item {
                KkugiCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                        Text("목록에 없는 음식 추가", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
                        Text("찾는 음식이 없을 때 이름만 입력해 기록할 수 있어요.", color = KkugiTheme.colors.fgNeutralMuted)
                        KkugiTextField(
                            value = uiState.directNameInput,
                            onValueChange = actions.onDirectNameChanged,
                            label = "음식 이름",
                            placeholder = "예: 집에서 만든 반찬",
                        )
                        KkugiButton(
                            text = "먹은 음식에 담기",
                            onClick = actions.onDirectFoodAdded,
                            enabled = uiState.directNameInput.isNotBlank(),
                            variant = KkugiButtonVariant.NeutralWeak,
                        )
                    }
                }
            }
            item {
                KkugiCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                        Text("식사 정보", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
                        Text("식사 구분", style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(spacing.x2),
                        ) {
                            MealType.entries.forEach { mealType ->
                                KkugiChip(
                                    text = mealType.label,
                                    selected = uiState.mealType == mealType,
                                    onClick = { actions.onMealTypeChanged(mealType) },
                                    role = Role.RadioButton,
                                )
                            }
                        }
                        KkugiTextField(
                            value = uiState.timeInput,
                            onValueChange = actions.onTimeChanged,
                            label = "식사한 시각",
                            placeholder = "HH:mm",
                            description = "오늘 00:00부터 현재 시각까지만 선택할 수 있어요.",
                            errorMessage = if (uiState.showErrors && invalidTime) "오늘의 현재 시각 이전으로 입력해 주세요." else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        )
                    }
                }
            }
        }
        uiState.saveError?.let { error ->
            KkugiCallout(
                text = error,
                tone = KkugiCalloutTone.Warning,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            KkugiButton(
                text = "저장하기",
                onClick = actions.onNext,
                enabled = uiState.foods.isNotEmpty() || uiState.directNameInput.isNotBlank(),
                loading = uiState.isSaving,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FoodEntryRow(
    food: MealEntryFood,
    showErrors: Boolean,
    actions: MealEntryActions,
) {
    val spacing = KkugiTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(food.name, style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            KkugiButton(
                text = "빼기",
                onClick = { actions.onFoodRemoved(food.key) },
                variant = KkugiButtonVariant.NeutralWeak,
            )
        }
        if (food.catalogId == null) {
            Text("영양 정보 없음", color = KkugiTheme.colors.fgNeutralMuted)
        } else {
            KkugiTextField(
                value = food.gramsInput.orEmpty(),
                onValueChange = { actions.onGramsChanged(food.key, it) },
                label = "${food.name} 양",
                unit = "g",
                errorMessage = if (showErrors && validGrams(food.gramsInput.orEmpty()) == null) "1~5000g의 정수를 입력해 주세요." else null,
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

@Preview(showBackground = true)
@Composable
private fun MealEntryScreenPreview() {
    val now = currentMealTime()
    KkugiTheme {
        MealEntryScreen(
            uiState =
                MealEntryUiState(
                    foods =
                        listOf(
                            MealEntryFood(
                                "catalog:1",
                                1,
                                "김밥",
                                MealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4")),
                            ),
                            MealEntryFood("direct:1", null, "집에서 만든 반찬"),
                        ),
                    directNameInput = "",
                    mealType = defaultMealType(now.toLocalTime()),
                    mealDate = now.toLocalDate(),
                    timeInput = formatMealTime(now.toLocalTime()),
                ),
            actions = MealEntryActions(),
            now = now,
        )
    }
}
