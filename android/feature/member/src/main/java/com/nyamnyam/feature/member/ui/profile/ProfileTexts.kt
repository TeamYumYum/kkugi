package com.nyamnyam.feature.member.ui.profile

import com.nyamnyam.feature.member.data.model.ActivityLevel

/**
 * 프로필 화면 문구. 화면 설계 my-profile을 따르고, 모든 문구는 해요체다. 목표·성별 이름과 입력 오류 안내는
 * 온보딩과 같은 규칙이라 `OnboardingTexts`를 함께 쓴다.
 */
internal object ProfileTexts {
    const val TITLE = "프로필 수정"

    /** 구역마다 앱바 제목이 다르다. 마이에서 누른 카드와 같은 말을 쓴다(S15P31E101-624) */
    fun title(section: ProfileSection): String =
        when (section) {
            ProfileSection.IDENTITY -> "프로필 고치기"
            ProfileSection.BODY -> "목표·신체 정보 고치기"
        }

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

    /**
     * 목표·신체 정보 구역 맨 위 안내. 이 값들이 어디에 쓰이는지와, 저장해도 목표 칼로리가 바로 바뀌지 않는다는 것을 알린다.
     * 다시 계산할지는 Coaching이 목표 칼로리 화면에서 묻는다(REQ-COACH-17, S15P31E101-624 D9)
     */
    const val BODY_PURPOSE = "하루 목표 칼로리를 정할 때 쓰는 값이에요. 바꾼 뒤에는 목표 칼로리 화면에서 다시 계산할 수 있어요"
    const val WEIGHT_HINT = "체중은 체중 기록에서 바꿀 수 있어요"

    /** 저장하지 않고 나가려 할 때의 확인(S15P31E101-624 D9) */
    const val LEAVE_TITLE = "저장하지 않고 나갈까요?"
    const val LEAVE_BODY = "바꾼 내용은 저장을 눌러야 반영돼요"
    const val LEAVE_STAY = "계속 고치기"
    const val LEAVE_DISCARD = "저장하지 않고 나가기"

    const val AVATAR_SHEET_TITLE = "프로필 그림 고르기"
    const val AVATAR_SHEET_DESCRIPTION = "고르면 바로 바뀌어요"
    const val AVATAR_CHANGED = "그림을 바꿨어요"
    const val AVATAR_CHANGE_FAILED = "그림을 바꾸지 못했어요. 연결을 확인하고 다시 시도해 주세요"
}
