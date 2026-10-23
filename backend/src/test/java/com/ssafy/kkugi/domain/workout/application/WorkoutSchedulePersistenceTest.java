package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class WorkoutSchedulePersistenceTest extends WorkoutScheduleFixtures {
    @Test
    void allowsMultipleSchedulesOnSameDate() {
        var first = reserve();
        var second = reserve();
        assertThat(second.getId()).isNotEqualTo(first.getId());
        assertThat(queries.findByDate(OWNER, TODAY))
                .extracting(WorkoutSchedule::getId)
                .containsExactly(first.getId(), second.getId());
        assertThat(queries.find(OWNER, first.getId()).getScheduledDate()).isEqualTo(TODAY);
    }

    @Test
    void keepsMissedDateAndMovesPastSchedule() {
        var schedule = reserve();
        var later =
                new WorkoutScheduleService(
                        routineRepository,
                        scheduleRepository,
                        java.time.Clock.offset(CLOCK, java.time.Duration.ofDays(2)));
        assertThat(queries.find(OWNER, schedule.getId()).getScheduledDate()).isEqualTo(TODAY);
        tx.executeWithoutResult(
                s -> later.move(OWNER, schedule.getId(), LocalDate.of(2026, 10, 20)));
        assertThat(queries.find(OWNER, schedule.getId()).getScheduledDate())
                .isEqualTo(LocalDate.of(2026, 10, 20));
        error(
                () -> tx.execute(s -> later.create(OWNER, routineId, TODAY)),
                ErrorCode.WORKOUT_SCHEDULE_INVALID);
    }

    @Test
    void referencesLatestRoutine() {
        var schedule = reserve();
        var itemId = routineQueries.get(OWNER, routineId).getExercises().getFirst().getId();
        routineService.replace(OWNER, routineId, command(itemId, "65"));
        var read = queries.find(OWNER, schedule.getId());
        assertThat(read.getRoutineId()).isEqualTo(routineId);
        assertThat(read.getScheduledDate()).isEqualTo(TODAY);
        assertThat(
                        routineQueries
                                .get(OWNER, read.getRoutineId())
                                .getExercises()
                                .getFirst()
                                .getTargets()
                                .getFirst()
                                .getGoal()
                                .getTargetWeightKg())
                .isEqualByComparingTo("65");
    }

    @Test
    void hidesOtherMembersSchedules() {
        var schedule = reserve();
        error(
                () -> schedules.create(OWNER + 1, routineId, TODAY),
                ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(
                () -> queries.find(OWNER + 1, schedule.getId()),
                ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND);
        error(
                () -> schedules.move(OWNER + 1, schedule.getId(), TODAY),
                ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND);
        error(() -> queries.find(OWNER, Long.MAX_VALUE), ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND);
        assertThat(queries.findByDate(OWNER + 1, TODAY)).isEmpty();
        assertThat(queries.find(OWNER, schedule.getId()).getScheduledDate()).isEqualTo(TODAY);
    }

    @Test
    void removesUnlinkedSchedulesOnRoutineDelete() {
        var first = reserve();
        var second = reserve();
        var completed = reserve();
        var uuid = UUID.randomUUID();
        var content = scheduled(completed);
        var result = sessions.store(OWNER, uuid, content);
        routineService.delete(OWNER, routineId);
        assertThat(count("routine")).isZero();
        assertThat(count("routine_exercise")).isZero();
        assertThat(count("routine_set_target")).isZero();
        error(() -> queries.find(OWNER, first.getId()), ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND);
        error(() -> queries.find(OWNER, second.getId()), ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND);
        var read = queries.find(OWNER, completed.getId());
        assertThat(read.getRoutineId()).isNull();
        assertThat(read.getCompletedSessionId()).isEqualTo(result.sessionId());
        assertThat(queries.findByDate(OWNER, TODAY)).hasSize(1);
        assertThat(sessions.store(OWNER, uuid, content).content()).isEqualTo(content);
    }

    @Test
    void rollsBackRoutineAndScheduleRemoval() {
        var unlinked = reserve();
        var completed = reserve();
        sessions.store(OWNER, UUID.randomUUID(), scheduled(completed));
        var delegate =
                mockingDetails(routineRepository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(
                        call -> {
                            var result = delegate.answer(call);
                            routineRepository.flush();
                            assertThat(count("routine")).isZero();
                            assertThat(count("routine_schedule")).isEqualTo(1);
                            throw new DataIntegrityViolationException("routine delete failure");
                        })
                .when(routineRepository)
                .delete(any(Routine.class));
        errorDelete();
        tx.executeWithoutResult(
                s -> {
                    assertThat(count("routine")).isEqualTo(1);
                    assertThat(count("routine_exercise")).isEqualTo(1);
                    assertThat(count("routine_set_target")).isEqualTo(1);
                    assertThat(
                                    scheduleRepository
                                            .findById(unlinked.getId())
                                            .orElseThrow()
                                            .getRoutineId())
                            .isEqualTo(routineId);
                    assertThat(
                                    scheduleRepository
                                            .findById(completed.getId())
                                            .orElseThrow()
                                            .getRoutineId())
                            .isEqualTo(routineId);
                });
    }

    private void errorDelete() {
        assertThatThrownBy(() -> routineService.delete(OWNER, routineId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("routine delete failure");
    }

    @Test
    void serializesCreateAndRoutineDelete() throws Exception {
        var started = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending =
                    tx.execute(
                            s -> {
                                routineRepository
                                        .findOwnedForUpdate(routineId, OWNER)
                                        .orElseThrow();
                                var future =
                                        executor.submit(
                                                () -> {
                                                    started.countDown();
                                                    error(
                                                            () -> reserve(),
                                                            ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
                                                });
                                await(started);
                                assertThatThrownBy(() -> future.get(200, TimeUnit.MILLISECONDS))
                                        .isInstanceOf(TimeoutException.class);
                                routineService.delete(OWNER, routineId);
                                return future;
                            });
            pending.get(10, TimeUnit.SECONDS);
        }
        assertThat(count("routine_schedule")).isZero();
        assertThat(count("routine")).isZero();
    }

    @Test
    void serializesDeleteAfterCreation() throws Exception {
        var started = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending =
                    tx.execute(
                            s -> {
                                reserve();
                                var future =
                                        executor.submit(
                                                () -> {
                                                    started.countDown();
                                                    routineService.delete(OWNER, routineId);
                                                });
                                await(started);
                                assertThatThrownBy(() -> future.get(200, TimeUnit.MILLISECONDS))
                                        .isInstanceOf(TimeoutException.class);
                                return future;
                            });
            pending.get(10, TimeUnit.SECONDS);
        }
        assertThat(count("routine_schedule")).isZero();
        assertThat(count("routine")).isZero();
    }

    @Test
    void enforcesSupportedJpaConstraints() {
        var first = reserve();
        var second = reserve();
        long sessionId = sessions.store(OWNER, UUID.randomUUID(), scheduled(first)).sessionId();
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "update routine_schedule set completed_session_id=? where id=?",
                                        sessionId,
                                        second.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(queries.find(OWNER, second.getId()).getCompletedSessionId()).isNull();
    }
}
