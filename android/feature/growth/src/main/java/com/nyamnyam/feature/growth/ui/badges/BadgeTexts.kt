package com.nyamnyam.feature.growth.ui.badges

/**
 * 뱃지 문구. 숫자에 따라 달라지는 문장을 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다(규격 결정 10).
 * 성장 탭 뱃지 줄과 뱃지 모음 화면이 같은 문구를 쓴다.
 */
internal object BadgeTexts {
    /** 뱃지 모음 화면 제목 */
    const val COLLECTION_TITLE = "뱃지 모음"

    /** 성장 탭 뱃지 줄 오른쪽 링크 */
    const val SECTION_LINK = "전체 보기"

    /** 뱃지 모음 화면 아래 안내. 최고 기록 숫자는 쓰지 않는다(Q-GROWTH-05) */
    const val COLLECTION_HINT = "식단 스트릭이 마일스톤에 이르면 뱃지를 받아요. 한 번 받은 뱃지는 스트릭이 끊겨도 사라지지 않아요."

    /** 성장 탭 뱃지 줄 제목. 받은 개수를 함께 알려 준다 */
    fun sectionTitle(earned: Int): String = if (earned > 0) "뱃지 ${earned}개 받았어요" else "뱃지"

    /** 뱃지 이름. 예: "7일 연속" */
    fun label(badge: DietBadge): String = "${badge.days}일 연속"

    /** 뱃지 상태. 받았으면 "받았어요", 아니면 며칠 남았는지 */
    fun status(badge: DietBadge): String = if (badge.earned) "받았어요" else "${badge.remainingDays}일 남았어요"

    /** 뱃지 한 칸을 한 문장으로 읽히는 설명. 예: "7일 연속 뱃지, 받았어요" */
    fun description(badge: DietBadge): String = "${label(badge)} 뱃지, ${status(badge)}"
}
