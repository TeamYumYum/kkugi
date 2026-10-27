package com.nyamnyam.feature.growth.ui.badges

// 식단 연속 뱃지를 정하는 계산(플랜 S15P31E101-260 설계 결정 7·9·11).
// 성장 탭 뱃지 줄과 뱃지 모음 화면이 같은 값을 쓴다. 그리는 코드와 떼어 두어야 값을 테스트할 수 있어서 @Composable이 아닌 함수로 둔다.
// UseCase가 아니라 표시용 계산이라 domain/ 패키지를 만들지 않는다. feature에 첫 domain 패키지가 생기면 Konsist 계층 설정을 다시 생성해야 한다.

/** 식단 스트릭 마일스톤(REQ-GROWTH-08). 운동 마일스톤은 Q-GROWTH-14가 정해진 뒤에 더한다 */
internal val DIET_MILESTONES = listOf(3, 7, 30, 100)

/**
 * 뱃지 한 칸.
 *
 * @property days 마일스톤 일수
 * @property earned 받았는지
 * @property remainingDays 아직 못 받았으면 지금 스트릭에서 며칠을 더 지켜야 하는지. 받았으면 0이다
 */
data class DietBadge(
    val days: Int,
    val earned: Boolean,
    val remainingDays: Int,
)

/**
 * 받은 뱃지와 잠긴 뱃지를 정한다.
 *
 * 받았는지는 **최고 기록**으로 본다. 최고 기록은 줄지 않으므로(Growth 모델 문서 규칙 4) 한 번 받은 뱃지를 다시 잃지 않는다.
 * 이것이 "이미 받은 뱃지는 다시 받지 않는다"(REQ-GROWTH-08)를 서버 저장 없이 지키는 방법이다.
 *
 * 남은 일수는 **지금 스트릭**으로 센다. 회원이 알고 싶은 것은 오늘부터 며칠을 더 지켜야 하는지이기 때문이다.
 * 잠긴 뱃지는 `마일스톤 > 최고 기록 >= 지금 스트릭`이라 남은 일수가 언제나 1 이상이다.
 *
 * @param days 지금 식단 스트릭 일수
 * @param longestDays 식단 최고 기록 일수
 */
internal fun dietBadges(
    days: Int,
    longestDays: Int,
): List<DietBadge> =
    DIET_MILESTONES.map { milestone ->
        val earned = longestDays >= milestone
        DietBadge(days = milestone, earned = earned, remainingDays = if (earned) 0 else milestone - days)
    }

/** 받은 뱃지 수. 뱃지 줄 제목에 쓴다 */
internal fun earnedCount(badges: List<DietBadge>): Int = badges.count { it.earned }
