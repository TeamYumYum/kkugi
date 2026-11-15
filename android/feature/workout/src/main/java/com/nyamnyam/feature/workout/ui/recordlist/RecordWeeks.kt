package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WorkoutRecordSummary
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 한 주의 목표와 서버 판정(플랜 S15P31E101-644 결정 11, 리뷰 R1 F1·R2 F1).
 *
 * @property target 그 주의 목표 횟수. 모르면 null이고 화면은 "/ 목표"를 그리지 않는다
 * @property achieved 서버가 정한 달성 여부. 지난 주는 판정 이력, 이번 주는 목표 조회의 진행 값이다. 판정이 없으면 null이다
 * @property counted 서버가 센 이번 주 인정 운동 횟수. 운동 탭과 같은 값이다. 판정 이력에는 없어서 지난 주는 null이다
 */
data class RecordWeekGoal(
    val target: Int?,
    val achieved: Boolean?,
    val counted: Int? = null,
)

/**
 * 기록 목록의 한 주 묶음(시안 W10, 플랜 S15P31E101-644 결정 11). 한국 날짜 기준 월요일부터 일요일까지다.
 *
 * @property weeksAgo 이번 주 0, 지난주 1, 그 앞은 N주 전
 * @property goal 그 주의 목표와 판정. 조회 범위 밖(약 30일보다 앞)이거나 조회하지 못했으면 null이다
 * @property records 그 주의 기록. 종료 시각 내림차순이다
 */
data class RecordWeek(
    val weekStartDate: LocalDate,
    val weeksAgo: Int,
    val goal: RecordWeekGoal?,
    val records: List<WorkoutRecordSummary>,
) {
    /**
     * 그 주의 운동 횟수. 서버가 센 인정 횟수([RecordWeekGoal.counted])가 있으면 그 값이다. 운동 탭과 같은 기준이다(S15P31E101-705).
     * 서버 값이 없는 지난 주는 서버에 저장된 기록 수다. 전송 중·대기·확인 필요 기록은 저장된 뒤에 센다
     */
    val count: Int get() = goal?.counted ?: records.count { it.state == WorkoutSessionState.SAVED }

    val target: Int? get() = goal?.target

    val weekEndDate: LocalDate get() = weekStartDate.plusDays(DAYS_PER_WEEK - 1)

    /** 체크는 서버 판정만 따른다. 기록 수가 목표 이상이어도 서버가 달성이라 하지 않으면 붙이지 않는다(리뷰 R1 F1) */
    val achieved: Boolean get() = goal?.achieved == true
}

private val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")
private const val DAYS_PER_WEEK = 7L

/** 기록이 속한 한국 날짜. 자정을 넘긴 운동은 종료한 날에 속한다(계약 `listWorkoutSessions`) */
internal fun Instant.koreaDate(): LocalDate = atZone(SEOUL).toLocalDate()

internal fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** 기록이 있는 주만 최근 주부터 묶는다. [goals]는 주 시작일별 목표와 판정이다 */
internal fun List<WorkoutRecordSummary>.groupByWeek(
    today: LocalDate,
    goals: Map<LocalDate, RecordWeekGoal>,
): List<RecordWeek> {
    val thisWeek = today.weekStart()
    return groupBy { it.endedAt.koreaDate().weekStart() }
        .toSortedMap(compareByDescending { it })
        .map { (start, records) ->
            RecordWeek(
                weekStartDate = start,
                weeksAgo = ChronoUnit.WEEKS.between(start, thisWeek).toInt(),
                goal = goals[start],
                records = records.sortedByDescending { it.endedAt },
            )
        }
}

/**
 * 주별 목표와 판정(결정 11). 지난 주는 판정 이력의 `targetCount`·`achieved`, 이번 주는 목표 조회의
 * `thisWeek.targetCount`·`progress.achieved`다. 이력은 최근 30일과 겹치는 주만 주므로 그 앞의 주는 없다.
 * 둘 다 같은 주를 말하면 이번 주 목표 조회가 앞선다. 목표도 판정도 없는 주는 넣지 않는다
 */
internal fun recordGoals(
    history: WeeklyGoalHistory?,
    goal: WeeklyGoal?,
): Map<LocalDate, RecordWeekGoal> {
    val goals = mutableMapOf<LocalDate, RecordWeekGoal>()
    history?.weeks?.forEach { week ->
        if (week.targetCount != null || week.achieved != null) {
            goals[week.weekStartDate] = RecordWeekGoal(week.targetCount, week.achieved)
        }
    }
    goal?.thisWeek?.let { goals[it.weekStartDate] = RecordWeekGoal(it.targetCount, goal.progress?.achieved, goal.progress?.countedCount) }
    return goals
}
