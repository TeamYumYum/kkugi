package com.nyamnyam.feature.member.ui.profile

import com.nyamnyam.feature.member.data.model.ActivityLevel

/**
 * 프로필 화면 문구. 화면 설계 my-profile을 따르고, 모든 문구는 해요체다. 목표·성별 이름과 입력 오류 안내는
 * 온보딩과 같은 규칙이라 `OnboardingTexts`를 함께 쓴다.
 */
internal object ProfileTexts {
    const val TITLE = "프로필 수정"
    const val SAVE = "저장하기"
    const val NICKNAME_DESCRIPTION = "2~12자. 다른 사람과 같은 이름도 괜찮아요"
    const val HEALTH_GOAL = "목표"
    const val GENDER = "성별"
    const val ACTIVITY_LEVEL = "하루 활동량"

    /** 활동량 칩의 짧은 이름(화면 설계 my-profile). 자세한 설명은 온보딩에서 봤다 */
    fun activityChip(level: ActivityLevel): String =
        when (level) {
            ActivityLevel.SEDENTARY -> "거의 앉아서"
            ActivityLevel.LIGHT -> "가볍게"
            ActivityLevel.MODERATE -> "보통"
            ActivityLevel.ACTIVE -> "활동적"
            ActivityLevel.VERY_ACTIVE -> "매우 활동적"
        }

    const val LOADING = "프로필을 불러오는 중이에요"
    const val LOAD_FAILED = "프로필을 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요"
    const val RETRY = "다시 시도"
    const val SAVED = "저장했어요"
    const val SAVE_FAILED = "저장하지 못했어요. 연결을 확인하고 다시 시도해 주세요"

    /** 그림 단추의 낭독 문구. 하는 일과 지금 그림을 함께 읽는다 */
    fun avatarButton(current: String): String = "프로필 그림 바꾸기, 지금 $current"

    const val AVATAR_SHEET_TITLE = "프로필 그림 고르기"
    const val AVATAR_SHEET_DESCRIPTION = "고르면 바로 바뀌어요"
    const val AVATAR_CHANGED = "그림을 바꿨어요"
    const val AVATAR_CHANGE_FAILED = "그림을 바꾸지 못했어요. 연결을 확인하고 다시 시도해 주세요"
}
