package com.nyamnyam.feature.meal.ui.mealphoto

import android.graphics.Bitmap
import com.nyamnyam.feature.meal.data.MealPhotoRecognition

enum class MealPhotoStatus {
    /** 찍은 사진이 없다. 카메라를 열거나 카메라가 돌아오기를 기다린다 */
    EMPTY,

    /** 찍은 사진을 읽고 확인하는 중 */
    READING,

    /** 사진을 들고 있지만 보내지 못했다. 같은 사진으로 다시 보낼 수 있다 */
    READY,

    /** 서버에 보내고 인식 결과를 기다리는 중 */
    UPLOADING,

    /** 인식 결과가 왔다. 확인 화면에서 고쳐 저장한다(S15P31E101-262) */
    RECOGNIZED,

    /** 서버가 사진을 받았지만 음식을 알아보지 못했다(201 + FAILED). 같은 인식 ID로 검색해 저장한다 */
    NOT_RECOGNIZED,
}

/** 오류 화면에 띄울 문제. 사진 자체의 문제와 보내기의 실패를 나눈다. */
enum class MealPhotoMessage(
    val retryable: Boolean = false,
) {
    CAMERA_UNAVAILABLE,
    UNSUPPORTED_TYPE,
    TOO_LARGE,
    UNREADABLE,

    /** 서버가 형식·내용을 받아들이지 않았다(400·415). 다시 찍어야 한다 */
    PHOTO_REJECTED,

    /** 온보딩 전이다. 사진을 남겨 두어 같은 사진으로 다시 보낼 수 있다 */
    NOT_ONBOARDED(retryable = true),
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
    /** 사진을 새로 찍을 수 있는지. 읽거나 보내는 동안에는 막는다 */
    val canChoosePhoto: Boolean get() = status != MealPhotoStatus.READING && status != MealPhotoStatus.UPLOADING

    /** 보일 것이 없어 카메라를 열어야 하는 상태. 처음 들어왔거나 다시 찍기를 눌렀다 */
    val needsCamera: Boolean get() = status == MealPhotoStatus.EMPTY && message == null && recognition == null
}
