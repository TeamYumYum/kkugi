package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class WorkoutScheduleCompletionPersistenceTest extends WorkoutScheduleFixtures {
    @Test
    void preservesOfflineCompletionAfterRoutineDeletion() {
        var schedule = reserve();
        var content = scheduled(schedule);
        routineService.delete(OWNER, routineId);
        var result = sessions.store(OWNER, UUID.randomUUID(), content);
        assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        assertThat(result.content()).isEqualTo(content);
        assertThat(count("routine_schedule")).isZero();
        assertThat(count("workout_record")).isEqualTo(1);
    }

    @Test
    void rejectsSecondCompletion() {
        var schedule = reserve();
        var content = scheduled(schedule);
        var first = sessions.store(OWNER, UUID.randomUUID(), content);
        var next = UUID.randomUUID();
        error(
                () -> sessions.store(OWNER, next, content),
                ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED);
        assertThat(count("workout_session")).isEqualTo(1);
        assertThat(count("workout_record")).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from workout_session where client_uuid=?",
                                Long.class,
                                next.toString()))
                .isZero();
        assertThat(queries.find(OWNER, schedule.getId()).getCompletedSessionId())
                .isEqualTo(first.sessionId());
    }

    @Test
    void preservesReplayPrecedence() {
        var schedule = reserve();
        var content = scheduled(schedule);
        var uuid = UUID.randomUUID();
        sessions.store(OWNER, uuid, content);
        assertThat(sessions.store(OWNER, uuid, content).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        assertThat(
                        sessions.store(
                                        OWNER,
                                        uuid,
                                        scheduled(schedule.getId(), routineId, TODAY.plusDays(1)))
                                .status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
        var other = sessions.store(OWNER + 1, uuid, content);
        assertThat(other.status()).isEqualTo(WorkoutSessionStoreResult.Status.OWNER_MISMATCH);
        assertThat(other.sessionId()).isNull();
        assertThat(other.content()).isNull();
        sessions.delete(OWNER, uuid);
        assertThat(sessions.store(OWNER, uuid, content).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.DELETED);
    }

    @Test
    void storesWithoutForeignOrMissingLink() {
        var own = reserve();
        var missing = scheduled(Long.MAX_VALUE, routineId, TODAY);
        assertThat(sessions.store(OWNER, UUID.randomUUID(), missing).content()).isEqualTo(missing);
        var foreign = scheduled(own);
        assertThat(sessions.store(OWNER + 1, UUID.randomUUID(), foreign).content())
                .isEqualTo(foreign);
        assertThat(queries.find(OWNER, own.getId()).getCompletedSessionId()).isNull();
        var mismatched = scheduled(own.getId(), Long.MAX_VALUE, TODAY);
        var result = sessions.store(OWNER, UUID.randomUUID(), mismatched);
        assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        assertThat(result.content()).isEqualTo(mismatched);
        assertThat(queries.find(OWNER, own.getId()).getCompletedSessionId())
                .isEqualTo(result.sessionId());
        // 타인의 완료된 일정도 자기 업로드의 충돌 원인으로 사용하지 않는다.
        assertThat(sessions.store(OWNER + 1, UUID.randomUUID(), foreign).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        assertThat(queries.find(OWNER, own.getId()).getCompletedSessionId())
                .isEqualTo(result.sessionId());
    }

    @Test
    void retainsClaimAfterRecordDeletion() {
        var schedule = reserve();
        var uuid = UUID.randomUUID();
        var content = scheduled(schedule);
        long id = sessions.store(OWNER, uuid, content).sessionId();
        assertThat(sessions.delete(OWNER, uuid).status())
                .isEqualTo(WorkoutSessionDeleteResult.Status.DELETED);
        assertThat(count("workout_record")).isZero();
        assertThat(queries.find(OWNER, schedule.getId()).getCompletedSessionId()).isEqualTo(id);
        assertThat(sessions.store(OWNER, uuid, content).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.DELETED);
        error(
                () -> sessions.store(OWNER, UUID.randomUUID(), content),
                ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED);
        routineService.delete(OWNER, routineId);
        assertThat(queries.find(OWNER, schedule.getId()).getRoutineId()).isNull();
        assertThat(count("workout_session")).isEqualTo(1);
    }

    @Test
    void rollsBackFailedLink() {
        var schedule = reserve();
        var uuid = UUID.randomUUID();
        var delegate =
                mockingDetails(scheduleRepository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(
                        call -> {
                            delegate.answer(call);
                            assertThat(count("workout_record")).isEqualTo(1);
                            assertThat(
                                            jdbc.queryForObject(
                                                    "select completed_session_id from routine_schedule where id=?",
                                                    Long.class,
                                                    schedule.getId()))
                                    .isNotNull();
                            throw new DataIntegrityViolationException("schedule link failure");
                        })
                .when(scheduleRepository)
                .flush();
        assertThatThrownBy(() -> sessions.store(OWNER, uuid, scheduled(schedule)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("schedule link failure");
        tx.executeWithoutResult(
                s -> {
                    for (var table :
                            java.util.List.of(
                                    "workout_session",
                                    "workout_record",
                                    "workout_record_exercise",
                                    "workout_record_set")) {
                        assertThat(count(table)).as(table).isZero();
                    }
                    assertThat(
                                    scheduleRepository
                                            .findById(schedule.getId())
                                            .orElseThrow()
                                            .getCompletedSessionId())
                            .isNull();
                });
    }

    @Test
    void serializesDifferentUuidCompletions() throws Exception {
        var schedule = reserve();
        var content = scheduled(schedule);
        try (var executor = Executors.newFixedThreadPool(2)) {
            // 일정 잠금을 먼저 쥐어 두 저장이 모두 시작한 뒤에야 끝나게 한다
            List<Future<Object>> pending =
                    tx.execute(
                            s -> {
                                scheduleRepository
                                        .findOwnedForUpdate(schedule.getId(), OWNER)
                                        .orElseThrow();
                                Callable<Object> save =
                                        () -> {
                                            try {
                                                return sessions.store(
                                                                OWNER, UUID.randomUUID(), content)
                                                        .status();
                                            } catch (BusinessException e) {
                                                return e.getErrorCode();
                                            }
                                        };
                                var futures = List.of(executor.submit(save), executor.submit(save));
                                for (var future : futures) {
                                    assertThatThrownBy(() -> future.get(200, TimeUnit.MILLISECONDS))
                                            .isInstanceOf(TimeoutException.class);
                                }
                                return futures;
                            });
            assertThat(
                            List.of(
                                    pending.get(0).get(10, TimeUnit.SECONDS),
                                    pending.get(1).get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(
                            WorkoutSessionStoreResult.Status.CREATED,
                            ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED);
        }
        assertThat(count("workout_session")).isEqualTo(1);
        assertThat(count("workout_record")).isEqualTo(1);
        assertThat(queries.find(OWNER, schedule.getId()).getCompletedSessionId()).isNotNull();
    }

    @Test
    void keepsSnapshotWhenScheduleMoved() {
        var schedule = reserve();
        var content = scheduled(schedule.getId(), routineId, TODAY.minusDays(1));
        schedules.move(OWNER, schedule.getId(), TODAY.plusDays(1));
        var result = sessions.store(OWNER, UUID.randomUUID(), content);
        assertThat(result.content().scheduledDateSnapshot())
                .isEqualTo(java.time.LocalDate.of(2026, 10, 20));
        assertThat(queries.find(OWNER, schedule.getId()).getScheduledDate())
                .isEqualTo(java.time.LocalDate.of(2026, 10, 22));
        error(
                () -> schedules.move(OWNER, schedule.getId(), TODAY),
                ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED);
    }
}
