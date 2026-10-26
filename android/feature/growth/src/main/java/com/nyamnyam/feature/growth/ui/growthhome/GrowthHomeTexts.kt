package com.nyamnyam.feature.growth.ui.growthhome

import java.time.DayOfWeek

/**
 * 성장 탭 문구. 숫자에 따라 달라지는 문장을 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다(결정 10).
 *
 * 식단 캡션은 "기록하면"이 아니라 "목표를 지키면"으로 쓴다. 식단 스트릭은 기록 횟수가 아니라 하루 목표 달성으로 쌓이기
 * 때문이다(REQ-GROWTH-06). 마일스톤 안내는 MVP3라 넣지 않는다.
 */
internal object GrowthHomeTexts {
    /** 주간 운동 축하 컷신 제목(플랜 S15P31E101-253 설계 결정 16) */
    const val CELEBRATION_TITLE = "이번 주 운동 목표 달성!"

    /** 주간 운동 축하 컷신 부제. 채운 즉시 늘어난 운동 스트릭 주수를 알려 준다. */
    fun celebrationSubtitle(weeks: Int): String = "운동 스트릭 ${weeks}주째가 됐어요"

    /** 식단 숫자 카드의 값. 0일이면 아직 시작 전이라 "오늘 시작"으로 쓴다(플랜 S15P31E101-253 설계 결정 11). */
    fun dietStreakValue(days: Int): String = if (days > 0) "${days}일째" else "오늘 시작"

    /** 운동 숫자 카드의 값. 0주이면 아직 시작 전이라 "이번 주 시작"으로 쓴다. */
    fun workoutStreakValue(weeks: Int): String = if (weeks > 0) "${weeks}주째" else "이번 주 시작"

    /** 식단 스트릭 캡션. 오늘 목표를 지켰을 때 내일 보게 될 일수를 알려 준다. */
    fun dietStreakCaption(days: Int): String =
        if (days > 0) {
            "오늘 목표를 지키면 ${days + 1}일째가 돼요."
        } else {
            "오늘 목표를 지키면 식단 스트릭이 시작돼요."
        }

    /**
     * 운동 스트릭 캡션. 이번 주 목표를 채우면 그 즉시 1주가 늘어난다는 사실을 알려 준다(REQ-GROWTH-13). 주간 목표 횟수와 이번 주 운동 횟수는
     * 서버가 주지 않으므로 쓰지 않는다(Q-GROWTH-10·11, 플랜 S15P31E101-148 D2).
     *
     * @param weeks 지금 이어지는 주수. 이번 주를 채웠으면 이번 주가 이미 들어 있다
     * @param achievedThisWeek 이번 주 운동 목표를 이미 채웠는지
     */
    fun workoutStreakCaption(
        weeks: Int,
        achievedThisWeek: Boolean,
    ): String =
        if (achievedThisWeek) {
            "이번 주 운동 목표를 채웠어요. 다음 주에도 채우면 ${weeks + 1}주째가 돼요."
        } else {
            "이번 주 운동 목표를 채우면 바로 ${weeks + 1}주째가 돼요."
        }

    /** 블럭 아래 날짜. 오늘은 "오늘", 다른 날은 "10/21"처럼 쓴다. */
    fun blockLabel(block: PathBlock): String =
        when (block.kind) {
            BlockKind.TODAY -> "오늘"
            else -> "${block.date.monthValue}/${block.date.dayOfMonth}"
        }

    /** 요일 한 글자(월·화·수·목·금·토·일). 스트릭 상세의 이번 주 칸이 쓴다. */
    fun dayShortName(day: DayOfWeek): String =
        when (day) {
            DayOfWeek.MONDAY -> "월"
            DayOfWeek.TUESDAY -> "화"
            DayOfWeek.WEDNESDAY -> "수"
            DayOfWeek.THURSDAY -> "목"
            DayOfWeek.FRIDAY -> "금"
            DayOfWeek.SATURDAY -> "토"
            DayOfWeek.SUNDAY -> "일"
        }

    /**
     * 화면 읽기 도구가 블럭 길 전체를 읽는 한 문장(설계 결정 13). 블럭은 하나씩 읽히지 않는다.
     * 예: "최근 기록 블럭 길. 식단 스트릭 7일째. 이번 주 운동 목표 달성".
     */
    fun pathDescription(content: GrowthHomeContent): String =
        listOfNotNull(
            "최근 기록 블럭 길",
            "식단 스트릭 ${dietStreakValue(content.dietStreakDays)}",
            "이번 주 운동 목표 달성".takeIf { content.workoutAchievedThisWeek },
        ).joinToString(". ")

    /** 숫자 카드를 눌렀을 때 열리는 상세를 함께 알려 주는 설명. 예: "식단 스트릭 7일째, 자세히 보기". */
    fun cardDescription(
        title: String,
        value: String,
    ): String = "$title $value, 자세히 보기"
}
