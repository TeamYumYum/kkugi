package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.ui.GMealBottomBar
import com.nyamnyam.feature.meal.ui.GMealButton
import com.nyamnyam.feature.meal.ui.GMealDiscardDialog
import com.nyamnyam.feature.meal.ui.GMealNotice
import com.nyamnyam.feature.meal.ui.GMealPage
import com.nyamnyam.feature.meal.ui.gGrams
import com.nyamnyam.feature.meal.ui.gKcal
import com.nyamnyam.feature.meal.ui.mealentry.GDirectFoodCard
import com.nyamnyam.feature.meal.ui.mealentry.GMealFoodRow
import com.nyamnyam.feature.meal.ui.mealentry.GMealInfoCard
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.currentMealTime
import com.nyamnyam.feature.meal.ui.mealentry.parseMealTime
import com.nyamnyam.feature.meal.ui.mealentry.plus
import com.nyamnyam.feature.meal.ui.mealentry.validMealDateTime
import java.time.LocalDateTime

/**
 * 사진 인식 결과를 확인하고 고쳐 저장하는 화면(와이어프레임 `meal-confirm`, REQ-MEAL-02·03). 상태와 콜백만 받는 무상태 화면이다.
 * 맞으면 그대로 저장하고, 틀리면 후보를 바꾸거나 빼고 음식을 더한다. 음식 줄과 식사 정보 카드는 식사 입력 화면과 같은 부품이다.
 *
 * @param preview 보낸 사진의 미리보기. 메모리에만 있다
 */
@Composable
fun GMealPhotoConfirmScreen(
    uiState: MealPhotoConfirmUiState,
    preview: Bitmap?,
    actions: MealPhotoConfirmActions,
    modifier: Modifier = Modifier,
    now: LocalDateTime = currentMealTime(),
    onRetake: () -> Unit = {},
) {
    val spacing = GTheme.spacing
    val parsedTime = parseMealTime(uiState.timeInput)
    val date = uiState.mealDate
    val invalidTime = parsedTime == null || date == null || !validMealDateTime(LocalDateTime.of(date, parsedTime), now)
    val enabled = !uiState.isSaving
    val total = uiState.foods.fold(MealNutrition.ZERO) { sum, food -> sum + food.nutrition }
    if (uiState.showDiscardConfirm) {
        GMealDiscardDialog(
            title = stringResource(R.string.meal_photo_discard_title),
            description = stringResource(R.string.meal_photo_discard_description),
            onDismissRequest = actions.onDiscardDismissed,
            confirmText = stringResource(R.string.meal_photo_discard_confirm),
            onConfirm = actions.onDiscardConfirmed,
            dismissText = stringResource(R.string.meal_photo_discard_dismiss),
        )
    }
    if (!uiState.recognized && uiState.foods.isEmpty()) {
        GMealPage(stringResource(R.string.meal_photo_confirm_title), modifier, actions.onBack) {
            if (preview != null) ConfirmPhoto(preview)
            GCharacter("f-q", Modifier.size(96.dp), contentDescription = null)
            GText(stringResource(R.string.meal_g_not_recognized_title), style = GTheme.typography.title)
            GText(stringResource(R.string.meal_g_not_recognized_hint), color = GTheme.colors.muted)
            GButton(stringResource(R.string.meal_g_find_by_name), actions.onSearchFoods, Modifier.fillMaxWidth())
            GButton(stringResource(R.string.meal_g_choose_another), onRetake, Modifier.fillMaxWidth(), tone = GButtonTone.Neutral)
            GDirectFoodCard(uiState.directNameInput, actions.onDirectNameChanged, actions.onDirectFoodAdded)
        }
        return
    }
    Column(modifier = modifier.fillMaxSize().background(GTheme.colors.background).imePadding()) {
        GAppBar(title = stringResource(R.string.meal_photo_confirm_title), onBack = actions.onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(spacing.medium),
        ) {
            if (preview != null) item { ConfirmPhoto(preview) }
            if (!uiState.recognized) {
                item {
                    GMealNotice(
                        text = stringResource(R.string.meal_photo_not_recognized),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                Text(stringResource(R.string.meal_photo_confirm_foods), style = GTheme.typography.title, fontWeight = FontWeight.Bold)
            }
            items(uiState.foods, key = { it.key }) { food ->
                GCard(modifier = Modifier.fillMaxWidth()) {
                    GMealFoodRow(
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
                    GCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.meal_photo_confirm_empty),
                            color = if (uiState.showErrors) GTheme.colors.danger else GTheme.colors.muted,
                        )
                    }
                }
            }
            item {
                GMealButton(
                    text = stringResource(R.string.meal_photo_confirm_search),
                    onClick = actions.onSearchFoods,
                    enabled = enabled,
                    tone = GButtonTone.Neutral,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                GCard(Modifier.fillMaxWidth()) {
                    GText(stringResource(R.string.meal_g_meal_total, total.kcal.gKcal()), style = GTheme.typography.number)
                    GText(
                        stringResource(
                            R.string.meal_g_nutrition,
                            total.carbohydrateG.gGrams(),
                            total.proteinG.gGrams(),
                            total.fatG.gGrams(),
                        ),
                    )
                }
            }
            item {
                GDirectFoodCard(
                    name = uiState.directNameInput,
                    onNameChanged = actions.onDirectNameChanged,
                    onAdd = actions.onDirectFoodAdded,
                    enabled = enabled,
                )
            }
            item {
                GMealInfoCard(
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
            GMealNotice(
                text = stringResource(error.textRes()),
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        GMealBottomBar {
            GMealButton(
                text = stringResource(R.string.meal_photo_confirm_save),
                onClick = actions.onSave,
                enabled = enabled,
                loading = uiState.isSaving,
                modifier = Modifier.weight(1f),
            )
        }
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
                .clip(RoundedCornerShape(GTheme.radius.card)),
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
