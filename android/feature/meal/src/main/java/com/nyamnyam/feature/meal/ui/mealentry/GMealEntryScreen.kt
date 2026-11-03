package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.foundation.background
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
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.ui.GMealBottomBar
import com.nyamnyam.feature.meal.ui.GMealButton
import com.nyamnyam.feature.meal.ui.GMealNotice
import java.time.LocalDateTime

/** 검색과 저장 사이의 식사 편집 화면. 서버에 저장하기 전까지의 입력값만 보여 준다. */
@Composable
fun GMealEntryScreen(
    uiState: MealEntryUiState,
    actions: MealEntryActions,
    modifier: Modifier = Modifier,
    now: LocalDateTime = currentMealTime(),
) {
    val spacing = GTheme.spacing
    val parsedTime = parseMealTime(uiState.timeInput)
    val invalidTime =
        parsedTime == null ||
            !validMealDateTime(LocalDateTime.of(uiState.mealDate, parsedTime), now)

    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(title = "식사 내용 입력", onBack = actions.onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding =
                androidx.compose.foundation.layout
                    .PaddingValues(spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            item {
                Text("먹은 음식", style = GTheme.typography.title, fontWeight = FontWeight.Bold)
            }
            if (uiState.foods.isEmpty()) {
                item {
                    GCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.small)) {
                            Text("아직 담은 음식이 없어요", style = GTheme.typography.body, fontWeight = FontWeight.Bold)
                            Text("아래에서 음식 이름을 입력해 담아 주세요.", color = GTheme.colors.muted)
                        }
                    }
                }
            }
            items(uiState.foods, key = { it.key }) { food ->
                GCard(modifier = Modifier.fillMaxWidth()) {
                    GMealFoodRow(
                        food = food,
                        showErrors = uiState.showErrors,
                        onGramsChanged = { actions.onGramsChanged(food.key, it) },
                        onRemove = { actions.onFoodRemoved(food.key) },
                    )
                }
            }
            if (uiState.foods.isEmpty() && uiState.showErrors) {
                item { Text("음식을 한 개 이상 담아 주세요.", color = GTheme.colors.danger) }
            }
            item {
                GDirectFoodCard(
                    name = uiState.directNameInput,
                    onNameChanged = actions.onDirectNameChanged,
                    onAdd = actions.onDirectFoodAdded,
                )
            }
            item {
                GMealInfoCard(
                    mealType = uiState.mealType,
                    timeInput = uiState.timeInput,
                    showTimeError = uiState.showErrors && invalidTime,
                    onMealTypeChanged = actions.onMealTypeChanged,
                    onTimeChanged = actions.onTimeChanged,
                )
            }
        }
        uiState.saveError?.let { error ->
            GMealNotice(
                text = error,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        GMealBottomBar {
            GMealButton(
                text = "저장하기",
                onClick = actions.onNext,
                enabled = uiState.foods.isNotEmpty() || uiState.directNameInput.isNotBlank(),
                loading = uiState.isSaving,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
