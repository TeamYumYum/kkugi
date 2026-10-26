package com.nyamnyam.feature.growth.ui.growthhome

import java.time.DayOfWeek

/**
 * 성장 탭 문구. 숫자에 따라 달라지는 문장을 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다(결정 10).
 *
 * 식단 캡션은 "기록하면"이 아니라 "목표를 지키면"으로 쓴다. 식단 스트릭은 기록 횟수가 아니라 하루 목표 달성으로 쌓이기
 * 때문이다(REQ-GROWTH-06). 마일스톤 안내는 MVP3라 넣지 않는다.
 */
internal object GrowthHomeTexts {
    /**
     * 꾸기 영역 제목. 닉네임은 Member의 값이라 성장 조회 API가 주지 않으므로 넣지 않는다(플랜 S15P31E101-148 D1).
     * 닉네임을 가져오는 방법은 Member 프로필 조회가 생긴 뒤 정한다.
     */
    fun kkugiTitle(): String = "나의 꾸기"

    /** 식단 스트릭 섹션 제목. 0일이면 아직 시작 전이라 "오늘 시작"으로 쓴다. */
    fun dietStreakTitle(days: Int): String = if (days > 0) "식단 스트릭 ${days}일째" else "식단 스트릭 오늘 시작"

    /** 식단 스트릭 캡션. 오늘 목표를 지켰을 때 내일 보게 될 일수를 알려 준다. */
    fun dietStreakCaption(days: Int): String =
        if (days > 0) {
            "오늘 목표를 지키면 ${days + 1}일째가 돼요."
        } else {
            "오늘 목표를 지키면 식단 스트릭이 시작돼요."
        }

    /** 운동 스트릭 섹션 제목. 0주이면 아직 시작 전이라 "이번 주 시작"으로 쓴다. */
    fun workoutStreakTitle(weeks: Int): String = if (weeks > 0) "운동 스트릭 ${weeks}주째" else "운동 스트릭 이번 주 시작"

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

    /** 이번 주 칸 아래 한 글자 요일. 오늘 칸은 요일 대신 "오늘"이다. */
    fun dayLabel(cell: WeekDayCell): String = if (cell.isToday) "오늘" else dayShortName(cell.dayOfWeek)

    /** 요일 한 글자(월·화·수·목·금·토·일). */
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
     * 화면 읽기 도구가 읽을 이번 주 칸 설명(규격 7). 예: "월요일, 목표 달성", "오늘, 진행 중", "화요일, 못 지킨 날", "목요일".
     *
     * @param doneDescription 채운 칸의 뜻. 지금은 식단 칸만 있어 "목표 달성"이다. 운동 칸이 돌아오면(플랜 S15P31E101-148 U2) 그 뜻을 넘긴다
     */
    fun dayCellDescription(
        cell: WeekDayCell,
        doneDescription: String,
    ): String {
        val dayName = if (cell.isToday) "오늘" else "${dayShortName(cell.dayOfWeek)}요일"
        val state =
            when (cell.mark) {
                DayMark.DONE -> doneDescription
                DayMark.IN_PROGRESS -> "진행 중"
                DayMark.MISSED -> "못 지킨 날"
                DayMark.EMPTY -> null
            }
        return listOfNotNull(dayName, state).joinToString(", ")
    }
}
