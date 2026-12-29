package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutGoalService;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.workout.application.RoutineCommand;
import com.ssafy.kkugi.domain.workout.application.RoutineService;
import com.ssafy.kkugi.domain.workout.application.WorkoutScheduleService;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.Routine.ExerciseInput;
import com.ssafy.kkugi.domain.workout.model.Routine.GoalInput;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData.ExerciseData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData.SetData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class WorkoutInvariantIT extends World {
    @Autowired WorkoutSessionService sessions;
    @Autowired WorkoutScheduleService schedules;
    @Autowired RoutineService routines;
    @Autowired WeeklyWorkoutGoalService weeklyGoals;
    @Autowired MemberWithdrawer withdrawer;

    private long exercise;
    private long routine;
    private long schedule;
    private final LocalDateTime end =
            LocalDateTime.now(SEOUL).minusMinutes(5).truncatedTo(ChronoUnit.SECONDS);

    private void seed() {
        onboarded(A);
        exercise =
                jdbc.queryForObject(
                        "select min(id) from exercise where is_active and record_type = 'WEIGHT_REPS'"
                                + " and weight_type = 'EXTERNAL'",
                        Long.class);
        routine = routines.create(A, command("상체")).getId();
        schedule = schedules.create(A, routine, today()).getId();
    }

    private RoutineCommand command(String name) {
        return new RoutineCommand(
                name,
                List.of(
                        new ExerciseInput(
                                null,
                                exercise,
                                90,
                                List.of(new GoalInput(new BigDecimal("60"), 8, null)))));
    }

    private WorkoutRecordData record(String weight, boolean scheduled) {
        String name =
                jdbc.queryForObject(
                        "select name_ko from exercise where id = ?", String.class, exercise);
        WorkoutRecordValues target = new WorkoutRecordValues(new BigDecimal("60"), 8, null);
        WorkoutRecordValues done = new WorkoutRecordValues(new BigDecimal(weight), 8, null);
        LocalDateTime start = end.minusHours(1);
        return new WorkoutRecordData(
                routine,
                scheduled ? schedule : null,
                scheduled ? today() : null,
                "상체",
                start,
                end,
                List.of(
                        new ExerciseData(
                                1,
                                null,
                                exercise,
                                name,
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                90,
                                false,
                                List.of(
                                        new SetData(
                                                1,
                                                null,
                                                target,
                                                null,
                                                WorkoutRecordSetStatus.PENDING,
                                                null)))),
                List.of(
                        new ExerciseData(
                                1,
                                1,
                                exercise,
                                name,
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                90,
                                false,
                                List.of(
                                        new SetData(
                                                1,
                                                1,
                                                target,
                                                done,
                                                WorkoutRecordSetStatus.COMPLETED,
                                                start.plusMinutes(10))))));
    }

    private Action store(String name, UUID id, String weight, boolean scheduled) {
        WorkoutRecordData data = record(weight, scheduled);
        return act(name, () -> sessions.store(A, id, data));
    }

    @Test
    void storeTwice() {
        seed();
        UUID same = UUID.randomUUID();
        explore("운동 저장 × 같은 저장", store("저장", same, "60", true), store("저장", same, "60", true));
        explore(
                "운동 저장 × 같은 UUID의 다른 내용",
                store("저장", same, "60", false),
                store("다른 내용", same, "70", false));
    }

    @Test
    void personalRecords() {
        seed();
        explore(
                "첫 운동 60kg × 첫 운동 70kg",
                store("60kg", UUID.randomUUID(), "60", false),
                store("70kg", UUID.randomUUID(), "70", false));
        sessions.store(A, UUID.randomUUID(), record("50", false));
        explore(
                "기준 뒤 운동 60kg × 70kg",
                store("60kg", UUID.randomUUID(), "60", false),
                store("70kg", UUID.randomUUID(), "70", false));
    }

    @Test
    void sameSchedule() {
        seed();
        explore(
                "한 일정에 운동 저장 × 다른 운동 저장",
                store("저장1", UUID.randomUUID(), "60", true),
                store("저장2", UUID.randomUUID(), "70", true));
    }

    @Test
    void storeAndSchedule() {
        seed();
        LocalDate tomorrow = today().plusDays(1);
        explore(
                "운동 저장 × 일정 삭제",
                store("저장", UUID.randomUUID(), "60", true),
                act("일정 삭제", () -> schedules.delete(A, schedule)));
        explore(
                "운동 저장 × 일정 이동",
                store("저장", UUID.randomUUID(), "60", true),
                act("일정 이동", () -> schedules.move(A, schedule, tomorrow)));
    }

    @Test
    void storeAndRoutine() {
        seed();
        explore(
                "운동 저장 × 루틴 삭제",
                store("저장", UUID.randomUUID(), "60", true),
                act("루틴 삭제", () -> routines.delete(A, routine)));
    }

    @Test
    void storeAndDelete() {
        seed();
        UUID id = UUID.randomUUID();
        sessions.store(A, id, record("60", true));
        Action delete = act("운동 삭제", () -> sessions.delete(A, id));
        explore("운동 삭제 × 같은 삭제", delete, delete);
        explore("운동 삭제 × 같은 운동 재전송", delete, store("재전송", id, "60", true));
        explore("운동 삭제 × 새 운동 저장", delete, store("저장", UUID.randomUUID(), "70", false));
    }

    @Test
    void routineAndSchedule() {
        seed();
        LocalDate tomorrow = today().plusDays(1);
        Action deleteRoutine = act("루틴 삭제", () -> routines.delete(A, routine));
        Action create = act("일정 추가", () -> schedules.create(A, routine, tomorrow));
        explore("루틴 삭제 × 일정 추가", deleteRoutine, create);
        explore(
                "루틴 삭제 × 일정 이동",
                deleteRoutine,
                act("일정 이동", () -> schedules.move(A, schedule, tomorrow)));
        explore("루틴 삭제 × 루틴 삭제", deleteRoutine, deleteRoutine);
        explore(
                "일정 이동 × 일정 삭제",
                act("일정 이동", () -> schedules.move(A, schedule, tomorrow)),
                act("일정 삭제", () -> schedules.delete(A, schedule)));
    }

    @Test
    void routineEdits() {
        seed();
        Action first = act("루틴 수정1", () -> routines.replace(A, routine, command("하나")));
        Action second = act("루틴 수정2", () -> routines.replace(A, routine, command("둘")));
        explore("루틴 수정 × 루틴 수정", first, second);
        explore("루틴 수정 × 루틴 삭제", first, act("루틴 삭제", () -> routines.delete(A, routine)));
    }

    @Test
    void withdrawal() {
        seed();
        Action withdraw = act("탈퇴", () -> withdrawer.withdraw(A));
        explore("운동 저장 × 탈퇴", store("저장", UUID.randomUUID(), "60", true), withdraw);
        explore("루틴 만들기 × 탈퇴", act("루틴", () -> routines.create(A, command("새"))), withdraw);
        explore(
                "일정 추가 × 탈퇴",
                act("일정 추가", () -> schedules.create(A, routine, today().plusDays(1))),
                withdraw);
    }

    @Test
    void badgesAndWeeklyGoal() {
        seed();
        weeklyGoals.set(A, 1);
        // 첫 주 기준 1회를 채우는 운동 하나와, 다음 운동 하나의 이벤트를 남긴다
        sessions.store(A, UUID.randomUUID(), record("60", false));
        sessions.store(A, UUID.randomUUID(), record("70", false));
        keepPending = true;
        List<Long> badge =
                jdbc.queryForList(
                        "select id from event_publication where processed_at is null and handler_id ="
                                + " 'growth.badge-award-on-workout-completed' order by id",
                        Long.class);
        List<Long> judge =
                jdbc.queryForList(
                        "select id from event_publication where processed_at is null and handler_id ="
                                + " 'coaching.judge-week-on-workout-completed' order by id",
                        Long.class);
        explore(
                "운동 뱃지 이벤트 × 같은 이벤트",
                act("뱃지", () -> pump.deliver(List.of(badge.get(0)), 1)),
                act("뱃지", () -> pump.deliver(List.of(badge.get(0)), 1)));
        explore(
                "운동 뱃지 이벤트 × 다음 운동의 이벤트",
                act("뱃지1", () -> pump.deliver(List.of(badge.get(0)), 1)),
                act("뱃지2", () -> pump.deliver(List.of(badge.get(1)), 1)));
        explore(
                "주간 판정 이벤트 × 다음 운동의 판정",
                act("판정1", () -> pump.deliver(List.of(judge.get(0)), 1)),
                act("판정2", () -> pump.deliver(List.of(judge.get(1)), 1)));
        explore(
                "주간 판정 이벤트 × 운동 뱃지 이벤트",
                act("판정", () -> pump.deliver(List.of(judge.get(0)), 1)),
                act("뱃지", () -> pump.deliver(List.of(badge.get(0)), 1)));
        explore(
                "운동 뱃지 이벤트 × 탈퇴",
                act("뱃지", () -> pump.deliver(List.of(badge.get(0)), 1)),
                act("탈퇴", () -> withdrawer.withdraw(A)));
        explore(
                "주간 판정 이벤트 × 탈퇴",
                act("판정", () -> pump.deliver(List.of(judge.get(0)), 1)),
                act("탈퇴", () -> withdrawer.withdraw(A)));
    }
}
