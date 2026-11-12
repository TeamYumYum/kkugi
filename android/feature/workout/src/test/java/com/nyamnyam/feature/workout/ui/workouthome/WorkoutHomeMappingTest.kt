package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant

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

        assertEquals(
            TodayTile.Active(
                "active",
                "푸시 데이",
                doneExercises = 1,
                totalExercises = 2,
                startedAt = Instant.EPOCH,
                completedSets = 1,
                routineId = 1,
                scheduleId = 10,
            ),
            tile,
        )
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
                WeekTile(11, MONDAY, "하체 데이", totalExercises = 3, doneExercises = 3, completed = true),
                WeekTile(12, WEDNESDAY.plusDays(2), "풀 데이", totalExercises = 4, doneExercises = 0),
                // 사본에 없는 루틴의 일정은 이름 없이 0종목이다
                WeekTile(13, SUNDAY, null, totalExercises = 0, doneExercises = 0),
            ),
            tiles,
        )
        // 운동 탭은 끝낸 일정과 지난 날짜를 빼고 보인다(시안 W1′-2)
        assertEquals(listOf(12L, 13L), tiles.upcoming(WEDNESDAY).map { it.scheduleId })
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

    /** 시안 W1′-2: "끝낸 세트"는 완료한 세트만 센다. 건너뛴 세트와 남은 세트는 세지 않는다 */
    @Test
    fun activeTileCountsCompletedSetsOnly() {
        val base = session("active", exercises = 3, done = 2)
        val skipped =
            base.performedExercises[1].let { exercise ->
                exercise.copy(sets = exercise.sets + exercise.sets[0].copy(setNo = 2, status = SetStatus.SKIPPED))
            }
        val active = base.copy(performedExercises = listOf(base.performedExercises[0], skipped, base.performedExercises[2]))

        val tile = active.activeTile()

        assertEquals(2, tile.completedSets)
        assertEquals(2, tile.doneExercises)
        assertEquals(3, tile.totalExercises)
    }

    /** "운동 N분째": 지난 분을 내림하고, 첫 1분과 시계가 거꾸로 간 경우도 1분째로 적는다 */
    @Test
    fun elapsedMinutesFloorsAndStartsAtOne() {
        val start = Instant.parse("2026-11-11T10:02:00Z")

        assertEquals(18L, elapsedMinutes(start, start + Duration.ofMinutes(18).plusSeconds(59)))
        assertEquals(1L, elapsedMinutes(start, start.plusSeconds(20)))
        assertEquals(1L, elapsedMinutes(start, start.minusSeconds(30)))
    }

    /** 운동 화면 앱바의 경과 시간도 같은 규칙이다. 첫 1분은 0분째가 아니라 1분째다 */
    @Test
    fun elapsedDurationStartsAtOne() {
        assertEquals(1L, elapsedMinutes(Duration.ofSeconds(5)))
        assertEquals(1L, elapsedMinutes(Duration.ofSeconds(-30)))
        assertEquals(88L, elapsedMinutes(Duration.ofMinutes(88).plusSeconds(30)))
    }

    /** 끝낸 운동 시간: 분 내림이고, 1분이 안 되면(시계가 거꾸로 간 경우 포함) "0분" 대신 1분 미만이다 */
    @Test
    fun workoutLengthUnderMinuteMinutesAndHours() {
        assertEquals(WorkoutLength.UnderMinute, workoutLength(Duration.ZERO))
        assertEquals(WorkoutLength.UnderMinute, workoutLength(Duration.ofSeconds(59)))
        assertEquals(WorkoutLength.UnderMinute, workoutLength(Duration.ofSeconds(-10)))
        assertEquals(WorkoutLength.Minutes(1), workoutLength(Duration.ofSeconds(60)))
        assertEquals(WorkoutLength.Minutes(59), workoutLength(Duration.ofMinutes(59).plusSeconds(59)))
        assertEquals(WorkoutLength.Hours(1, 0), workoutLength(Duration.ofMinutes(60)))
        assertEquals(WorkoutLength.Hours(1, 28), workoutLength(Duration.ofMinutes(88)))
    }

    /** W1′-1 "오늘" 카드: 다음 예정 일정의 루틴을 맨 앞에 두고 나머지는 사본 순서다. 다음 일정이 없으면 사본 순서 그대로다 */
    @Test
    fun todayRoutinesPutNextScheduleRoutineFirst() {
        val routines = listOf(push, pull, legs)
        val friday = WorkoutSchedule(12, legs.id, WEDNESDAY.plusDays(2), false)

        assertEquals(listOf(3L, 1L, 2L), todayRoutines(routines, listOf(friday), emptyList(), WEDNESDAY).map { it.id })
        assertEquals(listOf(1L, 2L, 3L), todayRoutines(routines, emptyList(), emptyList(), WEDNESDAY).map { it.id })
        // 끝낸 일정은 다음 일정이 아니다
        val done = friday.copy(completedOnServer = true)
        assertEquals(listOf(1L, 2L, 3L), todayRoutines(routines, listOf(done), emptyList(), WEDNESDAY).map { it.id })
    }

    /** 시작 시각은 한국 시간 오전·오후로 적는다. 10:02Z는 한국 19:02다 */
    @Test
    fun startClockIsKoreanAfternoon() {
        assertEquals("오후 7:02", Instant.parse("2026-11-11T10:02:00Z").startClockText())
    }
}
