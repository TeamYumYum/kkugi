package com.nyamnyam.feature.workout.data.model

import com.nyamnyam.core.workout.TodayWorkout
import java.time.LocalDate

/**
 * 위젯 운동 칸의 오늘 운동을 고른다(플랜 S15P31E101-449 D3). 순수 함수라 단위 테스트한다.
 * 진행 중 세션 > 오늘 첫 미완료 일정 > 오늘 일정 모두 완료 > 없음 순이다. 일정 완료는 일정 화면과 같은 [status]로 판단한다.
 * 지난 날짜의 미수행 일정은 보이지 않는다.
 */
object TodayWorkoutRules {
    /**
     * @param active 현재 회원의 진행 중 세션
     * @param todaySchedules 한국 날짜로 오늘인 일정. 예정일·일정 ID 오름차순이다
     * @param scheduleSessions 이 폰에서 일정으로 시작한 세션(진행 중·종료)
     * @param routineNames 루틴 ID별 이름. 사본에 없는 루틴은 빠져 있다
     */
    fun resolve(
        active: WorkoutSession?,
        todaySchedules: List<WorkoutSchedule>,
        scheduleSessions: List<WorkoutSession>,
        routineNames: Map<Long, String>,
        today: LocalDate,
    ): TodayWorkout {
        if (active != null) {
            return TodayWorkout.InProgress(
                name = active.source?.routineName,
                completedSets = active.completedCount(),
                plannedSets = active.plannedCount(),
            )
        }
        val schedules = todaySchedules.filter { it.scheduledDate == today }
        if (schedules.isEmpty()) return TodayWorkout.None

        fun nameOf(schedule: WorkoutSchedule): String? = schedule.routineId?.let(routineNames::get)
        val unfinished =
            schedules.firstOrNull { schedule ->
                val local = scheduleSessions.find { it.source?.scheduleId == schedule.id }
                schedule.status(local, today) != ScheduleStatus.COMPLETED
            }
        return if (unfinished != null) TodayWorkout.Planned(nameOf(unfinished)) else TodayWorkout.Done(nameOf(schedules.first()))
    }
}
