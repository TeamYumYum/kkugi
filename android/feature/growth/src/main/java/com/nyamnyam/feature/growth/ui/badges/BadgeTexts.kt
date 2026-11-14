package com.nyamnyam.feature.growth.ui.badges

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 뱃지 문구. 숫자에 따라 달라지는 문장을 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다(규격 결정 10).
 * 성장 탭 뱃지 줄과 뱃지 모음 화면이 같은 문구를 쓴다.
 */
internal object BadgeTexts {
    /** 뱃지 모음 화면 제목 */
    const val COLLECTION_TITLE = "뱃지 모음"

    /** 성장 탭 뱃지 줄 오른쪽 링크 */
    const val SECTION_LINK = "전체 보기"

    /** 성장 탭에서 받은 뱃지가 아직 없을 때. 전체 보기로 받을 수 있는 뱃지를 본다(S15P31E101-675) */
    const val HOME_NONE_EARNED = "아직 받은 뱃지가 없어요. 전체 보기에서 받을 수 있는 뱃지를 볼 수 있어요."

    /** 뱃지 모음 화면 아래 안내. 최고 기록 숫자는 쓰지 않는다(Q-GROWTH-05) */
    const val COLLECTION_HINT =
        "첫 식사나 첫 운동을 기록하면 뱃지를 받아요. 식단이나 운동 스트릭이 마일스톤에 이르면 뱃지를 받아요. " +
            "누적 운동 볼륨이나 단백질이 정한 단계에 이르면 뱃지를 받아요. " +
            "한 번 받은 뱃지는 스트릭이 끊겨도 사라지지 않아요."

    /** 서버가 뱃지를 하나도 주지 않았을 때 뱃지 모음에 띄우는 안내 */
    const val COLLECTION_EMPTY = "아직 받을 수 있는 뱃지가 없어요."

    private val EARNED_ON = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

    /** 성장 탭 뱃지 줄 제목. 받은 개수를 함께 알려 준다 */
    fun sectionTitle(earned: Int): String = if (earned > 0) "뱃지 ${earned}개 받았어요" else "뱃지"

    /** 성장 탭 첫 화면의 뱃지 줄 제목. 뱃지 모음의 [sectionTitle]보다 짧게 개수만 쓴다. 받은 것이 없으면 "뱃지"다 */
    fun homeSectionTitle(earned: Int): String = if (earned > 0) "뱃지 ${earned}개" else "뱃지"

    /** 마이 화면 뱃지 선반 제목(S15P31E101-624). 받은 것이 없으면 화면 이름을 그대로 쓴다 */
    fun shelfTitle(earned: Int): String = if (earned > 0) "뱃지 ${earned}개 받았어요" else COLLECTION_TITLE

    /** 선반 제목 옆의 받은 수와 전체 수. 예: `1/10` */
    fun shelfCount(
        earned: Int,
        total: Int,
    ): String = "$earned/$total"

    /** 선반에 다 놓지 못한 뱃지 수. 예: `+6` */
    fun shelfMore(count: Int): String = "+$count"

    /** 남은 수를 화면 읽기가 읽는 말. 더하기 기호를 읽지 않게 풀어 쓴다 */
    fun shelfMoreSpoken(count: Int): String = "그 밖에 ${count}개"

    /** 선반의 메달 줄을 화면 읽기가 읽는 말. 메달을 하나씩 읽지 않는다 */
    fun shelfSpoken(total: Int): String = "모을 수 있는 뱃지 ${total}개"

    /** 뱃지 이름. 서버가 준 표시명을 그대로 쓴다. 예: "식단 7일" */
    fun label(badge: BadgeItem): String = badge.name

    /**
     * 조건마다 쌓는 단위가 다르므로 남은 양과 단위를 함께 쓴다.
     * 조건을 이미 채웠다면 남은 양을 안내하면 틀리므로 지급 판정을 기다린다고 알린다.
     * 남은 양을 알 수 없으면 "아직이에요"라고 한다. 누적 현재량은 서버가 아직 제공하지 않는다.
     */
    fun status(badge: BadgeItem): String {
        val unit =
            when (badge.conditionKind) {
                "VOLUME_KG" -> "kg"
                "PROTEIN_G" -> "g"
                else -> badge.streakUnit
            }
        return when {
            badge.earned -> "받았어요"
            badge.awaitingJudgment -> AWAITING_JUDGMENT
            badge.remaining != null && unit != null -> "${String.format(Locale.KOREA, "%,d", badge.remaining)}$unit 남았어요"
            else -> "아직이에요"
        }
    }

    /** 조건을 채웠지만 서버가 아직 주지 않았을 때(S15P31E101-302 리뷰 F1) */
    const val AWAITING_JUDGMENT = "지급 판정을 기다리고 있어요"

    /** 뱃지 모음에서 쓰는 상태. 받았으면 받은 날짜를 함께 알려 준다. 예: "10월 21일에 받았어요" */
    fun statusWithDate(badge: BadgeItem): String = badge.earnedOn?.let { "${it.format(EARNED_ON)}에 받았어요" } ?: status(badge)

    /** 뱃지 한 칸을 한 문장으로 읽히는 설명. 예: "식단 7일 뱃지, 10월 21일에 받았어요" */
    fun description(
        badge: BadgeItem,
        withDate: Boolean = false,
    ): String = "${label(badge)} 뱃지, ${if (withDate) statusWithDate(badge) else status(badge)}"

    /** 뱃지 모음 화면에서 쓰는 날짜 표기. 예: "10월 21일" */
    fun earnedOn(date: LocalDate): String = date.format(EARNED_ON)

    /** 획득 시트 제목. 예: "식단 7일 뱃지를 받았어요" */
    fun earnedTitle(badge: BadgeItem): String = "${label(badge)} 뱃지를 받았어요"

    /**
     * 획득 시트 설명. 서버가 준 설명을 그대로 쓰고, 같은 묶음에 다음 뱃지가 남아 있으면 한 줄을 덧붙인다
     * (S15P31E101-301 설계 결정 7·8). 서버가 설명을 주지 않으면 다음 뱃지 안내만 남는다.
     */
    fun earnedDescription(
        badge: BadgeItem,
        next: BadgeItem?,
    ): String =
        listOfNotNull(
            badge.description.takeIf { it.isNotBlank() },
            next?.let { "다음은 ${label(it)} 뱃지예요." },
        ).joinToString("\n")

    /** 획득 시트 맨 위의 작은 라벨. 시안 G의 G1 화면이 제목 위에 둔다 */
    const val SHEET_NEW = "새 뱃지"

    /** 획득 시트의 닫기 버튼 */
    const val SHEET_CONFIRM = "확인"

    /** 획득 시트에서 뱃지 모음으로 가는 버튼 */
    const val SHEET_COLLECTION = "뱃지 모음 보기"
}
