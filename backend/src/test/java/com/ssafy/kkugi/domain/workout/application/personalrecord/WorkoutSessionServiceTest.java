package com.ssafy.kkugi.domain.workout.application.personalrecord;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionStoreResult;
import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.domain.workout.presentation.WorkoutSessionUploadResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(properties = "logging.level.org.springframework.jdbc.core.JdbcTemplate=DEBUG")
class WorkoutSessionServiceTest {
    private static final long MEMBER = 562_001L;
    @Autowired private WorkoutSessionService service;
    @Autowired private ExerciseRepository exercises;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private PersonalRecordRepository sessions;
    private long exerciseId;

    @BeforeEach
    void setUp() {
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        "pr562",
                                        "벤치프레스",
                                        "Bench",
                                        BodyPart.CHEST,
                                        Equipment.DUMBBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from personal_record where member_id = ?", MEMBER);
        jdbc.update(
                "delete from workout_record_set where record_exercise_id in"
                        + " (select e.id from workout_record_exercise e join workout_record r on r.id = e.record_id"
                        + " join workout_session s on s.id = r.session_id where s.member_id = ?)",
                MEMBER);
        jdbc.update(
                "delete from workout_record_exercise where record_id in"
                        + " (select r.id from workout_record r join workout_session s on s.id = r.session_id where s.member_id = ?)",
                MEMBER);
        jdbc.update(
                "delete from workout_record where session_id in"
                        + " (select id from workout_session where member_id = ?)",
                MEMBER);
        jdbc.update("delete from workout_session where member_id = ?", MEMBER);
        exercises.deleteById(exerciseId);
    }

    @Test
    void storesBaselineThenReturnsOnlyInsertedRecords() {
        var baseline = service.store(MEMBER, UUID.randomUUID(), performed("60"));
        assertThat(baseline.newRecords()).isEmpty();
        assertThat(count()).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select kind from personal_record where member_id = ?",
                                String.class,
                                MEMBER))
                .isEqualTo("BASELINE");

        // 여러 세트가 있어도 이전 최고 무게 조회는 한 번이다.
        clearInvocations(sessions);
        var uuid = UUID.randomUUID();
        var weights = new String[40];
        java.util.Arrays.fill(weights, "60");
        weights[0] = "62.5";
        weights[1] = "65";
        var result = service.store(MEMBER, uuid, performed(weights));
        assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        assertThat(result.newRecords())
                .extracting(
                        WorkoutSessionStoreResult.NewRecord::exerciseId,
                        WorkoutSessionStoreResult.NewRecord::exerciseName,
                        WorkoutSessionStoreResult.NewRecord::reps,
                        WorkoutSessionStoreResult.NewRecord::weightKg)
                .containsExactly(tuple(exerciseId, "벤치프레스", 10, new BigDecimal("65.00")));
        assertThat(count()).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "select session_id from personal_record where member_id = ? and kind = 'RECORD'",
                                Long.class,
                                MEMBER))
                .isEqualTo(result.sessionId());
        assertThat(
                        jdbc.queryForObject(
                                "select achieved_at from personal_record where member_id = ? and kind = 'RECORD'",
                                java.time.LocalDateTime.class,
                                MEMBER))
                .isEqualTo(START.plusMinutes(2));
        assertThat(WorkoutSessionUploadResponse.from(result, uuid, 0L, List.of()).newRecords())
                .singleElement()
                .satisfies(r -> assertThat(r.weightKg()).isEqualByComparingTo("65"));
        verify(sessions, times(1)).findHighestWeights(eq(MEMBER), anyList());
    }

    @Test
    void replayDoesNotJudgeAgain() {
        service.store(MEMBER, UUID.randomUUID(), performed("60"));
        var uuid = UUID.randomUUID();
        service.store(MEMBER, uuid, performed("65"));
        clearInvocations(sessions);
        var replay = service.store(MEMBER, uuid, performed("65"));
        assertThat(replay.status()).isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        assertThat(replay.newRecords()).isEmpty();
        assertThat(count()).isEqualTo(2);
        verify(sessions, never()).findHighestWeights(anyLong(), anyList());
    }

    @Test
    void conflictDoesNotJudgeAgain() {
        var uuid = UUID.randomUUID();
        service.store(MEMBER, uuid, performed("60"));
        clearInvocations(sessions);
        var conflict = service.store(MEMBER, uuid, performed("65"));
        assertThat(conflict.status()).isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
        assertThat(conflict.newRecords()).isEmpty();
        assertThat(count()).isEqualTo(1);
        assertThat(service.store(MEMBER + 1, uuid, performed("65")).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.OWNER_MISMATCH);
        service.delete(MEMBER, uuid);
        assertThat(service.store(MEMBER, uuid, performed("65")).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.DELETED);
        assertThat(count()).isEqualTo(1);
        verify(sessions, never()).findHighestWeights(anyLong(), anyList());
    }

    @Test
    void concurrentSameWeightCommitsBothSessionsAndOneRecord() throws Exception {
        service.store(MEMBER, UUID.randomUUID(), performed("60"));
        var barrier = new CyclicBarrier(2);
        // 두 요청이 같은 이전 최고값을 읽은 순서를 고정한다. 실제 INSERT와 유일 제약은 DB가 처리한다.
        doAnswer(
                        invocation -> {
                            barrier.await(20, TimeUnit.SECONDS);
                            return List.of(
                                    new PersonalRecordJudge.Best(
                                            new PersonalRecordJudge.Key(exerciseId, 10),
                                            new BigDecimal("60")));
                        })
                .when(sessions)
                .findHighestWeights(eq(MEMBER), anyList());
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first =
                    executor.submit(
                            () -> service.store(MEMBER, UUID.randomUUID(), performed("65")));
            var second =
                    executor.submit(
                            () -> service.store(MEMBER, UUID.randomUUID(), performed("65")));
            var a = first.get(30, TimeUnit.SECONDS);
            var b = second.get(30, TimeUnit.SECONDS);
            assertThat(a.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
            assertThat(b.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
            assertThat(a.newRecords().size() + b.newRecords().size()).isEqualTo(1);
        }
        assertThat(count()).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from personal_record where member_id = ? and weight_kg = 65",
                                Integer.class,
                                MEMBER))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from workout_session where member_id = ?",
                                Integer.class,
                                MEMBER))
                .isEqualTo(3);
    }

    private int count() {
        return jdbc.queryForObject(
                "select count(*) from personal_record where member_id = ?", Integer.class, MEMBER);
    }

    private WorkoutRecordData performed(String... weights) {
        var sets = new java.util.ArrayList<WorkoutRecordData.SetData>();
        for (int i = 0; i < weights.length; i++) {
            sets.add(
                    new WorkoutRecordData.SetData(
                            i + 1,
                            null,
                            weight("100", 12),
                            weight(weights[i], 10),
                            WorkoutRecordSetStatus.COMPLETED,
                            START.plusMinutes(i + 1)));
        }
        return new WorkoutRecordData(
                null,
                null,
                null,
                null,
                START,
                END,
                List.of(),
                List.of(
                        new WorkoutRecordData.ExerciseData(
                                1,
                                null,
                                exerciseId,
                                "벤치프레스",
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                90,
                                false,
                                sets)));
    }
}
