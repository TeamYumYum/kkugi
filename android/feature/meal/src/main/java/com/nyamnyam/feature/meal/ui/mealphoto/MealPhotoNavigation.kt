package com.nyamnyam.feature.meal.ui.mealphoto

/** 사진 촬영·선택·업로드 화면 경로(S15P31E101-252). 홈 촬영 버튼이 이 경로를 연다(S15P31E101-209). */
object MealPhotoNavigation {
    const val ROUTE = "meal-photo"

    /** 식단 탭 기록 메뉴의 "앨범에서 고르기". 카메라 대신 시스템 사진 선택기를 연다(REQ-MEAL-01) */
    const val GALLERY_ROUTE = "meal-photo-gallery"
}

/** 인식할 사진을 어디서 가져오는가 */
enum class MealPhotoSource {
    /** 시스템 카메라로 찍는다 */
    CAMERA,

    /** 시스템 사진 선택기에서 고른다. 권한이 필요 없다 */
    GALLERY,
}
