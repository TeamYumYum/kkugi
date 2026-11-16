package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import java.time.LocalDate

/** 걷어낸 PR 배지의 조건 종류. 서버 정의가 지워지기 전까지 화면이 거른다(Q-GROWTH-07 재결정) */
private const val DROPPED_PR_CONDITION_KIND = "PR_COUNT"

// 성장 탭 배지 줄과 배지 모음 화면이 같은 값을 쓴다. 그리는 코드와 떼어 두어야 값을 테스트할 수 있어서 @Composable이 아닌 함수로 둔다.
// UseCase가 아니라 표시용 계산이라 domain/ 패키지를 만들지 않는다. feature에 첫 domain 패키지가 생기면 Konsist 계층 설정을 다시 생성해야 한다.

/**
 * 배지 한 칸. 서버가 준 배지(REQ-GROWTH-08)에서 화면이 쓰는 값만 남긴 것이다.
 *
 * 받았는지와 받은 날짜는 서버가 정한다. 화면이 최고 기록으로 추정하지 않으므로, 서버가 아직 지급하지 않았는데
 * 받은 것처럼 보이거나 그 반대가 되는 일이 없다(S15P31E101-300 설계 결정 2).
 *
 * @property code 종류 식별자. 목록에서 칸을 가르는 열쇠다
 * @property name 표시명. 서버가 준 이름을 그대로 쓴다
 * @property description 설명. 서버가 준 문장을 그대로 쓴다. 획득 시트가 보여 준다(S15P31E101-301 설계 결정 7)
 * @property category 식단·운동 구분이다
 * @property conditionKind 조건 종류. 모음 분류와 다음 단계, 메달을 고르는 기준이다
 * @property earnedOn 받은 날(한국 시간). 아직 받지 못했으면 null이다
 * @property remaining 조건까지 남은 양. 받았거나 판정 대기 중이거나 스트릭 배지가 아니면 null이다
 * @property streakUnit 식단은 "일", 운동은 "주"다. 받았거나 스트릭 배지가 아니면 null이다
 * @property top 같은 묶음에서 가장 높은 조건의 배지인지
 * @property threshold 서버가 정한 조건 값. 상세 시트가 받는 방법 문장과 진행 막대를 만드는 데 쓴다. 모르면 0이다(S15P31E101-730)
 * @property awaitingJudgment 조건은 이미 채웠는데 서버가 아직 주지 않았는지. 자정 판정 전이 그렇다.
 * 이때 남은 양을 말하면 거짓이 되므로 화면이 기다리는 중이라고 알린다(S15P31E101-302 리뷰 F1)
 */
data class BadgeItem(
    val code: String,
    val name: String,
    val earnedOn: LocalDate?,
    val remaining: Int?,
    val top: Boolean,
    val description: String = "",
    val category: String = "",
    val awaitingJudgment: Boolean = false,
    val streakUnit: String? = null,
    val conditionKind: String = "",
    val threshold: Int = 0,
) {
    /** 받았는지 */
    val earned: Boolean get() = earnedOn != null
}

/**
 * [badge] 다음으로 받을 배지. 같은 묶음에서 아직 받지 못한 것 가운데 서버가 준 순서가 가장 앞선 것이다.
 * 서버가 묶음·조건 오름차순으로 주므로(설계 모델 6.1) 그 순서가 곧 다음 단계다. 남은 것이 없으면 null이다.
 */
internal fun List<BadgeItem>.nextAfter(badge: BadgeItem): BadgeItem? =
    firstOrNull { it.category == badge.category && it.conditionKind == badge.conditionKind && !it.earned }

/**
 * 서버 배지 목록을 화면이 그릴 칸으로 바꾼다. 순서는 서버가 준 순서(묶음 → 조건 값)를 그대로 둔다.
 *
 * 회원이 지금부터 채울 양을 알아야 하므로 현재 스트릭으로 센다.
 * 조건을 이미 채웠다면 남은 양을 제시하지 않는다. 서버의 지급 판정을 기다려야 하기 때문이다.
 *
 * @param dietStreakDays 지금 식단 스트릭 일수
 * @param workoutStreakWeeks 지금 운동 스트릭 주수
 */

internal fun List<GrowthBadge>.toItems(
    dietStreakDays: Int,
    workoutStreakWeeks: Int,
): List<BadgeItem> {
    // 서버에 PR 배지 정의가 아직 남아 있을 수 있다. 화면마다 거르면 한 곳을 빠뜨린다.
    // 배지를 쓰는 모든 화면이 이 함수를 거치므로 여기서 한 번만 거른다(S15P31E101-635 리뷰 2번)
    val shown = filterNot { it.conditionKind == DROPPED_PR_CONDITION_KIND }
    val topThresholdByCategory =
        shown.groupBy { it.category }.mapValues { (_, badges) -> badges.maxOf { it.threshold } }
    return shown.map { badge ->
        val current =
            when {
                badge.earnedOn != null -> null
                badge.isDietStreak -> dietStreakDays
                badge.isWorkoutStreak -> workoutStreakWeeks
                else -> null
            }
        BadgeItem(
            code = badge.code,
            name = badge.name,
            description = badge.description,
            category = badge.category,
            conditionKind = badge.conditionKind,
            threshold = badge.threshold,
            earnedOn = badge.earnedOn,
            remaining = current?.let { (badge.threshold - it).takeIf { remaining -> remaining > 0 } },
            streakUnit =
                when {
                    current == null -> null
                    badge.isDietStreak -> "일"
                    else -> "주"
                },
            top = badge.threshold == topThresholdByCategory[badge.category],
            // 지금 스트릭이 이미 조건을 넘었는데 서버가 주지 않았으면 지급 판정을 기다리는 중이다
            awaitingJudgment = current != null && current >= badge.threshold,
        )
    }
}

/** 받은 배지 수. 배지 줄 제목에 쓴다 */
internal fun earnedCount(badges: List<BadgeItem>): Int = badges.count { it.earned }
