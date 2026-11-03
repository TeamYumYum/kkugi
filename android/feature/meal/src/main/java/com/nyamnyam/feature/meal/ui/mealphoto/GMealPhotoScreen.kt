package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.g.GButton
import com.nyamnyam.designsystem.g.GButtonTone
import com.nyamnyam.designsystem.g.GCard
import com.nyamnyam.designsystem.g.GCharacter
import com.nyamnyam.designsystem.g.GIcon
import com.nyamnyam.designsystem.g.GText
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.meal.R
import com.nyamnyam.feature.meal.ui.GMealLoading
import com.nyamnyam.feature.meal.ui.GMealNotice
import com.nyamnyam.feature.meal.ui.GMealPage

/** M1·M2. 촬영 자체는 Route의 시스템 카메라가 담당한다. */
@Composable
fun GMealPhotoScreen(
    uiState: MealPhotoUiState,
    actions: MealPhotoActions,
    modifier: Modifier = Modifier,
) {
    GMealPage(stringResource(R.string.meal_photo_title), modifier, actions.onBack) {
        val preview = uiState.preview
        if (preview != null) {
            Image(
                preview.asImageBitmap(),
                stringResource(R.string.meal_photo_preview_description),
                Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(GTheme.radius.card)),
                contentScale = ContentScale.Fit,
            )
        } else {
            GCard(Modifier.fillMaxWidth(), color = GTheme.colors.cameraBackground) {
                Column(verticalArrangement = Arrangement.spacedBy(GTheme.spacing.large)) {
                    GIcon("cam", null, tint = GTheme.colors.surface)
                    GText(stringResource(R.string.meal_g_capture_hint), color = GTheme.colors.surface, style = GTheme.typography.title)
                    GText(stringResource(R.string.meal_g_system_camera), color = GTheme.colors.surface)
                }
            }
        }
        when (uiState.status) {
            MealPhotoStatus.READING -> GMealLoading(stringResource(R.string.meal_photo_reading))
            MealPhotoStatus.UPLOADING -> {
                GCharacter("camera", Modifier.size(96.dp), contentDescription = null)
                GMealLoading(stringResource(R.string.meal_g_recognizing))
            }
            else -> Unit
        }
        uiState.message?.let { GMealNotice(stringResource(it.gTextRes())) }
        if (uiState.status == MealPhotoStatus.READY || uiState.status == MealPhotoStatus.UPLOADING) {
            GButton(
                stringResource(if (uiState.message?.retryable == true) R.string.meal_photo_resend else R.string.meal_photo_send),
                actions.onSend,
                Modifier.fillMaxWidth(),
                enabled = uiState.status == MealPhotoStatus.READY,
            )
        }
        GButton(
            stringResource(R.string.meal_photo_take),
            actions.onTakePhoto,
            Modifier.fillMaxWidth(),
            enabled = uiState.canChoosePhoto,
            leadingIcon = { GIcon("cam", null, tint = GTheme.colors.surface) },
        )
        GButton(
            stringResource(R.string.meal_photo_pick),
            actions.onPickPhoto,
            Modifier.fillMaxWidth(),
            enabled = uiState.canChoosePhoto,
            tone = GButtonTone.Neutral,
        )
    }
}

private fun MealPhotoMessage.gTextRes(): Int =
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
