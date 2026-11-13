package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nyamnyam.designsystem.g.GErrorState
import com.nyamnyam.designsystem.g.GTheme

/**
 * 촬영·인식 오류. HTML E2(일반 오류) 모양이다. 버튼은 문제의 종류에 따라 다르다.
 * - 다시 보낼 수 있는 실패: `다시 시도`(같은 사진을 다시 보낸다), `다시 찍기`
 * - 사진 자체의 문제: `다시 찍기`, `닫기`
 * - 카메라를 쓸 수 없음: `닫기`
 *
 * 앨범([MealPhotoSource.GALLERY])으로 들어왔으면 `다시 찍기` 대신 `다시 고르기`라고 쓴다. 누르면 사진 선택기를 다시 열기 때문이다.
 */
@Composable
internal fun MealPhotoErrorScreen(
    message: MealPhotoMessage,
    onRetry: () -> Unit,
    onRetake: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    source: MealPhotoSource = MealPhotoSource.CAMERA,
) {
    val retakeLabel = source.retakeLabel()
    val stateModifier = modifier.fillMaxSize().background(GTheme.colors.background)
    val description = message.description()
    when {
        message == MealPhotoMessage.CAMERA_UNAVAILABLE ->
            GErrorState(onRetry = onClose, modifier = stateModifier, message = description, retryLabel = "닫기")
        message.retryable ->
            GErrorState(
                onRetry = onRetry,
                modifier = stateModifier,
                message = description,
                secondaryLabel = retakeLabel,
                onSecondary = onRetake,
            )
        else ->
            GErrorState(
                onRetry = onRetake,
                modifier = stateModifier,
                message = description,
                retryLabel = retakeLabel,
                secondaryLabel = "닫기",
                onSecondary = onClose,
            )
    }
}

/** 같은 곳에서 사진을 다시 가져오는 버튼의 문구. 카메라면 `다시 찍기`, 앨범이면 `다시 고르기`다 */
internal fun MealPhotoSource.retakeLabel(): String =
    when (this) {
        MealPhotoSource.CAMERA -> "다시 찍기"
        MealPhotoSource.GALLERY -> "다시 고르기"
    }

private fun MealPhotoMessage.description(): String =
    when (this) {
        MealPhotoMessage.CAMERA_UNAVAILABLE -> "이 기기에서 카메라를 열 수 없어요."
        MealPhotoMessage.UNSUPPORTED_TYPE -> "JPEG, PNG, WebP 사진만 보낼 수 있어요."
        MealPhotoMessage.TOO_LARGE -> "10MB 이하의 사진만 보낼 수 있어요."
        MealPhotoMessage.UNREADABLE -> "찍은 사진을 읽지 못했어요."
        MealPhotoMessage.PHOTO_REJECTED -> "이 사진은 인식할 수 없어요."
        MealPhotoMessage.NOT_ONBOARDED -> "기본 정보를 먼저 입력해야 사진을 기록할 수 있어요."
        MealPhotoMessage.NETWORK -> "인터넷 연결을 확인하고 다시 시도해 주세요."
        MealPhotoMessage.UPLOAD_FAILED -> "잠시 뒤에 다시 시도해 주세요."
    }
