package com.ssafy.kkugi.domain.workout.application;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.reset;

import com.ssafy.kkugi.domain.workout.model.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class WorkoutSessionPersistenceTest {
    private static final AtomicInteger SOURCE = new AtomicInteger();
    @Autowired WorkoutSessionService service;
    @Autowired ExerciseRepository exercises;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean WorkoutSessionRepository repository;
    private long exerciseId;

    @BeforeEach
    void prepare() {
        jdbc.update("delete from workout_record_set");
        jdbc.update("delete from workout_record_exercise");
        jdbc.update("delete from workout_record");
        jdbc.update("delete from workout_session");
        exerciseId =
                exercises
                        .saveAndFlush(
                                new Exercise(
                                        "w" + SOURCE.incrementAndGet(),
                                        "벤치프레스",
                                        "Bench",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        false,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
    }

    @Test
    void roundTripsCompleteRecord() {
        var base = dataWithChangedTarget(exerciseId);
        var performed = new ArrayList<>(base.performedComposition());
        performed.add(
                new WorkoutRecordData.ExerciseData(
                        2,
                        null,
                        exerciseId,
                        "횟수 운동",
                        ExerciseRecordType.REPS,
                        ExerciseWeightType.NONE,
                        0,
                        false,
                        List.of(
                                new WorkoutRecordData.SetData(
                                        1,
                                        null,
                                        new WorkoutRecordValues(null, 10, null),
                                        new WorkoutRecordValues(null, 9, null),
                                        WorkoutRecordSetStatus.COMPLETED,
                                        END))));
        performed.add(
                new WorkoutRecordData.ExerciseData(
                        3,
                        null,
                        exerciseId,
                        "시간 운동",
                        ExerciseRecordType.DURATION,
                        ExerciseWeightType.NONE,
                        3600,
                        true,
                        List.of(
                                new WorkoutRecordData.SetData(
                                        1,
                                        null,
                                        new WorkoutRecordValues(null, null, 60),
                                        new WorkoutRecordValues(null, null, 30),
                                        WorkoutRecordSetStatus.COMPLETED,
                                        END),
                                new WorkoutRecordData.SetData(
                                        2,
                                        null,
                                        new WorkoutRecordValues(null, null, 60),
                                        null,
                                        WorkoutRecordSetStatus.SKIPPED,
                                        null))));
        performed.add(
                new WorkoutRecordData.ExerciseData(
                        4,
                        null,
                        exerciseId,
                        "건너뛴 종목",
                        ExerciseRecordType.REPS,
                        ExerciseWeightType.NONE,
                        90,
                        true,
                        List.of()));
        var input = change(base, START.withNano(123456000), END.withNano(123456000), performed);
        var uuid = UUID.randomUUID();
        assertThat(service.store(1, uuid, input).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        var replay = service.store(1, uuid, input);
        assertThat(replay.content()).isEqualTo(input);
        assertThat(replay.content().startComposition().getFirst().sets().getFirst().target())
                .isEqualTo(weight("60", 8));
        assertThat(replay.content().performedComposition().getFirst().sets().getFirst().target())
                .isEqualTo(weight("55", 8));
        assertThat(replay.content().performedComposition().getFirst().sets().getFirst().actual())
                .isEqualTo(weight("55", 7));
        assertThat(count("workout_session")).isEqualTo(1);
        assertThat(count("workout_record_exercise")).isEqualTo(5);
        assertThat(
                        jdbc.queryForObject(
                                        "select started_at from workout_record",
                                        java.sql.Timestamp.class)
                                .toLocalDateTime())
                .isEqualTo(input.startedAt());
    }

    @Test
    void replaysSameContentWithoutWrite() {
        var uuid = UUID.randomUUID();
        var created = service.store(1, uuid, data(exerciseId));
        var before = jdbc.queryForMap("select * from workout_session");
        var replay = service.store(1, uuid, data(exerciseId));
        assertThat(replay.status()).isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        assertThat(replay.sessionId()).isEqualTo(created.sessionId());
        assertThat(jdbc.queryForMap("select * from workout_session")).isEqualTo(before);
        assertThat(count("workout_record_set")).isEqualTo(2);
    }

    @Test
    void detectsEveryContentDifference() {
        var uuid = UUID.randomUUID();
        var original = data(exerciseId);
        service.store(1, uuid, original);
        var variations = new ArrayList<WorkoutRecordData>();
        variations.add(
                new WorkoutRecordData(
                        100L,
                        null,
                        null,
                        "상체",
                        START,
                        END,
                        original.startComposition(),
                        original.performedComposition()));
        variations.add(
                new WorkoutRecordData(
                        99L,
                        20L,
                        START.toLocalDate(),
                        "상체",
                        START,
                        END,
                        original.startComposition(),
                        original.performedComposition()));
        variations.add(
                new WorkoutRecordData(
                        99L,
                        null,
                        null,
                        "다른 이름",
                        START,
                        END,
                        original.startComposition(),
                        original.performedComposition()));
        variations.add(
                change(original, START.minusSeconds(1), END, original.performedComposition()));
        variations.add(
                change(original, START, END.plusSeconds(1), original.performedComposition()));
        variations.add(
                new WorkoutRecordData(
                        99L,
                        null,
                        null,
                        "상체",
                        START,
                        END,
                        List.of(),
                        original.performedComposition()));
        var e = original.performedComposition().getFirst();
        variations.add(
                change(
                        original,
                        START,
                        END,
                        List.of(
                                new WorkoutRecordData.ExerciseData(
                                        2,
                                        1,
                                        exerciseId,
                                        e.exerciseName(),
                                        e.recordType(),
                                        e.weightType(),
                                        90,
                                        false,
                                        e.sets()))));
        variations.add(
                change(
                        original,
                        START,
                        END,
                        List.of(
                                new WorkoutRecordData.ExerciseData(
                                        1,
                                        1,
                                        exerciseId,
                                        "다른 종목 이름",
                                        e.recordType(),
                                        e.weightType(),
                                        0,
                                        false,
                                        e.sets()))));
        for (var set :
                List.of(
                        new WorkoutRecordData.SetData(
                                1,
                                1,
                                weight("61", 8),
                                weight("55", 7),
                                WorkoutRecordSetStatus.COMPLETED,
                                START.plusMinutes(30)),
                        new WorkoutRecordData.SetData(
                                1,
                                1,
                                weight("60", 8),
                                weight("56", 7),
                                WorkoutRecordSetStatus.COMPLETED,
                                START.plusMinutes(30)),
                        new WorkoutRecordData.SetData(
                                1,
                                1,
                                weight("60", 8),
                                weight("55", 7),
                                WorkoutRecordSetStatus.COMPLETED,
                                START.plusMinutes(31)),
                        new WorkoutRecordData.SetData(
                                1,
                                1,
                                weight("60", 8),
                                null,
                                WorkoutRecordSetStatus.SKIPPED,
                                null))) {
            variations.add(
                    change(
                            original,
                            START,
                            END,
                            List.of(exercise(exerciseId, 1, List.of(set), false))));
        }
        for (var changed : variations) {
            assertThat(service.store(1, uuid, changed).status())
                    .isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
            assertThat(service.store(1, uuid, original).content()).isEqualTo(original);
        }
    }

    @Test
    void normalizesEquivalentValues() {
        var uuid = UUID.randomUUID();
        var input = data(exerciseId);
        service.store(1, uuid, input);
        var equivalent =
                change(
                        input,
                        WorkoutRecordData.seoul(OffsetDateTime.parse("2026-10-20T09:00:00Z")),
                        WorkoutRecordData.seoul(OffsetDateTime.parse("2026-10-20T19:00:00+09:00")),
                        input.performedComposition());
        assertThat(service.store(1, uuid, equivalent).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        var values = new WorkoutRecordValues(new BigDecimal("60.00"), 8, null);
        assertThat(values).isEqualTo(weight("60", 8));
    }

    @Test
    void deletesPayloadAndKeepsIdentity() {
        var uuid = UUID.randomUUID();
        service.store(1, uuid, data(exerciseId));
        assertThat(service.delete(1, uuid).status())
                .isEqualTo(WorkoutSessionDeleteResult.Status.DELETED);
        assertThat(count("workout_session")).isEqualTo(1);
        for (var table :
                List.of("workout_record", "workout_record_exercise", "workout_record_set")) {
            assertThat(count(table)).isZero();
        }
        assertThat(
                        jdbc.queryForObject(
                                "select deleted_at from workout_session", java.sql.Timestamp.class))
                .isNotNull();
    }

    @Test
    void blocksDeletedUuidAndRepeatsDelete() {
        var uuid = UUID.randomUUID();
        var input = data(exerciseId);
        service.store(1, uuid, input);
        service.delete(1, uuid);
        var before = jdbc.queryForMap("select * from workout_session");
        assertThat(service.store(1, uuid, input).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.DELETED);
        assertThat(
                        service.store(
                                        1,
                                        uuid,
                                        change(
                                                input,
                                                START,
                                                END.plusSeconds(1),
                                                input.performedComposition()))
                                .status())
                .isEqualTo(WorkoutSessionStoreResult.Status.DELETED);
        assertThat(service.delete(1, uuid).status())
                .isEqualTo(WorkoutSessionDeleteResult.Status.ALREADY_DELETED);
        assertThat(jdbc.queryForMap("select * from workout_session")).isEqualTo(before);
        assertThat(count("workout_record")).isZero();
    }

    @Test
    void rejectsOtherMember() {
        var uuid = UUID.randomUUID();
        service.store(1, uuid, data(exerciseId));
        for (int state = 0; state < 2; state++) {
            var result = service.store(2, uuid, data(exerciseId));
            assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.OWNER_MISMATCH);
            assertThat(result.content()).isNull();
            assertThat(result.sessionId()).isNull();
            assertThat(service.delete(2, uuid).status())
                    .isEqualTo(WorkoutSessionDeleteResult.Status.OWNER_MISMATCH);
            if (state == 0) {
                assertThat(service.store(1, uuid, data(exerciseId)).status())
                        .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
                service.delete(1, uuid);
            }
        }
    }

    @Test
    void rollsBackChildInsertFailureInsideStore() {
        var uuid = UUID.randomUUID();
        var delegate = mockingDetails(repository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(
                        invocation -> {
                            var saved = delegate.answer(invocation);
                            assertThat(count("workout_record_set")).isEqualTo(2);
                            jdbc.update(DUPLICATE_SET);
                            return saved;
                        })
                .when(repository)
                .saveAndFlush(any(WorkoutSession.class));
        assertThatThrownBy(() -> service.store(1, uuid, data(exerciseId)))
                .isInstanceOf(DataIntegrityViolationException.class);
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            for (var table :
                                    List.of(
                                            "workout_session",
                                            "workout_record",
                                            "workout_record_exercise",
                                            "workout_record_set")) {
                                assertThat(count(table)).as(table).isZero();
                            }
                        });
        reset(repository);
        assertThat(service.store(1, uuid, data(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
    }

    @Test
    void rollsBackDeleteFlushFailureInsideService() {
        var uuid = UUID.randomUUID();
        service.store(1, uuid, data(exerciseId));
        var before = jdbc.queryForMap("select * from workout_session");
        var delegate = mockingDetails(repository).getMockCreationSettings().getDefaultAnswer();
        doAnswer(
                        invocation -> {
                            delegate.answer(invocation);
                            assertThat(count("workout_record")).isZero();
                            assertThat(count("workout_record_exercise")).isZero();
                            assertThat(count("workout_record_set")).isZero();
                            assertThat(
                                            jdbc.queryForObject(
                                                    "select count(*) from workout_session where deleted_at is not null",
                                                    Integer.class))
                                    .isEqualTo(1);
                            throw new DataIntegrityViolationException("삭제 flush 중 주입한 실패");
                        })
                .when(repository)
                .flush();
        assertThatThrownBy(() -> service.delete(1, uuid))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("삭제 flush 중");
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            assertThat(jdbc.queryForMap("select * from workout_session"))
                                    .isEqualTo(before);
                            assertThat(count("workout_record")).isEqualTo(1);
                            assertThat(count("workout_record_exercise")).isEqualTo(2);
                            assertThat(count("workout_record_set")).isEqualTo(2);
                        });
        assertThat(service.store(1, uuid, data(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
    }

    @Test
    void enforcesDatabaseConstraints() {
        var uuid = UUID.randomUUID();
        service.store(1, uuid, data(exerciseId));
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "insert into workout_session(client_uuid,member_id,created_at,updated_at) values(?,?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                                        uuid.toString(),
                                        2))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update workout_record_set set set_no=0"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "update workout_record_set set record_exercise_id=999999999"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update workout_record_set set weight_kg=-1"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update workout_record_exercise set sort_order=0"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void missingDeleteDoesNotReserveUuid() {
        var uuid = UUID.randomUUID();
        assertThat(service.delete(1, uuid).status())
                .isEqualTo(WorkoutSessionDeleteResult.Status.NOT_FOUND);
        assertThat(service.store(1, uuid, data(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    @Test
    void rejectsPositiveDuplicateExerciseOrder() {
        service.store(1, UUID.randomUUID(), data(exerciseId));
        assertThat(
                        jdbc.queryForObject(
                                "select min(sort_order) from workout_record_exercise",
                                Integer.class))
                .isPositive();
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        """
                insert into workout_record_exercise(record_id,composition,sort_order,origin_start_order,
                    exercise_id,exercise_name,record_type,weight_type,rest_seconds,is_skipped,created_at)
                select record_id,composition,sort_order,origin_start_order,exercise_id,exercise_name,
                    record_type,weight_type,rest_seconds,is_skipped,created_at
                from workout_record_exercise where composition='PERFORMED'
                """))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(
                        "uk_workout_record_exercise_record_id_composition_sort_order");
        assertThat(count("workout_record_exercise")).isEqualTo(2);
    }

    private static final String DUPLICATE_SET =
            """
            insert into workout_record_set(record_exercise_id,set_no,origin_start_set_no,
                target_weight_kg,target_reps,target_duration_seconds,weight_kg,reps,duration_seconds,
                status,completed_at,created_at)
            select record_exercise_id,set_no,origin_start_set_no,target_weight_kg,target_reps,
                target_duration_seconds,weight_kg,reps,duration_seconds,status,completed_at,created_at
            from workout_record_set where status='COMPLETED'
            """;

    @Test
    void rejectsPositiveDuplicateSetNumber() {
        service.store(1, UUID.randomUUID(), data(exerciseId));
        assertThat(jdbc.queryForObject("select min(set_no) from workout_record_set", Integer.class))
                .isPositive();
        assertThatThrownBy(() -> jdbc.update(DUPLICATE_SET))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_workout_record_set_record_exercise_id_set_no");
        assertThat(count("workout_record_set")).isEqualTo(2);
    }

    @Test
    void detectsScheduledDateOnlyDifference() {
        var base = data(exerciseId);
        var scheduled =
                new WorkoutRecordData(
                        base.routineId(),
                        20L,
                        START.toLocalDate(),
                        base.routineNameSnapshot(),
                        START,
                        END,
                        base.startComposition(),
                        base.performedComposition());
        var changed =
                new WorkoutRecordData(
                        scheduled.routineId(),
                        scheduled.scheduleId(),
                        scheduled.scheduledDateSnapshot().plusDays(1),
                        scheduled.routineNameSnapshot(),
                        START,
                        END,
                        scheduled.startComposition(),
                        scheduled.performedComposition());
        var uuid = UUID.randomUUID();
        service.store(1, uuid, scheduled);
        assertThat(service.store(1, uuid, changed).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
        assertThat(service.store(1, uuid, scheduled).content()).isEqualTo(scheduled);
    }

    @Test
    void detectsRestSecondsOnlyDifference() {
        var base = data(exerciseId);
        var e = base.performedComposition().getFirst();
        var changedExercise =
                new WorkoutRecordData.ExerciseData(
                        e.sortOrder(),
                        e.originStartOrder(),
                        e.exerciseId(),
                        e.exerciseName(),
                        e.recordType(),
                        e.weightType(),
                        e.restSeconds() + 1,
                        e.skipped(),
                        e.sets());
        var changed = change(base, START, END, List.of(changedExercise));
        var uuid = UUID.randomUUID();
        service.store(1, uuid, base);
        assertThat(service.store(1, uuid, changed).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
        assertThat(service.store(1, uuid, base).content()).isEqualTo(base);
    }

    @Test
    void replaysReorderedListsButConflictsOnChangedOrdinals() {
        var start = new ArrayList<WorkoutRecordData.ExerciseData>();
        var performed = new ArrayList<WorkoutRecordData.ExerciseData>();
        for (int order = 1; order <= 2; order++) {
            var goals = new ArrayList<WorkoutRecordData.SetData>();
            var results = new ArrayList<WorkoutRecordData.SetData>();
            for (int no = 1; no <= 2; no++) {
                var target = weight(Integer.toString(40 + order + no), 8 + no);
                goals.add(
                        new WorkoutRecordData.SetData(
                                no, null, target, null, WorkoutRecordSetStatus.PENDING, null));
                results.add(
                        new WorkoutRecordData.SetData(
                                no,
                                no,
                                target,
                                weight("35", 7),
                                WorkoutRecordSetStatus.COMPLETED,
                                START.plusMinutes(order * 10 + no)));
            }
            start.add(
                    new WorkoutRecordData.ExerciseData(
                            order,
                            null,
                            exerciseId,
                            "종목 " + order,
                            ExerciseRecordType.WEIGHT_REPS,
                            ExerciseWeightType.EXTERNAL,
                            90,
                            false,
                            goals));
            performed.add(
                    new WorkoutRecordData.ExerciseData(
                            order,
                            order,
                            exerciseId,
                            "종목 " + order,
                            ExerciseRecordType.WEIGHT_REPS,
                            ExerciseWeightType.EXTERNAL,
                            90,
                            false,
                            results));
        }
        var input = new WorkoutRecordData(99L, null, null, "상체", START, END, start, performed);
        var uuid = UUID.randomUUID();
        var created = service.store(1, uuid, input);
        var reversed =
                new WorkoutRecordData(
                        99L,
                        null,
                        null,
                        "상체",
                        START,
                        END,
                        start.reversed().stream()
                                .map(e -> copyExercise(e, e.sortOrder(), e.sets().reversed()))
                                .toList(),
                        performed.reversed().stream()
                                .map(e -> copyExercise(e, e.sortOrder(), e.sets().reversed()))
                                .toList());
        var replay = service.store(1, uuid, reversed);
        assertThat(replay.status()).isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
        assertThat(replay.sessionId()).isEqualTo(created.sessionId());
        assertThat(replay.content()).isEqualTo(input);
        var exerciseNumbersChanged =
                change(
                        input,
                        START,
                        END,
                        performed.stream()
                                .map(e -> copyExercise(e, 3 - e.sortOrder(), e.sets()))
                                .toList());
        var setNumbersChanged =
                change(
                        input,
                        START,
                        END,
                        performed.stream()
                                .map(
                                        e ->
                                                copyExercise(
                                                        e,
                                                        e.sortOrder(),
                                                        e.sets().stream()
                                                                .map(
                                                                        s ->
                                                                                new WorkoutRecordData
                                                                                        .SetData(
                                                                                        3
                                                                                                - s
                                                                                                        .setNo(),
                                                                                        s
                                                                                                .originStartSetNo(),
                                                                                        s.target(),
                                                                                        s.actual(),
                                                                                        s.status(),
                                                                                        s
                                                                                                .completedAt()))
                                                                .toList()))
                                .toList());
        for (var changed : List.of(exerciseNumbersChanged, setNumbersChanged)) {
            assertThat(service.store(1, uuid, changed).status())
                    .isEqualTo(WorkoutSessionStoreResult.Status.CONTENT_CONFLICT);
        }
        assertThat(service.store(1, uuid, input).content()).isEqualTo(input);
    }

    private static WorkoutRecordData.ExerciseData copyExercise(
            WorkoutRecordData.ExerciseData e, int order, List<WorkoutRecordData.SetData> sets) {
        return new WorkoutRecordData.ExerciseData(
                order,
                e.originStartOrder(),
                e.exerciseId(),
                e.exerciseName(),
                e.recordType(),
                e.weightType(),
                e.restSeconds(),
                e.skipped(),
                sets);
    }
}
