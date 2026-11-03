package com.nyamnyam.feature.meal.ui.mealdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import com.nyamnyam.feature.meal.ui.GMealLoading
import com.nyamnyam.feature.meal.ui.GMealNotice
import com.nyamnyam.feature.meal.ui.GMealPage
import com.nyamnyam.feature.meal.ui.gGrams
import com.nyamnyam.feature.meal.ui.gKcal
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import java.time.format.DateTimeFormatter

/** M8. 사진과 회원 기록, 모델의 원본 인식을 구별한다. */
@Composable
fun GMealDetailScreen(
    uiState: MealDetailUiState,
    actions: MealDetailActions,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    GMealPage(stringResource(R.string.meal_detail_title), modifier, actions.onBack, snackbarHostState) {
        val detail = uiState.detail
        when {
            detail != null -> {
                when (val photo = uiState.photo) {
                    is MealPhotoState.Loaded ->
                        GMealPhotoImage(
                            photo.bytes,
                            stringResource(R.string.meal_detail_photo_description),
                            Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        )
                    MealPhotoState.Loading -> GMealLoading(stringResource(R.string.meal_detail_photo_loading))
                    MealPhotoState.Failed -> {
                        GMealNotice(stringResource(R.string.meal_detail_photo_failed))
                        GButton(stringResource(R.string.meal_detail_retry), actions.onRetryPhoto)
                    }
                    MealPhotoState.Preparing -> GMealNotice(stringResource(R.string.meal_detail_photo_preparing))
                    MealPhotoState.None -> if (detail.photo == null) GMealNotice(stringResource(R.string.meal_detail_no_photo))
                }
                val type = MealType.entries.firstOrNull { it.name == detail.mealType }?.label ?: detail.mealType
                GText("$type · ${detail.eatenAt.format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))}", color = GTheme.colors.muted)
                GText(detail.items.joinToString(", ") { it.name }, style = GTheme.typography.title)
                GCard(Modifier.fillMaxWidth()) { GNutrition(detail.total) }
                GCard(Modifier.fillMaxWidth()) {
                    detail.items.forEach { food ->
                        Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.tiny)) {
                            GText(food.name, style = GTheme.typography.button)
                            food.grams?.let { GText("${it}g", color = GTheme.colors.muted) }
                            food.nutrition?.let { GNutrition(it) }
                                ?: GText(stringResource(R.string.meal_detail_no_nutrition), color = GTheme.colors.muted)
                        }
                    }
                }
                detail.photo?.let { photo ->
                    if (photo.status == RecognitionStatus.FAILED) {
                        GMealNotice(stringResource(R.string.meal_detail_recognition_failed))
                    } else {
                        GText(
                            stringResource(
                                if (photo.corrected ==
                                    true
                                ) {
                                    R.string.meal_detail_recognition_corrected
                                } else {
                                    R.string.meal_detail_recognition_kept
                                },
                            ),
                            color = GTheme.colors.primaryInk,
                        )
                    }
                    if (photo.candidates.isNotEmpty()) {
                        GCard(Modifier.fillMaxWidth()) {
                            GText(stringResource(R.string.meal_detail_recognition_header), style = GTheme.typography.section)
                            photo.candidates.forEach { candidate ->
                                GText(candidate.name)
                                candidate.grams?.let { GText("${it}g", color = GTheme.colors.muted) }
                                candidate.nutrition?.let { GNutrition(it) }
                            }
                        }
                    }
                }
                actions.onEdit?.let {
                    GButton(
                        stringResource(R.string.meal_detail_edit),
                        it,
                        Modifier.fillMaxWidth(),
                        enabled = uiState.canChange,
                        tone = GButtonTone.Neutral,
                    )
                }
                actions.onDelete?.let {
                    GButton(
                        stringResource(R.string.meal_detail_delete),
                        it,
                        Modifier.fillMaxWidth(),
                        enabled = uiState.canChange,
                        tone = GButtonTone.Outline,
                    )
                }
                GText(stringResource(R.string.meal_g_change_today_only), color = GTheme.colors.muted)
                if (uiState.offline) GMealNotice(stringResource(R.string.meal_g_change_online_only))
            }
            uiState.gone -> {
                GMealNotice(stringResource(R.string.meal_detail_gone_body))
                GButton(stringResource(R.string.meal_detail_back_to_list), actions.onBack)
            }
            uiState.failure != null -> {
                GMealNotice(
                    stringResource(
                        if (uiState.failure ==
                            MealDetailFailure.NETWORK
                        ) {
                            R.string.meal_detail_network_failed
                        } else {
                            R.string.meal_detail_failed
                        },
                    ),
                )
                GButton(stringResource(R.string.meal_detail_retry), actions.onRetry)
            }
            else -> GMealLoading(stringResource(R.string.meal_detail_loading))
        }
    }
}

@Composable
private fun GNutrition(nutrition: Nutrition) {
    GText("${nutrition.kcal.gKcal()}kcal", style = GTheme.typography.number)
    GText(
        stringResource(R.string.meal_g_nutrition, nutrition.carbohydrateG.gGrams(), nutrition.proteinG.gGrams(), nutrition.fatG.gGrams()),
        color = GTheme.colors.muted,
    )
}
