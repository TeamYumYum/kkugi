package com.nyamnyam.feature.growth.ui.growthhome

import java.time.DayOfWeek

/**
 * 성장 탭 문구. 숫자에 따라 달라지는 문장을 한곳에 모아 단위 테스트한다. 모든 문구는 해요체다(결정 10).
 *
 * 식단 캡션은 "기록하면"이 아니라 "목표를 지키면"으로 쓴다. 식단 스트릭은 기록 횟수가 아니라 하루 목표 달성으로 쌓이기
 * 때문이다(REQ-GROWTH-06). 마일스톤 안내는 MVP3라 넣지 않는다.
 */
internal object GrowthHomeTexts {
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
     * 운동 스트릭 캡션. 주간 목표가 남아 있으면 남은 횟수를, 채웠으면 주가 끝나면 늘어난다는 사실을 알려 준다(REQ-GROWTH-13).
     *
     * @param weeks 지금 이어지는 주수
     * @param goal 주간 운동 목표 횟수
     * @param done 이번 주에 인정된 운동 횟수
     */
    fun workoutStreakCaption(
        weeks: Int,
        goal: Int,
        done: Int,
    ): String {
        val remaining = goal - done
        return if (remaining > 0) {
            "이번 주 목표 ${goal}회 중 ${done}회 했어요. 일요일까지 ${koreanTimes(remaining)} 더 하면 ${weeks + 1}주째가 돼요."
        } else {
            "이번 주 목표 ${goal}회를 채웠어요. 일요일이 지나면 ${weeks + 1}주째가 돼요."
        }
    }

    /** 횟수를 말로 센다. 1~4는 고유어("한 번"), 그 이상은 숫자("5번")로 쓴다. */
    fun koreanTimes(count: Int): String =
        when (count) {
            1 -> "한 번"
            2 -> "두 번"
            3 -> "세 번"
            4 -> "네 번"
            else -> "${count}번"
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
     * @param doneDescription 채운 칸의 뜻. 식단은 "목표 달성", 운동은 "운동한 날"이다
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
