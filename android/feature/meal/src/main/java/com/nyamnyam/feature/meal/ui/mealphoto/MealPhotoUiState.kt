package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import com.nyamnyam.feature.meal.data.MealPhotoRecognition

enum class MealPhotoStatus {
    /** 고른 사진이 없다 */
    EMPTY,

    /** 고른 사진을 읽고 확인하는 중 */
    READING,

    /** 미리보기를 보여 주고 보내기를 기다린다. 보내기에 실패해도 사진이 남아 이 상태로 돌아온다 */
    READY,

    /** 서버에 보내고 인식 결과를 기다리는 중 */
    UPLOADING,

    /** 인식 결과가 왔다. 확인 화면에서 고쳐 저장한다(S15P31E101-262) */
    RECOGNIZED,

    /** 서버가 사진을 받았지만 음식을 알아보지 못했다(201 + FAILED). 같은 인식 ID로 검색·직접 입력해 저장한다 */
    NOT_RECOGNIZED,
}

/** 화면에 띄울 안내. 사진을 고를 때의 문제와 보내기의 실패를 나눈다. */
enum class MealPhotoMessage(
    val retryable: Boolean = false,
) {
    CAMERA_UNAVAILABLE,
    UNSUPPORTED_TYPE,
    TOO_LARGE,
    UNREADABLE,

    /** 서버가 형식·내용을 받아들이지 않았다(400·415). 다른 사진을 골라야 한다 */
    PHOTO_REJECTED,
    NOT_ONBOARDED,
    NETWORK(retryable = true),
    UPLOAD_FAILED(retryable = true),
}

/** @property recognition 서버 인식 응답. [MealPhotoStatus.RECOGNIZED]·[MealPhotoStatus.NOT_RECOGNIZED]에서만 있다 */
data class MealPhotoUiState(
    val status: MealPhotoStatus = MealPhotoStatus.EMPTY,
    val preview: Bitmap? = null,
    val recognition: MealPhotoRecognition? = null,
    val message: MealPhotoMessage? = null,
) {
    /** 사진을 새로 찍거나 고를 수 있는지. 읽거나 보내는 동안에는 막는다 */
    val canChoosePhoto: Boolean get() = status != MealPhotoStatus.READING && status != MealPhotoStatus.UPLOADING
}
