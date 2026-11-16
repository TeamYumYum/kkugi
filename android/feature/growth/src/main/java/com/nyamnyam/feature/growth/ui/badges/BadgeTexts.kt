package com.nyamnyam.feature.growth.ui.badges

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 배지 문구. 숫자에 따라 달라지는 문장을 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다(규격 결정 10).
 * 성장 탭 배지 줄과 배지 모음 화면이 같은 문구를 쓴다.
 */
internal object BadgeTexts {
    /** 배지 모음 화면 제목 */
    const val COLLECTION_TITLE = "배지 모음"

    /** 성장 탭 배지 줄 오른쪽 링크 */
    const val SECTION_LINK = "전체 보기"

    /** 성장 탭에서 받은 배지가 아직 없을 때. 전체 보기로 받을 수 있는 배지를 본다(S15P31E101-675) */
    const val HOME_NONE_EARNED = "아직 받은 배지가 없어요. 전체 보기에서 받을 수 있는 배지를 볼 수 있어요."

    /** 배지 모음 화면 아래 안내. 최고 기록 숫자는 쓰지 않는다(Q-GROWTH-05) */
    const val COLLECTION_HINT =
        "첫 식사나 첫 운동을 기록하면 배지를 받아요. 식단이나 운동 스트릭이 마일스톤에 이르면 배지를 받아요. " +
            "누적 운동 볼륨이나 단백질이 정한 단계에 이르면 배지를 받아요. " +
            "한 번 받은 배지는 스트릭이 끊겨도 사라지지 않아요."

    /** 서버가 배지를 하나도 주지 않았을 때 배지 모음에 띄우는 안내 */
    const val COLLECTION_EMPTY = "아직 받을 수 있는 배지가 없어요."

    private val EARNED_ON = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

    /** 성장 탭 배지 줄 제목. 받은 개수를 함께 알려 준다 */
    fun sectionTitle(earned: Int): String = if (earned > 0) "배지 ${earned}개 받았어요" else "배지"

    /** 성장 탭 첫 화면의 배지 줄 제목. 배지 모음의 [sectionTitle]보다 짧게 개수만 쓴다. 받은 것이 없으면 "배지"다 */
    fun homeSectionTitle(earned: Int): String = if (earned > 0) "배지 ${earned}개" else "배지"

    /** 마이 화면 배지 선반 제목(S15P31E101-624). 받은 것이 없으면 화면 이름을 그대로 쓴다 */
    fun shelfTitle(earned: Int): String = if (earned > 0) "배지 ${earned}개 받았어요" else COLLECTION_TITLE

    /** 선반 제목 옆의 받은 수와 전체 수. 예: `1/10` */
    fun shelfCount(
        earned: Int,
        total: Int,
    ): String = "$earned/$total"

    /** 선반에 다 놓지 못한 배지 수. 예: `+6` */
    fun shelfMore(count: Int): String = "+$count"

    /** 남은 수를 화면 읽기가 읽는 말. 더하기 기호를 읽지 않게 풀어 쓴다 */
    fun shelfMoreSpoken(count: Int): String = "그 밖에 ${count}개"

    /** 선반의 메달 줄을 화면 읽기가 읽는 말. 메달을 하나씩 읽지 않는다 */
    fun shelfSpoken(total: Int): String = "모을 수 있는 배지 ${total}개"

    /** 배지 이름. 서버가 준 표시명을 그대로 쓴다. 예: "식단 7일" */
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

    /** 배지 모음에서 쓰는 상태. 받았으면 받은 날짜를 함께 알려 준다. 예: "10월 21일에 받았어요" */
    fun statusWithDate(badge: BadgeItem): String = badge.earnedOn?.let { "${it.format(EARNED_ON)}에 받았어요" } ?: status(badge)

    /** 배지 한 칸을 한 문장으로 읽히는 설명. 예: "식단 7일 배지, 10월 21일에 받았어요" */
    fun description(
        badge: BadgeItem,
        withDate: Boolean = false,
    ): String = "${label(badge)} 배지, ${if (withDate) statusWithDate(badge) else status(badge)}"

    /** 배지 모음 화면에서 쓰는 날짜 표기. 예: "10월 21일" */
    fun earnedOn(date: LocalDate): String = date.format(EARNED_ON)

    /** 획득 시트 제목. 예: "식단 7일 배지를 받았어요" */
    fun earnedTitle(badge: BadgeItem): String = "${label(badge)} 배지를 받았어요"

    /**
     * 획득 시트 설명. 서버가 준 설명을 그대로 쓰고, 같은 묶음에 다음 배지가 남아 있으면 한 줄을 덧붙인다
     * (S15P31E101-301 설계 결정 7·8). 서버가 설명을 주지 않으면 다음 배지 안내만 남는다.
     */
    fun earnedDescription(
        badge: BadgeItem,
        next: BadgeItem?,
    ): String =
        listOfNotNull(
            badge.description.takeIf { it.isNotBlank() },
            next?.let { "다음은 ${label(it)} 배지예요." },
        ).joinToString("\n")

    /** 획득 시트 맨 위의 작은 라벨. 시안 G의 G1 화면이 제목 위에 둔다 */
    const val SHEET_NEW = "새 배지"

    /** 획득 시트의 닫기 버튼 */
    const val SHEET_CONFIRM = "확인"

    /** 획득 시트에서 배지 모음으로 가는 버튼 */
    const val SHEET_COLLECTION = "배지 모음 보기"

    /** 배지 칸을 눌렀을 때 화면 읽기가 알리는 동작(S15P31E101-730) */
    const val CELL_OPEN = "자세히 보기"

    /** 칸에서 지급 판정을 기다릴 때. 긴 [AWAITING_JUDGMENT]는 상세 시트가 보여 준다 */
    const val CELL_AWAITING = "곧 받아요"

    /**
     * 배지 칸의 둘째 줄. 네 칸 격자에서 한 줄에 들어가는 말만 쓴다(S15P31E101-730).
     * 받았으면 날짜, 판정 대기면 짧은 말, 그 밖에는 [status]다. [status]의 남은 양은 "100일 남았어요"가 가장 길다.
     */
    fun cellStatus(badge: BadgeItem): String =
        when {
            badge.earnedOn != null -> earnedOn(badge.earnedOn)
            badge.awaitingJudgment -> CELL_AWAITING
            else -> status(badge)
        }

    /** 상세 시트에서 아직 받지 못했고 남은 양도 모를 때 */
    const val DETAIL_NOT_YET = "아직 받지 못했어요"

    /** 묶음 이름. 배지 모음 묶음 제목과 상세 시트 칩이 같은 말을 쓴다 */
    fun sectionName(conditionKind: String): String =
        when (conditionKind) {
            "STREAK_DAYS" -> "식단 스트릭"
            "STREAK_WEEKS" -> "운동 스트릭"
            "FIRST_RECORD" -> "첫 기록"
            "VOLUME_KG" -> "운동 볼륨"
            "PROTEIN_G" -> "단백질"
            else -> "기록 배지"
        }

    /**
     * 상세 시트의 조건 문장. 받았으면 서버 설명을 그대로 쓴다.
     * 서버 설명은 "달성했어요"처럼 받은 뒤 말투라, 못 받았으면 조건 종류와 기준값으로 "…하면 받아요"를 만든다.
     * 조건 종류나 기준값을 모르면 서버 설명으로 떨어진다.
     */
    fun condition(badge: BadgeItem): String = if (badge.earned) badge.description else howToEarn(badge)

    /** 못 받은 배지를 받는 방법. 예: "주간 운동 목표를 26주 연속 달성하면 받아요" */
    fun howToEarn(badge: BadgeItem): String {
        val n = number(badge.threshold)
        return when {
            badge.conditionKind == "FIRST_RECORD" && badge.category == "DIET" -> "첫 식사를 기록하면 받아요"
            badge.conditionKind == "FIRST_RECORD" && badge.category == "WORKOUT" -> "첫 운동을 완료하고 기록하면 받아요"
            badge.threshold <= 0 -> badge.description
            badge.conditionKind == "STREAK_DAYS" -> "식단 목표를 ${n}일 연속 달성하면 받아요"
            badge.conditionKind == "STREAK_WEEKS" -> "주간 운동 목표를 ${n}주 연속 달성하면 받아요"
            badge.conditionKind == "VOLUME_KG" -> "누적 운동 볼륨 ${n}kg을 달성하면 받아요"
            badge.conditionKind == "PROTEIN_G" -> "단백질을 누적 ${n}g 기록하면 받아요"
            else -> badge.description
        }
    }

    /** 상세 시트의 날짜·상태 줄. 받았으면 받은 날, 아니면 남은 양이나 기다리는 중이다 */
    fun detailStatus(badge: BadgeItem): String =
        when {
            badge.earned -> statusWithDate(badge)
            badge.awaitingJudgment || badge.remaining != null -> status(badge)
            else -> DETAIL_NOT_YET
        }

    /** 상세 시트의 다음 배지 줄. 예: "다음은 코끼리 한 마리 · 누적 5,000kg" */
    fun detailNext(next: BadgeItem): String = listOfNotNull("다음은 ${label(next)}", goal(next)).joinToString(" · ")

    /** 조건을 짧게 줄인 말. 기준값을 모르면 null이다 */
    private fun goal(badge: BadgeItem): String? {
        if (badge.threshold <= 0) return null
        val n = number(badge.threshold)
        return when (badge.conditionKind) {
            "STREAK_DAYS" -> "${n}일 연속"
            "STREAK_WEEKS" -> "${n}주 연속"
            "VOLUME_KG" -> "누적 ${n}kg"
            "PROTEIN_G" -> "누적 ${n}g"
            else -> null
        }
    }

    private fun number(value: Int): String = String.format(Locale.KOREA, "%,d", value)
}
