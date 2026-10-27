package com.nyamnyam.feature.meal.ui.mealedit

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import com.nyamnyam.designsystem.component.KkugiAlertDialog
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
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.currentMealTime
import com.nyamnyam.feature.meal.ui.mealentry.parseMealTime
import com.nyamnyam.feature.meal.ui.mealentry.validGrams
import com.nyamnyam.feature.meal.ui.mealentry.validMealDateTime
import java.math.BigDecimal
import java.time.LocalDateTime

/** [MealEditScreen]의 콜백 묶음 */
data class MealEditActions(
    val onBack: () -> Unit = {},
    val onGone: () -> Unit = {},
    val onRetryLoad: () -> Unit = {},
    val onGramsChanged: (String, String) -> Unit = { _, _ -> },
    val onFoodRemoved: (String) -> Unit = {},
    val onSearchFoods: () -> Unit = {},
    val onDirectNameChanged: (String) -> Unit = {},
    val onDirectFoodAdded: () -> Unit = {},
    val onMealTypeChanged: (MealType) -> Unit = {},
    val onTimeChanged: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDiscardConfirmed: () -> Unit = {},
    val onDiscardDismissed: () -> Unit = {},
)

/**
 * 저장한 오늘 식사의 수정 화면(REQ-MEAL-09). 상태와 콜백만 받는 무상태 화면이다(규칙 screen-no-viewmodel-param).
 * 기존 음식의 영양은 서버가 저장한 값이며, 양을 바꾸면 저장할 때 서버가 다시 계산한다고 안내한다.
 */
@Composable
fun MealEditScreen(
    uiState: MealEditUiState,
    actions: MealEditActions,
    modifier: Modifier = Modifier,
    now: LocalDateTime = currentMealTime(),
) {
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkugiAppBar(title = "식사 수정", onBack = actions.onBack)
        when (uiState.status) {
            MealEditStatus.LOADING -> Notice(text = "식사 기록을 불러오는 중", modifier = Modifier.weight(1f))
            MealEditStatus.LOAD_FAILED ->
                Notice(
                    text = if (uiState.loadFailedByNetwork) "인터넷 연결을 확인해 주세요" else "식사 기록을 불러오지 못했어요",
                    buttonText = "다시 시도",
                    onClick = actions.onRetryLoad,
                    modifier = Modifier.weight(1f),
                )
            MealEditStatus.GONE ->
                Notice(
                    text = "이미 지웠거나 찾을 수 없는 기록이에요",
                    buttonText = "식사 목록으로",
                    onClick = actions.onGone,
                    modifier = Modifier.weight(1f),
                )
            MealEditStatus.LOCKED ->
                Notice(
                    text = "지난 날짜의 식사는 고칠 수 없어요",
                    detail = "한국 시간 자정이 지나면 그날의 기록은 고치거나 지울 수 없어요.",
                    buttonText = "돌아가기",
                    onClick = actions.onBack,
                    modifier = Modifier.weight(1f),
                )
            MealEditStatus.EDITING -> EditingContent(uiState, actions, now, Modifier.weight(1f))
        }
    }
    if (uiState.showDiscardConfirm) {
        KkugiAlertDialog(
            title = "수정을 그만둘까요?",
            description = "고친 내용은 저장되지 않아요.",
            onDismissRequest = actions.onDiscardDismissed,
            confirmText = "그만두기",
            onConfirm = actions.onDiscardConfirmed,
            dismissText = "계속 고치기",
        )
    }
}

@Composable
private fun EditingContent(
    uiState: MealEditUiState,
    actions: MealEditActions,
    now: LocalDateTime,
    modifier: Modifier,
) {
    val spacing = KkugiTheme.spacing
    val parsedTime = parseMealTime(uiState.timeInput)
    val date = uiState.mealDate
    val invalidTime = parsedTime == null || date == null || !validMealDateTime(LocalDateTime.of(date, parsedTime), now)
    Column(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(spacing.x4),
        ) {
            item { Text("먹은 음식", style = KkugiTheme.typography.t7, fontWeight = FontWeight.Bold) }
            items(uiState.items, key = { it.key }) { item ->
                KkugiCard(modifier = Modifier.fillMaxWidth()) {
                    EditItemRow(item, uiState.showErrors, uiState.isSaving, actions)
                }
            }
            if (uiState.items.isEmpty()) {
                item {
                    KkugiCard(modifier = Modifier.fillMaxWidth(), style = KkugiCardStyle.Weak) {
                        Text(
                            "음식을 한 개 이상 담아야 저장할 수 있어요.",
                            color = if (uiState.showErrors) KkugiTheme.colors.fgCritical else KkugiTheme.colors.fgNeutralMuted,
                        )
                    }
                }
            }
            item {
                KkugiButton(
                    text = "음식 검색해서 담기",
                    onClick = actions.onSearchFoods,
                    enabled = !uiState.isSaving,
                    variant = KkugiButtonVariant.NeutralWeak,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                KkugiCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                        Text("목록에 없는 음식 추가", style = KkugiTheme.typography.t6, fontWeight = FontWeight.Bold)
                        Text("이름만 기록하며 영양 정보는 없어요.", color = KkugiTheme.colors.fgNeutralMuted)
                        KkugiTextField(
                            value = uiState.directNameInput,
                            onValueChange = actions.onDirectNameChanged,
                            label = "음식 이름",
                            placeholder = "예: 집에서 만든 반찬",
                        )
                        KkugiButton(
                            text = "먹은 음식에 담기",
                            onClick = actions.onDirectFoodAdded,
                            enabled = uiState.directNameInput.isNotBlank() && !uiState.isSaving,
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
                            description = "오늘 00:00부터 현재 시각까지만 고를 수 있어요.",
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
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            KkugiButton(
                text = "저장하기",
                onClick = actions.onSave,
                enabled = uiState.isDirty,
                loading = uiState.isSaving,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun EditItemRow(
    item: MealEditItem,
    showErrors: Boolean,
    saving: Boolean,
    actions: MealEditActions,
) {
    val spacing = KkugiTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(item.name, style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            KkugiButton(
                text = "빼기",
                onClick = { actions.onFoodRemoved(item.key) },
                enabled = !saving,
                variant = KkugiButtonVariant.NeutralWeak,
            )
        }
        if (item.isDirect) {
            Text("영양 정보 없음", color = KkugiTheme.colors.fgNeutralMuted)
            return@Column
        }
        KkugiTextField(
            value = item.gramsInput.orEmpty(),
            onValueChange = { actions.onGramsChanged(item.key, it) },
            label = "${item.name} 양",
            unit = "g",
            errorMessage = if (showErrors && validGrams(item.gramsInput.orEmpty()) == null) "1~5000g의 정수를 입력해 주세요." else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        val nutrition = item.shownNutrition
        when {
            nutrition != null -> NutritionText(nutrition)
            item.needsRecalculation && !item.hasInvalidGrams ->
                Text("양을 바꿨어요. 저장하면 바뀐 양으로 영양을 다시 계산해요.", color = KkugiTheme.colors.fgNeutralMuted)
        }
    }
}

@Composable
private fun NutritionText(nutrition: MealNutrition) {
    Text(
        "${nutrition.kcal.toPlainString()}kcal · 탄수화물 ${nutrition.carbohydrateG.toPlainString()}g",
        color = KkugiTheme.colors.fgNeutralMuted,
    )
    Text(
        "단백질 ${nutrition.proteinG.toPlainString()}g · 지방 ${nutrition.fatG.toPlainString()}g",
        color = KkugiTheme.colors.fgNeutralMuted,
    )
}

@Composable
private fun Notice(
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    buttonText: String? = null,
    onClick: () -> Unit = {},
) {
    val spacing = KkugiTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth().padding(spacing.globalGutter),
        verticalArrangement = Arrangement.spacedBy(spacing.x3),
    ) {
        Text(
            text,
            style = KkugiTheme.typography.t6,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        detail?.let { Text(it, color = KkugiTheme.colors.fgNeutralMuted) }
        buttonText?.let { KkugiButton(text = it, onClick = onClick, variant = KkugiButtonVariant.NeutralWeak) }
    }
}

@Preview(showBackground = true)
@Composable
private fun MealEditScreenPreview() {
    val now = currentMealTime()
    KkugiTheme {
        MealEditScreen(
            uiState =
                MealEditUiState(
                    status = MealEditStatus.EDITING,
                    items =
                        listOf(
                            MealEditItem(
                                key = "item:0",
                                foodId = 1,
                                name = "비빔밥",
                                candidateRank = 1,
                                gramsInput = "300",
                                savedGrams = 300,
                                savedNutrition = MealNutrition(BigDecimal("560"), BigDecimal("80"), BigDecimal("18"), BigDecimal("15")),
                            ),
                            MealEditItem(key = "item:1", foodId = null, name = "집에서 만든 반찬"),
                        ),
                    mealType = MealType.LUNCH,
                    mealDate = now.toLocalDate(),
                    timeInput = "12:30",
                ),
            actions = MealEditActions(),
            now = now,
        )
    }
}
