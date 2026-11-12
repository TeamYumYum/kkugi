package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.DayResult
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import com.nyamnyam.feature.growth.ui.badges.toBadges
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * [GrowthHomeScreen]이 그리는 불변 상태.
 *
 * @property content 불러온 꾸기와 스트릭 값. 처음 불러오기 전과 처음 불러오기에 실패했을 때는 null이다
 * @property hasError 마지막 불러오기가 실패했으면 true
 * @property walkFrom 꾸기가 걷기 시작할 블럭 위치. 걷는 중이 아니면 null이다(플랜 S15P31E101-253 설계 결정 15)
 * @property celebrating 주간 운동 축하 컷신을 띄울 차례인지. 걷기가 끝난 뒤([walkFrom]이 null일 때) 보여 준다(설계 결정 16)
 * @property news 스트릭 카드 아래에 띄울 새 소식. null이면 그 자리가 아예 없다(플랜 S15P31E101-260 설계 결정 4·6)
 * @property earnedBadge 획득 시트로 띄울 뱃지. null이면 시트를 그리지 않는다. 받은 뒤 처음 성장 탭을 열 때
 * 한 번만 뜨고, 여럿이면 받은 순서대로 하나씩 뜬다(REQ-GROWTH-08, S15P31E101-301 설계 결정 4·5)
 */
data class GrowthHomeUiState(
    val isLoading: Boolean = false,
    val content: GrowthHomeContent? = null,
    val hasError: Boolean = false,
    val walkFrom: Int? = null,
    val celebrating: Boolean = false,
    val news: GrowthNews? = null,
    val earnedBadge: BadgeItem? = null,
)

/**
 * 성장 탭 본문에 그대로 그릴 값. 위에서부터 블럭 길, 식단·운동 숫자 카드, 안내 문장이다(플랜 S15P31E101-253 설계 결정 7·11).
 *
 * @property path 블럭 길. 왼쪽(오래된 날)부터 오른쪽(오늘)까지이고, 마지막 칸은 항상 오늘이다
 * @property pathStartsAtBeginning 길이 성장 시작일에서 시작하는지. 시작 날짜의 의미를 보존하는 값이며 깃발은 그리지 않는다(S15P31E101-300).
 * @property workoutAchievedThisWeek 이번 주 운동 목표를 이미 채웠는지. 채운 즉시 [workoutStreakWeeks]에 이번 주가 들어 있다(REQ-GROWTH-13)
 * @property dietLongestDays 식단 최고 기록 일수. 화면에 숫자로 쓰지 않는다. 새 소식 판단에만 쓴다(Q-GROWTH-05, 플랜 S15P31E101-260 설계 결정 5)
 * @property workoutLongestWeeks 운동 최고 주수다. 화면에는 숫자로 쓰지 않고 소식 판단에만 쓴다(Q-GROWTH-05).
 * @property badges 서버가 준 뱃지 칸. 서버가 뱃지를 주지 않으면 빈 목록이고, 그때는 뱃지 줄을 그리지 않는다(S15P31E101-300 설계 결정 4)
 */
data class GrowthHomeContent(
    val dietStreakDays: Int,
    val path: List<PathBlock>,
    val pathStartsAtBeginning: Boolean,
    val workoutStreakWeeks: Int,
    val workoutAchievedThisWeek: Boolean,
    val dietLongestDays: Int,
    val badges: List<BadgeItem> = emptyList(),
    val workoutLongestWeeks: Int = 0,
)

/** 블럭 길의 블럭 하나. 하루가 블럭 하나다. */
data class PathBlock(
    val date: LocalDate,
    val kind: BlockKind,
    // 서버가 준 날짜에만 붙는다. 날짜를 모르면 NONE이고, 응답에서 날짜를 추측하지 않는다(S15P31E101-404 설계 결정 5).
    val workout: WorkoutBlockMark = WorkoutBlockMark.NONE,
)

/** 블럭에 붙는 운동 표시. 식단 판정([BlockKind])과 서로 독립이다(요구사항 growth 3.2) */
enum class WorkoutBlockMark {
    /** 운동 기록을 모르는 날. 운동하지 않았다는 뜻이 아니다 */
    NONE,

    /** 운동을 기록한 날. 덤벨을 표시하고, 식단도 달성했으면 포크와 X자로 겹친다 */
    RECORDED,

    /** 주간 운동 목표를 채운 날. 황금색 블럭에 덤벨을 표시하고, 식단도 달성했으면 포크와 X자로 겹친다 */
    WEEKLY_GOAL,
}

/** 블럭의 식단 판정. 달성은 포크로 표시하고, 각 판정은 날짜 설명으로 구분한다. */
enum class BlockKind {
    /** 하루 목표를 달성한 날. 포크를 표시한다 */
    DONE,

    /** 하루 목표를 달성하지 못했다고 판정된 날. 식단 그림은 표시하지 않는다 */
    MISSED,

    /** 판정 결과를 모르는 날. 미달성과 같은 모양이지만 날짜 설명에서 판정 없음을 알린다 */
    UNKNOWN,

    /** 아직 판정이 나지 않은 오늘. 날짜 글자와 블럭 위 꾸기로 구별한다 */
    TODAY,
}

/** 연속이 아주 길 때 블럭 길에 그리는 최근 날 수(설계 결정 8) */
internal const val MAX_PATH_DAYS = 30

/**
 * 서버 값을 성장 탭이 그릴 값으로 바꾼다(설계 결정 8).
 *
 * 길이 그리는 **기간**은 성장 시작일과 오늘의 [MAX_PATH_DAYS]일 전 중 늦은 날부터 오늘까지다. 서버가 주는 `path` 범위와 같다(설계 모델 6.1).
 * 식단 스트릭이 끊겨도 기간이 줄지 않는다. 기간이 스트릭에 달려 있으면 끊긴 날 과거 블럭과 그 위의 운동 표시까지 함께 사라지는데,
 * 식단 판정과 운동 기록은 독립이기 때문이다(요구사항 growth 3.2, S15P31E101-441).
 * 꾸기를 받기 전([GrowthSummary.started]가 false)은 오늘 블럭 하나만 그린다.
 * 서버가 보관해 둔 판정이 와도 쓰지 않는다. 시작 직후와 같은 화면이어야 하기 때문이다(S15P31E101-148 D3, 리뷰 F1).
 *
 * 각 날의 **판정**은 서버가 준 [GrowthPath.days]만 쓴다(S15P31E101-300 설계 결정 3). 판정이 없는 날은 [BlockKind.UNKNOWN]이고,
 * 연속 일수로 "그날도 달성했겠다"를 추측하지 않는다. 서버가 판정을 지우거나 정정해도 화면이 옛 추측을 유지하지 않기 위해서다.
 *
 * 운동은 가장 늦게 판정된 주가 이번 주이면 이번 주 목표를 채운 것으로 본다. 미달성 판정은 주가 끝난 뒤에만 나오기 때문이다(플랜 S15P31E101-245 설계 결정 2).
 *
 * 블럭의 **운동 표시**는 서버가 준 날짜에만 붙는다(S15P31E101-404). 목표를 채운 날이 운동한 날을 덮고, 길 기간 밖 날짜는 버려진다.
 * 오늘 블럭도 같은 표시를 받는다. 서버가 주는 길 기간이 오늘까지이고(설계 모델 6.1), 식단 판정 전이라는 것이 운동 기록과는
 * 무관하기 때문이다(요구사항 growth 3.2). 꾸기를 받기 전([GrowthSummary.started]가 false)은 표시를 붙이지 않는다.
 */
internal fun GrowthSummary.toContent(): GrowthHomeContent {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val workoutAchieved = started && workoutStreak.lastJudgedWeekStart == monday
    if (!started) {
        return GrowthHomeContent(
            dietStreakDays = dietStreak.days,
            path = listOf(PathBlock(today, BlockKind.TODAY)),
            pathStartsAtBeginning = true,
            workoutStreakWeeks = workoutStreak.weeks,
            workoutLongestWeeks = workoutStreak.longestWeeks,
            workoutAchievedThisWeek = false,
            dietLongestDays = dietStreak.longestDays,
            badges = toBadges(),
        )
    }
    val run = dietStreak.days
    // 길 기간은 식단 스트릭과 무관하다. 서버가 주는 path 범위와 같은 식으로 정한다(S15P31E101-441 설계 결정 1·2)
    val earliest = today.minusDays(MAX_PATH_DAYS.toLong())
    val first = startedOn?.let { maxOf(earliest, it) } ?: earliest
    val past =
        generateSequence(first) { it.plusDays(1) }
            .takeWhile { it < today }
            .map { date -> PathBlock(date, blockKind(date), workoutMark(date)) }
            .toList()
    return GrowthHomeContent(
        dietStreakDays = run,
        path = past + PathBlock(today, BlockKind.TODAY, workoutMark(today)),
        pathStartsAtBeginning = startedOn != null && first == startedOn,
        workoutStreakWeeks = workoutStreak.weeks,
        workoutLongestWeeks = workoutStreak.longestWeeks,
        workoutAchievedThisWeek = workoutAchieved,
        dietLongestDays = dietStreak.longestDays,
        badges = toBadges(),
    )
}

/** 목표를 채운 날은 운동한 날이기도 하므로 황금이 덤벨을 덮는다(설계 결정 6) */
private fun GrowthSummary.workoutMark(date: LocalDate): WorkoutBlockMark =
    when (date) {
        in weeklyGoalDates -> WorkoutBlockMark.WEEKLY_GOAL
        in workoutDates -> WorkoutBlockMark.RECORDED
        else -> WorkoutBlockMark.NONE
    }

private fun GrowthSummary.blockKind(date: LocalDate): BlockKind =
    when (path.days[date]) {
        DayResult.ACHIEVED -> BlockKind.DONE
        DayResult.MISSED -> BlockKind.MISSED
        null -> BlockKind.UNKNOWN
    }
