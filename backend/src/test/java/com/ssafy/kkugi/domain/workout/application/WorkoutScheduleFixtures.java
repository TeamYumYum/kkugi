package com.ssafy.kkugi.domain.workout.application;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
abstract class WorkoutScheduleFixtures {
    static final long OWNER = 118L;
    static final LocalDate TODAY = LocalDate.of(2026, 10, 21);
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-21T03:00:00Z"), ZoneOffset.UTC);
    private static final AtomicInteger SOURCE = new AtomicInteger();
    @Autowired WorkoutScheduleService schedules;
    @Autowired WorkoutScheduleQueryService queries;
    @Autowired RoutineService routineService;
    @Autowired RoutineQueryService routineQueries;
    @Autowired WorkoutSessionService sessions;
    @Autowired ExerciseRepository exercises;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean WorkoutScheduleRepository scheduleRepository;
    @MockitoSpyBean RoutineRepository routineRepository;
    TransactionTemplate tx;
    long exerciseId;
    long routineId;

    @BeforeEach
    void prepareSchedule() {
        tx = new TransactionTemplate(transactions);
        clearScheduleData();
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        "s118-" + SOURCE.incrementAndGet(),
                                        "벤치",
                                        "Bench",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
        routineId = routineService.create(OWNER, command(null, "60")).getId();
    }

    @AfterEach
    void clearScheduleData() {
        for (var table :
                List.of(
                        "routine_schedule",
                        "workout_record_set",
                        "workout_record_exercise",
                        "workout_record",
                        "workout_session",
                        "routine_set_target",
                        "routine_exercise",
                        "routine")) {
            jdbc.update("delete from " + table);
        }
    }

    RoutineCommand command(Long itemId, String kg) {
        return new RoutineCommand(
                "상체",
                List.of(
                        new Routine.ExerciseInput(
                                itemId,
                                exerciseId,
                                90,
                                List.of(
                                        new Routine.GoalInput(
                                                new java.math.BigDecimal(kg), 8, null)))));
    }

    WorkoutSchedule reserve() {
        return reserve(TODAY);
    }

    WorkoutSchedule reserve(LocalDate date) {
        var fixed = new WorkoutScheduleService(routineRepository, scheduleRepository, CLOCK);
        return tx.execute(status -> fixed.create(OWNER, routineId, date));
    }

    WorkoutRecordData scheduled(WorkoutSchedule schedule) {
        return scheduled(schedule.getId(), routineId, schedule.getScheduledDate());
    }

    WorkoutRecordData scheduled(long scheduleId, long sourceRoutineId, LocalDate date) {
        var base = data(exerciseId);
        return new WorkoutRecordData(
                sourceRoutineId,
                scheduleId,
                date,
                "시작 당시 상체",
                base.startedAt(),
                base.endedAt(),
                base.startComposition(),
                base.performedComposition());
    }

    long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    void error(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
