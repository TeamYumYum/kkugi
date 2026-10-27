package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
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
                    MealFoodRow(
                        food = food,
                        showErrors = uiState.showErrors,
                        onGramsChanged = { actions.onGramsChanged(food.key, it) },
                        onRemove = { actions.onFoodRemoved(food.key) },
                    )
                }
            }
            if (uiState.foods.isEmpty() && uiState.showErrors) {
                item { Text("음식을 한 개 이상 담아 주세요.", color = KkugiTheme.colors.fgCritical) }
            }
            item {
                DirectFoodCard(
                    name = uiState.directNameInput,
                    onNameChanged = actions.onDirectNameChanged,
                    onAdd = actions.onDirectFoodAdded,
                )
            }
            item {
                MealInfoCard(
                    mealType = uiState.mealType,
                    timeInput = uiState.timeInput,
                    showTimeError = uiState.showErrors && invalidTime,
                    onMealTypeChanged = actions.onMealTypeChanged,
                    onTimeChanged = actions.onTimeChanged,
                )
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
