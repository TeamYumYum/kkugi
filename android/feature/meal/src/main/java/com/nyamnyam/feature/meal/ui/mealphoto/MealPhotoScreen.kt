package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiAppBar
import com.nyamnyam.designsystem.component.KkugiBottomCta
import com.nyamnyam.designsystem.component.KkugiBottomCtaStyle
import com.nyamnyam.designsystem.component.KkugiButton
import com.nyamnyam.designsystem.component.KkugiButtonSize
import com.nyamnyam.designsystem.component.KkugiButtonVariant
import com.nyamnyam.designsystem.component.KkugiCallout
import com.nyamnyam.designsystem.component.KkugiCalloutTone
import com.nyamnyam.designsystem.component.KkugiCard
import com.nyamnyam.designsystem.component.KkugiCardStyle
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.data.RecognizedFood
import java.math.BigDecimal

data class MealPhotoActions(
    val onBack: () -> Unit = {},
    val onTakePhoto: () -> Unit = {},
    val onPickPhoto: () -> Unit = {},
    val onSend: () -> Unit = {},
)

/**
 * 사진을 찍거나 골라 미리 보고 서버에 보내는 화면(S15P31E101-252). 인식 결과는 보여 주기만 하며 식사 저장으로 표시하지 않는다.
 * 후보 확인·수정과 사진 식사 저장은 다음 작업이 이 화면 뒤에 잇는다.
 */
@Composable
fun MealPhotoScreen(
    uiState: MealPhotoUiState,
    actions: MealPhotoActions,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    val hasPhoto = uiState.status == MealPhotoStatus.READY || uiState.status == MealPhotoStatus.UPLOADING
    Column(modifier = modifier.fillMaxSize()) {
        KkugiAppBar(title = stringResource(R.string.meal_photo_title), onBack = actions.onBack)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(spacing.x4),
        ) {
            val preview = uiState.preview
            if (preview != null) {
                PhotoPreview(preview)
            } else {
                KkugiCard(modifier = Modifier.fillMaxWidth(), style = KkugiCardStyle.Weak) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.x2)) {
                        Text(
                            stringResource(R.string.meal_photo_empty_title),
                            style = KkugiTheme.typography.t5,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(stringResource(R.string.meal_photo_empty_hint), color = KkugiTheme.colors.fgNeutralMuted)
                    }
                }
            }
            when (uiState.status) {
                MealPhotoStatus.READING -> Text(stringResource(R.string.meal_photo_reading), color = KkugiTheme.colors.fgNeutralMuted)
                MealPhotoStatus.UPLOADING -> Text(stringResource(R.string.meal_photo_uploading), color = KkugiTheme.colors.fgNeutralMuted)
                MealPhotoStatus.RECOGNIZED -> RecognizedFoods(uiState.foods)
                MealPhotoStatus.NOT_RECOGNIZED ->
                    KkugiCallout(
                        text = stringResource(R.string.meal_photo_not_recognized),
                        tone = KkugiCalloutTone.Warning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                MealPhotoStatus.EMPTY, MealPhotoStatus.READY -> Unit
            }
            uiState.message?.let { message ->
                KkugiCallout(text = stringResource(message.textRes()), tone = KkugiCalloutTone.Warning, modifier = Modifier.fillMaxWidth())
            }
            if (hasPhoto) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.x2)) {
                    KkugiButton(
                        text = stringResource(R.string.meal_photo_retake),
                        onClick = actions.onTakePhoto,
                        size = KkugiButtonSize.Medium,
                        variant = KkugiButtonVariant.NeutralWeak,
                        enabled = uiState.canChoosePhoto,
                    )
                    KkugiButton(
                        text = stringResource(R.string.meal_photo_repick),
                        onClick = actions.onPickPhoto,
                        size = KkugiButtonSize.Medium,
                        variant = KkugiButtonVariant.NeutralWeak,
                        enabled = uiState.canChoosePhoto,
                    )
                }
            }
        }
        KkugiBottomCta(style = KkugiBottomCtaStyle.Line) {
            if (hasPhoto) {
                KkugiButton(
                    text = stringResource(if (uiState.message?.retryable == true) R.string.meal_photo_resend else R.string.meal_photo_send),
                    onClick = actions.onSend,
                    loading = uiState.status == MealPhotoStatus.UPLOADING,
                    modifier = Modifier.weight(1f),
                )
            } else {
                KkugiButton(
                    text = stringResource(R.string.meal_photo_pick),
                    onClick = actions.onPickPhoto,
                    variant = KkugiButtonVariant.NeutralWeak,
                    enabled = uiState.canChoosePhoto,
                    modifier = Modifier.weight(1f),
                )
                KkugiButton(
                    text = stringResource(R.string.meal_photo_take),
                    onClick = actions.onTakePhoto,
                    enabled = uiState.canChoosePhoto,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PhotoPreview(preview: Bitmap) {
    val image = remember(preview) { preview.asImageBitmap() }
    Image(
        bitmap = image,
        contentDescription = stringResource(R.string.meal_photo_preview_description),
        contentScale = ContentScale.Fit,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .clip(RoundedCornerShape(KkugiTheme.radius.r4)),
    )
}

@Composable
private fun RecognizedFoods(foods: List<RecognizedFood>) {
    val spacing = KkugiTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.x3)) {
        Text(
            stringResource(R.string.meal_photo_recognized_title, foods.size),
            style = KkugiTheme.typography.t7,
            fontWeight = FontWeight.Bold,
        )
        foods.forEach { food ->
            KkugiCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.x1)) {
                    Text(food.name, style = KkugiTheme.typography.t5, fontWeight = FontWeight.Bold)
                    if (food.listed) {
                        Text(
                            stringResource(R.string.meal_photo_food_amount, food.grams, food.kcal.toPlainString()),
                            color = KkugiTheme.colors.fgNeutralMuted,
                        )
                        Text(
                            stringResource(
                                R.string.meal_photo_food_macros,
                                food.carbohydrateG.toPlainString(),
                                food.proteinG.toPlainString(),
                                food.fatG.toPlainString(),
                            ),
                            color = KkugiTheme.colors.fgNeutralMuted,
                        )
                    } else {
                        Text(stringResource(R.string.meal_photo_food_unlisted), color = KkugiTheme.colors.fgNeutralMuted)
                    }
                }
            }
        }
        KkugiCallout(
            text = stringResource(R.string.meal_photo_not_saved),
            tone = KkugiCalloutTone.Informative,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun MealPhotoMessage.textRes(): Int =
    when (this) {
        MealPhotoMessage.CAMERA_UNAVAILABLE -> R.string.meal_photo_camera_unavailable
        MealPhotoMessage.UNSUPPORTED_TYPE -> R.string.meal_photo_unsupported_type
        MealPhotoMessage.TOO_LARGE -> R.string.meal_photo_too_large
        MealPhotoMessage.UNREADABLE -> R.string.meal_photo_unreadable
        MealPhotoMessage.PHOTO_REJECTED -> R.string.meal_photo_rejected
        MealPhotoMessage.NOT_ONBOARDED -> R.string.meal_photo_not_onboarded
        MealPhotoMessage.NETWORK -> R.string.meal_photo_network
        MealPhotoMessage.UPLOAD_FAILED -> R.string.meal_photo_upload_failed
    }

@Preview(showBackground = true)
@Composable
private fun MealPhotoScreenPreview() {
    KkugiTheme {
        MealPhotoScreen(
            uiState =
                MealPhotoUiState(
                    status = MealPhotoStatus.RECOGNIZED,
                    foods =
                        listOf(
                            RecognizedFood(1, "쌀밥", true, 210, BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")),
                            RecognizedFood(2, "집 반찬", false, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        ),
                ),
            actions = MealPhotoActions(),
        )
    }
}
