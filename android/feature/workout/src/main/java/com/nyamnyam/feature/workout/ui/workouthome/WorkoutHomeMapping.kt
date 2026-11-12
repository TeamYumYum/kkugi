package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import com.nyamnyam.feature.workout.data.model.estimatedMinutes
import com.nyamnyam.feature.workout.data.model.status
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// 운동 탭(W1·W14)의 표시 모델 계산. 모두 순수 함수이며 ViewModel이 사본과 서버 값을 넣어 부른다(플랜 S15P31E101-641 결정 2~7).

/** 오늘(한국 날짜)이 속한 주의 월요일부터 일요일까지(결정 7) */
internal fun weekOf(today: LocalDate): ClosedRange<LocalDate> {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return monday..monday.plusDays(DAYS_IN_WEEK - 1)
}

private const val DAYS_IN_WEEK = 7L

internal fun weeklyCard(goal: WeeklyGoal?): WeeklyCard =
    when {
        goal == null -> WeeklyCard.Unknown
        !goal.configured -> WeeklyCard.Unset
        else -> goal.thisWeek?.let { WeeklyCard.Progress(goal.progress?.countedCount, it.targetCount) } ?: WeeklyCard.Unknown
    }

/** 스트릭이 0이거나 모르면 알약을 숨긴다(결정 2) */
internal fun streakWeeks(streak: WorkoutStreak?): Int? = streak?.currentWeeks?.takeIf { it > 0 }

/** 진행 중 세션에서 남은 세트가 없는 종목 수. 세트가 하나도 없는 종목은 끝낸 것으로 보지 않는다 */
internal fun WorkoutSession.doneExercises(): Int =
    performedExercises.count { exercise -> exercise.sets.isNotEmpty() && exercise.sets.none { it.status == SetStatus.PENDING } }

/**
 * 오늘 타일. 진행 중 세션 > 오늘 예정 일정 > 오늘 끝낸 일정 > 자유 운동 순이다(결정 4).
 * 예정 일정은 루틴 사본에 루틴이 있어야 시작할 수 있으므로 사본에 없는 일정은 건너뛴다.
 */
internal fun todayTile(
    active: WorkoutSession?,
    routines: List<Routine>,
    weekSchedules: List<WorkoutSchedule>,
    scheduleSessions: List<WorkoutSession>,
    today: LocalDate,
): TodayTile {
    if (active != null) {
        return TodayTile.Active(active.clientId, active.source?.routineName, active.doneExercises(), active.performedExercises.size)
    }
    val todays = weekSchedules.filter { it.scheduledDate == today }
    val planned =
        todays.firstNotNullOfOrNull { schedule ->
            val routine = routines.find { it.id == schedule.routineId }
            if (routine != null && schedule.statusWith(scheduleSessions, today) == ScheduleStatus.PLANNED) schedule to routine else null
        }
    if (planned != null) {
        val (schedule, routine) = planned
        return TodayTile.Scheduled(schedule.id, routine.id, routine.name, routine.exercises.size, routine.estimatedMinutes())
    }
    val done = todays.firstOrNull { it.statusWith(scheduleSessions, today) == ScheduleStatus.COMPLETED }
    if (done != null) {
        val routine = routines.find { it.id == done.routineId }
        return TodayTile.Done(routine?.name, routine?.exercises?.size ?: 0)
    }
    return TodayTile.Free
}

/** 오늘 타일에 올린 일정을 뺀 이번 주 일정. 사본 순서(예정일·일정 ID 오름차순)를 따른다(결정 7) */
internal fun weekTiles(
    routines: List<Routine>,
    weekSchedules: List<WorkoutSchedule>,
    scheduleSessions: List<WorkoutSession>,
    today: LocalDate,
    shownToday: Long?,
): List<WeekTile> =
    weekSchedules
        .filter { it.id != shownToday }
        .map { schedule ->
            val routine = routines.find { it.id == schedule.routineId }
            val total = routine?.exercises?.size ?: 0
            val local = scheduleSessions.find { it.source?.scheduleId == schedule.id }
            val done =
                when (schedule.status(local, today)) {
                    ScheduleStatus.COMPLETED -> total
                    ScheduleStatus.IN_PROGRESS -> local?.doneExercises() ?: 0
                    else -> 0
                }
            WeekTile(schedule.id, schedule.scheduledDate, routine?.name, total, done.coerceAtMost(total))
        }

/** 오늘 타일이 차지한 일정 ID. 진행 중 세션은 출처 일정, 끝낸 일정은 오늘 끝낸 첫 일정이다 */
internal fun shownTodayScheduleId(
    tile: TodayTile,
    active: WorkoutSession?,
    weekSchedules: List<WorkoutSchedule>,
    scheduleSessions: List<WorkoutSession>,
    today: LocalDate,
): Long? =
    when (tile) {
        is TodayTile.Active -> active?.source?.scheduleId
        is TodayTile.Scheduled -> tile.scheduleId
        is TodayTile.Done ->
            weekSchedules
                .firstOrNull { it.scheduledDate == today && it.statusWith(scheduleSessions, today) == ScheduleStatus.COMPLETED }
                ?.id
        TodayTile.Free -> null
    }

private fun WorkoutSchedule.statusWith(
    sessions: List<WorkoutSession>,
    today: LocalDate,
): ScheduleStatus = status(sessions.find { it.source?.scheduleId == id }, today)
