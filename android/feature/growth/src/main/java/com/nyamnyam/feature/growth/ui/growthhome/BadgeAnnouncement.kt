package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import java.time.LocalDate

// 띄울지 말지를 그리는 코드와 떼어 두어야 값을 테스트할 수 있어서 @Composable이 아닌 함수로 둔다.
// 표시용 계산이라 domain/ 패키지를 만들지 않는다(feature AGENTS 5장).

/**
 * 이번에 띄울 뱃지와, 본 것으로 적을 종류.
 *
 * @property badge 띄울 뱃지. 띄울 것이 없으면 null이다
 * @property toRemember 기기에 본 것으로 적을 뱃지 종류. 띄우는 하나만 들어 있거나, 첫 실행이면 받은 것 전부다
 */
internal data class BadgeAnnouncement(
    val badge: BadgeItem?,
    val toRemember: Set<String>,
)

/**
 * 받은 뱃지 가운데 아직 띄우지 않은 것을 하나 고른다(REQ-GROWTH-08, S15P31E101-301 설계 결정 3~5).
 *
 * 받지 않은 뱃지는 후보가 아니다. 받았는지는 서버가 정하므로 화면이 스트릭으로 추정하지 않는다(ADR-0016).
 * 여럿이면 받은 날이 이른 것부터 하나씩 띄운다. 같은 날이면 서버가 준 순서를 그대로 둔다.
 *
 * [shown]이 null이면 이 기기에 적은 적이 없다는 뜻이다. 이때는 띄우지 않고 지금 받은 것을 모두 본 것으로 적는다.
 * 기능을 켠 날 과거 뱃지를 몰아 띄우면 알림이 아니라 소음이 되기 때문이다.
 *
 * @param badges 서버가 준 뱃지 칸 전부. 받지 못한 것도 들어 있다
 * @param shown 이미 띄워 준 뱃지 종류. 적은 적이 없으면 null, 적었지만 아직 하나도 안 띄웠으면 빈 집합이다
 */
internal fun announceOf(
    badges: List<BadgeItem>,
    shown: Set<String>?,
): BadgeAnnouncement {
    val earned = badges.filter { it.earned }
    if (shown == null) return BadgeAnnouncement(badge = null, toRemember = earned.mapTo(mutableSetOf()) { it.code })
    val next =
        earned
            .filterNot { it.code in shown }
            .minWithOrNull(compareBy(nullsLast<LocalDate>()) { it.earnedOn })
    return BadgeAnnouncement(badge = next, toRemember = setOfNotNull(next?.code))
}
