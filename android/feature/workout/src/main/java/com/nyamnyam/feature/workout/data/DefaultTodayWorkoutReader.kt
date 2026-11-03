package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.workout.TodayWorkout
import com.nyamnyam.core.workout.TodayWorkoutReader
import com.nyamnyam.feature.workout.data.model.TodayWorkoutRules
import com.nyamnyam.feature.workout.data.model.scheduleToday
import java.time.Clock
import javax.inject.Inject

/**
 * 위젯이 읽는 오늘 운동(플랜 S15P31E101-449 D1·D4). 세션·일정·루틴 사본만 읽고 서버를 부르지 않는다.
 * 세 Repository가 현재 회원으로 거르므로 로그아웃 상태면 [TodayWorkout.None]이 된다.
 *
 * @param clock 오늘(한국 날짜)을 정한다. 테스트가 고정한다
 */
class DefaultTodayWorkoutReader internal constructor(
    private val sessions: WorkoutSessionRepository,
    private val schedules: WorkoutScheduleRepository,
    private val routines: RoutineRepository,
    private val clock: Clock,
) : TodayWorkoutReader {
    @Inject
    constructor(
        sessions: WorkoutSessionRepository,
        schedules: WorkoutScheduleRepository,
        routines: RoutineRepository,
    ) : this(sessions, schedules, routines, Clock.systemUTC())

    override suspend fun read(): TodayWorkout {
        val today = clock.scheduleToday()
        val active = sessions.getActiveSession()
        if (active != null) return TodayWorkoutRules.resolve(active, emptyList(), emptyList(), emptyMap(), today)
        val todaySchedules = schedules.getSchedules(today, today)
        if (todaySchedules.isEmpty()) return TodayWorkout.None
        val names =
            todaySchedules
                .mapNotNull { it.routineId }
                .distinct()
                .mapNotNull { id -> routines.getRoutine(id)?.let { id to it.name } }
                .toMap()
        return TodayWorkoutRules.resolve(null, todaySchedules, sessions.getScheduleSessions(), names, today)
    }
}
