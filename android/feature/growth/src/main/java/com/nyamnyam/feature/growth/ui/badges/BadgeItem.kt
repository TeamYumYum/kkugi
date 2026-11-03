package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import java.time.LocalDate

// 성장 탭 뱃지 줄과 뱃지 모음 화면이 같은 값을 쓴다. 그리는 코드와 떼어 두어야 값을 테스트할 수 있어서 @Composable이 아닌 함수로 둔다.
// UseCase가 아니라 표시용 계산이라 domain/ 패키지를 만들지 않는다. feature에 첫 domain 패키지가 생기면 Konsist 계층 설정을 다시 생성해야 한다.

/**
 * 뱃지 한 칸. 서버가 준 뱃지(REQ-GROWTH-08)에서 화면이 쓰는 값만 남긴 것이다.
 *
 * 받았는지와 받은 날짜는 서버가 정한다. 화면이 최고 기록으로 추정하지 않으므로, 서버가 아직 지급하지 않았는데
 * 받은 것처럼 보이거나 그 반대가 되는 일이 없다(S15P31E101-300 설계 결정 2).
 *
 * @property code 종류 식별자. 목록에서 칸을 가르는 열쇠다
 * @property name 표시명. 서버가 준 이름을 그대로 쓴다
 * @property description 설명. 서버가 준 문장을 그대로 쓴다. 획득 시트가 보여 준다(S15P31E101-301 설계 결정 7)
 * @property category 묶음(식단·운동). 같은 묶음 안에서 다음 뱃지를 고를 때 쓴다
 * @property earnedOn 받은 날(한국 시간). 아직 받지 못했으면 null이다
 * @property remainingDays 아직 못 받았고 연속 일수로 받는 뱃지일 때, 지금 스트릭에서 며칠을 더 지켜야 하는지.
 * 받았거나 일수로 세지 않는 뱃지면 null이다
 * @property top 같은 묶음에서 가장 높은 조건의 뱃지인지
 * @property awaitingJudgment 조건은 이미 채웠는데 서버가 아직 주지 않았는지. 자정 판정 전이 그렇다.
 * 이때 남은 일수를 말하면 거짓이 되므로 화면이 기다리는 중이라고 알린다(S15P31E101-302 리뷰 F1)
 */
data class BadgeItem(
    val code: String,
    val name: String,
    val earnedOn: LocalDate?,
    val remainingDays: Int?,
    val top: Boolean,
    val description: String = "",
    val category: String = "",
    val awaitingJudgment: Boolean = false,
) {
    /** 받았는지 */
    val earned: Boolean get() = earnedOn != null
}

/**
 * [badge] 다음으로 받을 뱃지. 같은 묶음에서 아직 받지 못한 것 가운데 서버가 준 순서가 가장 앞선 것이다.
 * 서버가 묶음·조건 오름차순으로 주므로(설계 모델 6.1) 그 순서가 곧 다음 단계다. 남은 것이 없으면 null이다.
 */
internal fun List<BadgeItem>.nextAfter(badge: BadgeItem): BadgeItem? = firstOrNull { it.category == badge.category && !it.earned }

/**
 * 서버 뱃지 목록을 화면이 그릴 칸으로 바꾼다. 순서는 서버가 준 순서(묶음 → 조건 값)를 그대로 둔다.
 *
 * 남은 일수는 **지금 스트릭**으로 센다. 회원이 알고 싶은 것은 오늘부터 며칠을 더 지켜야 하는지이기 때문이다.
 * 서버가 이미 준 뱃지는 지금 스트릭이 짧아져도 남은 일수를 세지 않는다. 지금 스트릭이 조건을 넘었는데 아직
 * 지급되지 않았으면(자정 판정 전) 남은 일수를 0이 아닌 1로 보여 지급 전임을 숨기지 않는다.
 *
 * @param dietStreakDays 지금 식단 스트릭 일수
 */
internal fun List<GrowthBadge>.toItems(dietStreakDays: Int): List<BadgeItem> {
    val topThresholdByCategory = groupBy { it.category }.mapValues { (_, badges) -> badges.maxOf { it.threshold } }
    return map { badge ->
        BadgeItem(
            code = badge.code,
            name = badge.name,
            description = badge.description,
            category = badge.category,
            earnedOn = badge.earnedOn,
            remainingDays =
                if (badge.earnedOn == null && badge.isDietStreak) {
                    maxOf(badge.threshold - dietStreakDays, 1)
                } else {
                    null
                },
            top = badge.threshold == topThresholdByCategory[badge.category],
            // 지금 스트릭이 이미 조건을 넘었는데 서버가 주지 않았으면 지급 판정을 기다리는 중이다
            awaitingJudgment = badge.earnedOn == null && badge.isDietStreak && dietStreakDays >= badge.threshold,
        )
    }
}

/** 받은 뱃지 수. 뱃지 줄 제목에 쓴다 */
internal fun earnedCount(badges: List<BadgeItem>): Int = badges.count { it.earned }
