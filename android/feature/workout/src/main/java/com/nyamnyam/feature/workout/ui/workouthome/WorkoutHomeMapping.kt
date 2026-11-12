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
import com.nyamnyam.feature.workout.ui.workoutstart.RoutineChoice
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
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

/** 진행 중 세션에서 완료한 세트 수. 건너뛴 세트는 세지 않는다(시안 W1′-2 "끝낸 세트 N개") */
internal fun WorkoutSession.completedSets(): Int =
    performedExercises.sumOf { exercise -> exercise.sets.count { it.status == SetStatus.COMPLETED } }

/** 진행 중 세션의 "진행 중" 카드 모델. 운동 탭(W1′-2)과 운동 시작 화면의 진행 중 안내(W27)가 함께 쓴다 */
internal fun WorkoutSession.activeTile(): TodayTile.Active =
    TodayTile.Active(
        clientId = clientId,
        routineName = source?.routineName,
        doneExercises = doneExercises(),
        totalExercises = performedExercises.size,
        startedAt = startedAt,
        completedSets = completedSets(),
        routineId = source?.routineId,
        scheduleId = source?.scheduleId,
    )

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
        return active.activeTile()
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
            val status = schedule.status(local, today)
            val done =
                when (status) {
                    ScheduleStatus.COMPLETED -> total
                    ScheduleStatus.IN_PROGRESS -> local?.doneExercises() ?: 0
                    else -> 0
                }
            WeekTile(
                schedule.id,
                schedule.scheduledDate,
                routine?.name,
                total,
                done.coerceAtMost(total),
                status == ScheduleStatus.COMPLETED,
            )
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

/** 운동 탭 "02 이번 주"에 보일 일정: 오늘 이후이고 끝내지 않은 일정(시안 W1′-2) */
internal fun List<WeekTile>.upcoming(today: LocalDate): List<WeekTile> = filter { !it.completed && !it.date.isBefore(today) }

/**
 * 오늘 뒤의 첫 예정 일정. 루틴 사본에 있는 일정만 본다. 예정일·일정 ID 오름차순 사본에서 첫 것을 고른다
 */
internal fun nextSchedule(
    routines: List<Routine>,
    schedules: List<WorkoutSchedule>,
    scheduleSessions: List<WorkoutSession>,
    today: LocalDate,
): NextSchedule? =
    nextPlanned(routines, schedules, scheduleSessions, today)?.let { (schedule, routine) ->
        NextSchedule(schedule.scheduledDate, routine.name)
    }

/**
 * W1′-1 "오늘" 카드의 루틴 순서. 다음 예정 일정의 루틴을 맨 앞에 두고 나머지는 사본 순서를 따른다.
 * 카드는 이 중 앞의 [TODAY_ROUTINE_LIMIT]개만 보인다
 */
internal fun todayRoutines(
    routines: List<Routine>,
    schedules: List<WorkoutSchedule>,
    scheduleSessions: List<WorkoutSession>,
    today: LocalDate,
): List<RoutineChoice> {
    val nextId = nextPlanned(routines, schedules, scheduleSessions, today)?.second?.id
    return routines
        .map { routine -> RoutineChoice(routine.id, routine.name, routine.exercises.size, routine.exercises.sumOf { it.targets.size }) }
        .sortedByDescending { it.id == nextId }
}

/** W1′-1 "오늘" 카드에 바로 보이는 루틴 수. 나머지는 "루틴 N개 더 보기"로 루틴 목록을 연다 */
internal const val TODAY_ROUTINE_LIMIT = 3

private fun nextPlanned(
    routines: List<Routine>,
    schedules: List<WorkoutSchedule>,
    scheduleSessions: List<WorkoutSession>,
    today: LocalDate,
): Pair<WorkoutSchedule, Routine>? =
    schedules.firstNotNullOfOrNull { schedule ->
        val routine = routines.find { it.id == schedule.routineId }
        if (schedule.scheduledDate.isAfter(today) &&
            routine != null &&
            schedule.statusWith(scheduleSessions, today) == ScheduleStatus.PLANNED
        ) {
            schedule to routine
        } else {
            null
        }
    }

/** W29를 띄울 만큼 오래 둔 진행 중 운동인지. 마지막 세트(없으면 시작)에서 [UNFINISHED_AFTER]가 지났다 */
internal fun WorkoutSession.unfinishedPrompt(now: Instant): UnfinishedWorkout? {
    val lastSetAt =
        performedExercises
            .flatMap { it.sets }
            .filter { it.status == SetStatus.COMPLETED }
            .mapNotNull { it.completedAt }
            .maxOrNull()
    val since = lastSetAt ?: startedAt
    if (Duration.between(since, now) < UNFINISHED_AFTER) return null
    return UnfinishedWorkout(clientId, source?.routineName, startedAt, lastSetAt, completedSets())
}

/**
 * W29를 띄우는 기준. 운동은 저절로 끝나지 않으므로(REQ-WORKOUT-17) 마지막 세트 뒤 이만큼 아무 기록이 없으면
 * 끝내는 것을 잊은 운동으로 본다. 보통 운동 한 번(1~2시간)보다 길고, 하룻밤보다 짧게 잡았다
 */
internal val UNFINISHED_AFTER: Duration = Duration.ofHours(3)
