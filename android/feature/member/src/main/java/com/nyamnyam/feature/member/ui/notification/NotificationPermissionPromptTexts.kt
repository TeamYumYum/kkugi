package com.nyamnyam.feature.member.ui.notification

/** 알림 권한 안내 문구(Q-MEMBER-16). 시스템 권한 창보다 먼저 알림이 왜 필요한지 알린다. 확정 문구는 Member 관리자가 MR에서 확인한다 */
internal object NotificationPermissionPromptTexts {
    const val TITLE = "알림을 받아 볼까요?"
    const val DESCRIPTION =
        "식사 기록, 운동, 스트릭을 잊지 않게 꾸기가 알려 드려요. 알림을 받지 않아도 앱은 그대로 쓸 수 있고, 나중에 휴대폰 설정에서 바꿀 수 있어요."
    const val ALLOW = "알림 받기"
    const val LATER = "나중에"
}
