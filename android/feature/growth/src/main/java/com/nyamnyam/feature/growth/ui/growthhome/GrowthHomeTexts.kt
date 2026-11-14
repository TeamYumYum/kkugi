package com.nyamnyam.feature.growth.ui.growthhome

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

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

    /**
     * 식단 숫자 카드의 값.
     *
     * <p>0일도 "0일째"로 쓴다. 스트릭 카드는 가로 반 칸이라 띄어 쓴 말을 넣으면 그 자리에서 두 줄로 깨져
     * 카드를 넘친다(S15P31E101-551). 무엇을 해야 하는지는 카드 아래 캡션이 알려 준다.
     */
    fun dietStreakValue(days: Int): String = "${days}일째"

    /** 운동 숫자 카드의 값. 0주도 [dietStreakValue]와 같은 까닭으로 "0주째"로 쓴다. */
    fun workoutStreakValue(weeks: Int): String = "${weeks}주째"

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

    /** 블럭 아래 날짜 글자의 위 줄. 오늘은 "오늘", 다른 날은 요일 한 글자다. 앞으로 올 날도 요일을 쓴다 */
    fun blockWeekday(
        date: LocalDate,
        today: Boolean,
    ): String = if (today) "오늘" else dayShortName(date.dayOfWeek)

    /** 블럭 아래 날짜 글자의 아래 줄. 예: "10/21" */
    fun blockDate(date: LocalDate): String = "${date.monthValue}/${date.dayOfMonth}"

    /** 스트릭 줄의 식단 칩. 예: "식단 7일" */
    fun dietStreakChip(days: Int): String = "식단 ${days}일"

    /** 스트릭 줄의 운동 칩. 예: "운동 2주" */
    fun workoutStreakChip(weeks: Int): String = "운동 ${weeks}주"

    /** 길을 오늘로 되돌리는 버튼 글자와, 화면 읽기 도구가 읽는 이름 */
    const val RETURN_TO_TODAY = "오늘로 ↗"
    const val RETURN_TO_TODAY_DESCRIPTION = "오늘 블럭으로 돌아가요"

    /** 스트릭 줄 오른쪽 링크. 스트릭 달력을 연다 */
    const val STREAK_CALENDAR_LINK = "스트릭 달력 ›"

    private val DAY_CARD_DATE = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)

    /** 날짜 요약 카드 첫 줄. 예: "11월 14일 토요일 · 오늘". 오늘이 아니면 " · 오늘"을 뺀다 */
    fun dayCardDate(block: PathBlock): String {
        val date = block.date.format(DAY_CARD_DATE)
        return if (block.kind == BlockKind.TODAY) "$date · 오늘" else date
    }

    /** 날짜 요약 카드 제목. 식단 판정과 운동 기록을 한 줄로 쓴다. 예: "식단 목표 달성 · 운동 기록" */
    fun dayCardTitle(block: PathBlock): String {
        val meal =
            when (block.kind) {
                BlockKind.DONE -> "식단 목표 달성"
                BlockKind.MISSED -> "식단 목표 미달"
                BlockKind.UNKNOWN -> "식단 판정 없음"
                BlockKind.TODAY -> "식단 판정 전"
            }
        val workout =
            when (block.workout) {
                WorkoutBlockMark.NONE -> "운동 기록 없음"
                WorkoutBlockMark.RECORDED -> "운동 기록"
                WorkoutBlockMark.WEEKLY_GOAL -> "운동 기록 · 주간 목표 달성"
            }
        return "$meal · $workout"
    }

    /** 날짜 요약 카드 표의 왼쪽 칸 */
    const val DAY_CARD_DIET = "식단"
    const val DAY_CARD_WORKOUT = "운동"

    /** 날짜 요약 카드의 식단 설명. 미달과 판정 없음을 다른 문장으로 구분한다 */
    fun dayCardDiet(kind: BlockKind): String =
        when (kind) {
            BlockKind.DONE -> "하루 목표를 달성했어요"
            BlockKind.MISSED -> "하루 목표에 못 미쳤어요"
            BlockKind.UNKNOWN -> "이날의 판정 결과가 없어요"
            BlockKind.TODAY -> "하루가 끝나면 판정돼요"
        }

    /**
     * 날짜 요약 카드의 운동 설명. 시안의 "이번 주 n회째"는 쓰지 않는다.
     * 길에는 길이 시작하기 전 기록이 없어 그 주의 횟수가 틀릴 수 있기 때문이다.
     */
    fun dayCardWorkout(mark: WorkoutBlockMark): String =
        when (mark) {
            WorkoutBlockMark.NONE -> "기록이 없어요"
            WorkoutBlockMark.RECORDED -> "기록했어요"
            WorkoutBlockMark.WEEKLY_GOAL -> "기록했어요 · 주간 목표 달성"
        }

    /** 블럭 윗면을 운동 표시가 사용해도 식단 판정은 날짜 설명에서 빠지지 않는다. */
    fun blockDescription(block: PathBlock): String {
        val meal =
            when (block.kind) {
                BlockKind.DONE -> "식단 달성"
                BlockKind.MISSED -> "식단 미달성"
                BlockKind.TODAY -> "식단 판정 전"
                BlockKind.UNKNOWN -> "식단 판정 없음"
            }
        val workout =
            when (block.workout) {
                WorkoutBlockMark.NONE -> "운동 표시 없음"
                WorkoutBlockMark.RECORDED -> "덤벨 운동 기록"
                WorkoutBlockMark.WEEKLY_GOAL -> "황금 블럭, 주간 운동 목표 달성"
            }
        return "${block.date.monthValue}/${block.date.dayOfMonth} ${dayShortName(block.date.dayOfWeek)}, $meal, $workout"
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
     * 화면 읽기 도구가 블럭 길 전체를 읽는 요약. 각 날짜는 별도의 기록 설명으로도 읽힌다(S15P31E101-300).
     * 예: "최근 기록 블럭 길. 식단 스트릭 7일째. 이번 주 운동 목표 달성".
     */
    fun pathDescription(content: GrowthHomeContent): String =
        listOfNotNull(
            "최근 기록 블럭 길",
            "식단 스트릭 ${dietStreakValue(content.dietStreakDays)}",
            "이번 주 운동 목표 달성".takeIf { content.workoutAchievedThisWeek },
        ).joinToString(". ")

    /**
     * 숫자 카드를 눌렀을 때 열리는 상세를 함께 알려 주는 설명. 예: "식단 스트릭 7일째, 자세히 보기".
     *
     * @param caption 카드 안의 목표 안내. G 화면은 칸 안의 의미를 지우므로 이 문장을 설명에 넣어야 들린다(리뷰 F1).
     *   옛 화면은 자식 글자가 그대로 읽히므로 넘기지 않는다
     */
    fun cardDescription(
        title: String,
        value: String,
        caption: String? = null,
    ): String = if (caption == null) "$title $value, 자세히 보기" else "$title $value. $caption 자세히 보기"

    /** 새 소식 자리의 제목과, 한 번 열면 사라진다는 안내(플랜 S15P31E101-260 설계 결정 6) */
    const val NEWS_SECTION_TITLE = "새 소식"
    const val NEWS_SECTION_HINT = "열면 사라져요"

    /** 새 소식 카드의 제목 */
    fun newsTitle(news: GrowthNews): String =
        when (news) {
            is GrowthNews.DietStreakBroken -> "어제는 목표를 못 지켰어요"
            GrowthNews.DietNewRecord -> "식단 최고 기록을 새로 썼어요"
            is GrowthNews.WorkoutStreakBroken -> "지난주는 운동 목표를 못 채웠어요"
            GrowthNews.WorkoutNewRecord -> "운동 최고 기록을 새로 썼어요"
        }

    /**
     * 새 소식 카드의 본문. 최고 기록을 숫자로 쓰지 않는다. 최고 기록은 스트릭 상세에만 두기 때문이다
     * (Q-GROWTH-05, 플랜 S15P31E101-260 설계 결정 5).
     */
    fun newsBody(news: GrowthNews): String =
        when (news) {
            is GrowthNews.DietStreakBroken -> "${news.previousDays}일 동안 이어 왔어요. 오늘 지키면 다시 1일부터 쌓여요."
            is GrowthNews.WorkoutStreakBroken -> "${news.previousWeeks}주 동안 이어 왔어요. 이번 주에 채우면 다시 1주부터 쌓여요."
            GrowthNews.DietNewRecord, GrowthNews.WorkoutNewRecord -> "지금이 가장 긴 기록이에요. 스트릭 상세에서 볼 수 있어요."
        }

    /** 새 소식 카드를 한 문장으로 읽히는 설명. 눌렀을 때 가는 곳까지 알려 준다. */
    fun newsDescription(news: GrowthNews): String {
        val category = if (news.isWorkout) "운동" else "식단"
        return "$NEWS_SECTION_TITLE. ${newsTitle(news)}. ${newsBody(news)} $category 스트릭 자세히 보기"
    }
}
