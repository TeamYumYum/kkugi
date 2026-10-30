package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.ui.mealentry.DirectFoodCard
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealFoodRow
import com.nyamnyam.feature.meal.ui.mealentry.MealInfoCard
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.currentMealTime
import com.nyamnyam.feature.meal.ui.mealentry.parseMealTime
import com.nyamnyam.feature.meal.ui.mealentry.validMealDateTime
import java.math.BigDecimal
import java.time.LocalDateTime

/** [MealPhotoConfirmScreen]의 콜백 묶음 */
data class MealPhotoConfirmActions(
    val onBack: () -> Unit = {},
    val onGramsChanged: (String, String) -> Unit = { _, _ -> },
    val onFoodRemoved: (String) -> Unit = {},
    val onFoodReplace: (String) -> Unit = {},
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
 * 사진 인식 결과를 확인하고 고쳐 저장하는 화면(와이어프레임 `meal-confirm`, REQ-MEAL-02·03). 상태와 콜백만 받는 무상태 화면이다.
 * 맞으면 그대로 저장하고, 틀리면 후보를 바꾸거나 빼고 음식을 더한다. 음식 줄과 식사 정보 카드는 식사 입력 화면과 같은 부품이다.
 *
 * @param preview 보낸 사진의 미리보기. 메모리에만 있다
 */
@Composable
fun MealPhotoConfirmScreen(
    uiState: MealPhotoConfirmUiState,
    preview: Bitmap?,
    actions: MealPhotoConfirmActions,
    modifier: Modifier = Modifier,
    now: LocalDateTime = currentMealTime(),
) {
    val spacing = KkugiTheme.spacing
    val parsedTime = parseMealTime(uiState.timeInput)
    val date = uiState.mealDate
    val invalidTime = parsedTime == null || date == null || !validMealDateTime(LocalDateTime.of(date, parsedTime), now)
    val enabled = !uiState.isSaving
    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KkugiAppBar(title = stringResource(R.string.meal_photo_confirm_title), onBack = actions.onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(spacing.x4),
        ) {
            if (preview != null) item { ConfirmPhoto(preview) }
            if (!uiState.recognized) {
                item {
                    KkugiCallout(
                        text = stringResource(R.string.meal_photo_not_recognized),
                        tone = KkugiCalloutTone.Warning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Text(stringResource(R.string.meal_photo_confirm_foods), style = KkugiTheme.typography.t7, fontWeight = FontWeight.Bold)
            }
            items(uiState.foods, key = { it.key }) { food ->
                KkugiCard(modifier = Modifier.fillMaxWidth()) {
                    MealFoodRow(
                        food = food,
                        showErrors = uiState.showErrors,
                        onGramsChanged = { actions.onGramsChanged(food.key, it) },
                        onRemove = { actions.onFoodRemoved(food.key) },
                        enabled = enabled,
                        onReplace = if (food.candidateRank != null) ({ actions.onFoodReplace(food.key) }) else null,
                    )
                }
            }
            if (uiState.foods.isEmpty()) {
                item {
                    KkugiCard(modifier = Modifier.fillMaxWidth(), style = KkugiCardStyle.Weak) {
                        Text(
                            stringResource(R.string.meal_photo_confirm_empty),
                            color = if (uiState.showErrors) KkugiTheme.colors.fgCritical else KkugiTheme.colors.fgNeutralMuted,
                        )
                    }
                }
            }
            item {
                KkugiButton(
                    text = stringResource(R.string.meal_photo_confirm_search),
                    onClick = actions.onSearchFoods,
                    enabled = enabled,
                    variant = KkugiButtonVariant.NeutralWeak,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                DirectFoodCard(
                    name = uiState.directNameInput,
                    onNameChanged = actions.onDirectNameChanged,
                    onAdd = actions.onDirectFoodAdded,
                    enabled = enabled,
                )
            }
            item {
                MealInfoCard(
                    mealType = uiState.mealType,
                    timeInput = uiState.timeInput,
                    showTimeError = uiState.showErrors && invalidTime,
                    onMealTypeChanged = actions.onMealTypeChanged,
                    onTimeChanged = actions.onTimeChanged,
                    enabled = enabled,
                )
            }
        }
        uiState.saveError?.let { error ->
            KkugiCallout(
                text = stringResource(error.textRes()),
                tone = KkugiCalloutTone.Warning,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            KkugiButton(
                text = stringResource(R.string.meal_photo_confirm_save),
                onClick = actions.onSave,
                enabled = enabled,
                loading = uiState.isSaving,
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (uiState.showDiscardConfirm) {
        KkugiAlertDialog(
            title = stringResource(R.string.meal_photo_discard_title),
            description = stringResource(R.string.meal_photo_discard_description),
            onDismissRequest = actions.onDiscardDismissed,
            confirmText = stringResource(R.string.meal_photo_discard_confirm),
            onConfirm = actions.onDiscardConfirmed,
            dismissText = stringResource(R.string.meal_photo_discard_dismiss),
        )
    }
}

@Composable
private fun ConfirmPhoto(preview: Bitmap) {
    val image = remember(preview) { preview.asImageBitmap() }
    Image(
        bitmap = image,
        contentDescription = stringResource(R.string.meal_photo_preview_description),
        contentScale = ContentScale.Fit,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 240.dp)
                .clip(RoundedCornerShape(KkugiTheme.radius.r4)),
    )
}

private fun PhotoMealSaveError.textRes(): Int =
    when (this) {
        PhotoMealSaveError.NETWORK -> R.string.meal_photo_save_network
        PhotoMealSaveError.TIME -> R.string.meal_photo_save_time
        PhotoMealSaveError.ALREADY_SAVED -> R.string.meal_photo_save_already_saved
        PhotoMealSaveError.NO_ITEMS -> R.string.meal_photo_save_no_items
        PhotoMealSaveError.INVALID -> R.string.meal_photo_save_invalid
        PhotoMealSaveError.NOT_ONBOARDED -> R.string.meal_photo_save_not_onboarded
        PhotoMealSaveError.OTHER -> R.string.meal_photo_save_failed
    }

@Preview(showBackground = true)
@Composable
private fun MealPhotoConfirmScreenPreview() {
    val now = currentMealTime()
    KkugiTheme {
        MealPhotoConfirmScreen(
            uiState =
                MealPhotoConfirmUiState(
                    recognitionId = 42,
                    recognized = true,
                    foods =
                        listOf(
                            MealEntryFood(
                                key = "photo-item:0",
                                catalogId = 1,
                                name = "쌀밥",
                                nutritionPer100g =
                                    MealNutrition(
                                        BigDecimal("130"),
                                        BigDecimal("28.1"),
                                        BigDecimal("2.5"),
                                        BigDecimal("0.3"),
                                    ),
                                gramsInput = "210",
                                candidateRank = 1,
                            ),
                            MealEntryFood(key = "photo-item:1", catalogId = null, name = "집 반찬", candidateRank = 2),
                        ),
                    mealType = MealType.LUNCH,
                    mealDate = now.toLocalDate(),
                    timeInput = "12:30",
                ),
            preview = null,
            actions = MealPhotoConfirmActions(),
            now = now,
        )
    }
}
