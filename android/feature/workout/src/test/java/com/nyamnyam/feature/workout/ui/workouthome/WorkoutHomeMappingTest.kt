package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 플랜 S15P31E101-641 T2~T7. 운동 탭 표시 모델 계산 */
class WorkoutHomeMappingTest {
    private val push = routine(1, "푸시 데이", 5)
    private val pull = routine(2, "풀 데이", 4)
    private val legs = routine(3, "하체 데이", 3)

    @Test
    fun weeklyCardUsesGoalAndStreak() {
        val goal = FakeWeeklyWorkoutRepository.configured(thisWeek = 3, nextWeek = 3, counted = 2)

        assertEquals(WeeklyCard.Progress(count = 2, target = 3), weeklyCard(goal))
        assertEquals(3, streakWeeks(WorkoutStreak(3, null)))
        assertEquals(WeeklyCard.Unset, weeklyCard(FakeWeeklyWorkoutRepository.UNSET))
        assertEquals(WeeklyCard.Unknown, weeklyCard(null))
        // 서버가 이번 주 횟수를 세지 못하면 목표만 보인다
        assertEquals(WeeklyCard.Progress(count = null, target = 3), weeklyCard(goal.copy(progress = null)))
    }

    @Test
    fun streakHiddenWhenZero() {
        assertNull(streakWeeks(WorkoutStreak(0, null)))
        assertNull(streakWeeks(null))
    }

    @Test
    fun todayTileFromPlannedSchedule() {
        val today = WorkoutSchedule(10, push.id, WEDNESDAY, false)

        val tile = todayTile(null, listOf(push, pull), listOf(today), emptyList(), WEDNESDAY)

        assertEquals(TodayTile.Scheduled(10, push.id, "푸시 데이", 5, 25), tile)
    }

    @Test
    fun activeSessionWinsTodayTile() {
        val active = session("active", exercises = 2, done = 1, scheduleId = 10)
        val today = WorkoutSchedule(10, push.id, WEDNESDAY, false)

        val tile = todayTile(active, listOf(push), listOf(today), listOf(active), WEDNESDAY)

        assertEquals(TodayTile.Active("active", "푸시 데이", doneExercises = 1, totalExercises = 2), tile)
        assertEquals(10L, shownTodayScheduleId(tile, active, listOf(today), listOf(active), WEDNESDAY))
    }

    @Test
    fun weekTilesExcludeTodayAndKeepOrder() {
        val done = WorkoutSchedule(11, legs.id, MONDAY, false)
        val today = WorkoutSchedule(10, push.id, WEDNESDAY, false)
        val friday = WorkoutSchedule(12, pull.id, WEDNESDAY.plusDays(2), false)
        val sunday = WorkoutSchedule(13, 99, WEDNESDAY.plusDays(4), false)
        val mondaySession = session("monday", exercises = 3, done = 3, scheduleId = 11, state = WorkoutSessionState.SAVED)
        val schedules = listOf(done, today, friday, sunday)
        val routines = listOf(push, pull, legs)

        val tile = todayTile(null, routines, schedules, listOf(mondaySession), WEDNESDAY)
        val shown = shownTodayScheduleId(tile, null, schedules, listOf(mondaySession), WEDNESDAY)
        val tiles = weekTiles(routines, schedules, listOf(mondaySession), WEDNESDAY, shown)

        assertEquals(
            listOf(
                WeekTile(11, MONDAY, "하체 데이", totalExercises = 3, doneExercises = 3),
                WeekTile(12, WEDNESDAY.plusDays(2), "풀 데이", totalExercises = 4, doneExercises = 0),
                // 사본에 없는 루틴의 일정은 이름 없이 0종목이다
                WeekTile(13, SUNDAY, null, totalExercises = 0, doneExercises = 0),
            ),
            tiles,
        )
    }

    @Test
    fun noTodayScheduleIsFree() {
        val friday = WorkoutSchedule(12, pull.id, WEDNESDAY.plusDays(2), false)

        assertEquals(TodayTile.Free, todayTile(null, listOf(pull), listOf(friday), emptyList(), WEDNESDAY))
        // 오늘 일정을 끝냈으면 끝낸 타일이다
        val doneToday = WorkoutSchedule(10, push.id, WEDNESDAY, true)
        assertEquals(TodayTile.Done("푸시 데이", 5), todayTile(null, listOf(push), listOf(doneToday), emptyList(), WEDNESDAY))
    }

    @Test
    fun weekRangeIsMondayToSunday() {
        assertEquals(MONDAY..SUNDAY, weekOf(WEDNESDAY))
        assertEquals(MONDAY..SUNDAY, weekOf(MONDAY))
        assertEquals(MONDAY..SUNDAY, weekOf(SUNDAY))
    }
}
