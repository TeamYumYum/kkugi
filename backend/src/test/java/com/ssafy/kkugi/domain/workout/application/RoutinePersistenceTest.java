package com.ssafy.kkugi.domain.workout.application;

import static com.ssafy.kkugi.domain.workout.application.RoutineServiceTest.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 실제 서비스 트랜잭션을 사용한다. 테스트 바깥 트랜잭션으로 rollback·잠금 오류를 가리지 않는다. */
@SpringBootTest
class RoutinePersistenceTest {
    private static final Long OWNER = 113001L;
    @Autowired RoutineService service;
    @Autowired RoutineQueryService queries;
    @Autowired RoutineRepository routines;
    @Autowired ExerciseRepository catalog;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;
    private TransactionTemplate tx;
    private Long weightId;
    private Long repsId;

    @BeforeEach
    void setup() {
        tx = new TransactionTemplate(transactionManager);
        weightId =
                saveExercise("r113w", ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL);
        repsId = saveExercise("r113r", ExerciseRecordType.REPS, ExerciseWeightType.NONE);
    }

    @AfterEach
    void cleanup() {
        tx.executeWithoutResult(
                status -> {
                    // 테이블은 이번 작업의 테스트만 사용한다. 다른 도메인 데이터와 공유 카탈로그는 지우지 않는다.
                    jdbc.update("delete from routine_set_target");
                    jdbc.update("delete from routine_exercise");
                    jdbc.update("delete from routine");
                    jdbc.update("delete from exercise where source_id like 'r113%'");
                });
    }

    @Test
    void preservesDifferentTargetsAndOrder() {
        Routine saved =
                service.create(
                        OWNER,
                        composition(
                                "상체",
                                entry(null, repsId, 0, reps(15)),
                                entry(null, weightId, 120, weight("40", 12), weight("60", 8))));
        Routine read = queries.get(OWNER, saved.getId());
        assertThat(read.getExercises())
                .extracting(RoutineExercise::getExerciseId)
                .containsExactly(repsId, weightId);
        assertThat(read.getExercises())
                .extracting(RoutineExercise::getSortOrder)
                .containsExactly(1, 2);
        assertThat(read.getExercises())
                .extracting(RoutineExercise::getRestSeconds)
                .containsExactly(0, 120);
        assertWeights(read.getExercises().get(1), "40", "60");
        assertThat(read.getExercises().get(1).getTargets())
                .extracting(t -> t.getGoal().getTargetReps())
                .containsExactly(12, 8);
        assertThat(read.getExercises().get(1).getTargets())
                .extracting(RoutineSetTarget::getSetNo)
                .containsExactly(1, 2);
    }

    @Test
    void persistsAndUpdatesDurationTargets() {
        Long durationId =
                saveExercise("r113d", ExerciseRecordType.DURATION, ExerciseWeightType.NONE);
        Routine saved =
                service.create(
                        OWNER,
                        composition(
                                "시간 목표",
                                entry(
                                        null,
                                        durationId,
                                        90,
                                        new Routine.GoalInput(null, null, 30))));
        Routine created = queries.get(OWNER, saved.getId());
        assertDurationTarget(created, 30);
        Long itemId = created.getExercises().getFirst().getId();
        service.replace(
                OWNER,
                saved.getId(),
                composition(
                        "시간 목표 수정",
                        entry(itemId, durationId, 90, new Routine.GoalInput(null, null, 60))));
        Routine updated = queries.get(OWNER, saved.getId());
        assertThat(updated.getName()).isEqualTo("시간 목표 수정");
        assertThat(updated.getExercises().getFirst().getId()).isEqualTo(itemId);
        assertDurationTarget(updated, 60);
    }

    private static void assertDurationTarget(Routine routine, int expectedSeconds) {
        assertThat(routine.getExercises()).hasSize(1);
        RoutineExercise item = routine.getExercises().getFirst();
        assertThat(item.getRecordingPolicy().getRecordType())
                .isEqualTo(ExerciseRecordType.DURATION);
        assertThat(item.getRecordingPolicy().getWeightType()).isEqualTo(ExerciseWeightType.NONE);
        assertThat(item.getTargets()).hasSize(1);
        RoutineSetGoal goal = item.getTargets().getFirst().getGoal();
        assertThat(goal.getTargetDurationSeconds()).isEqualTo(expectedSeconds);
        assertThat(goal.getTargetWeightKg()).isNull();
        assertThat(goal.getTargetReps()).isNull();
    }

    @Test
    void preservesCopiedTargets() {
        Routine saved =
                service.create(
                        OWNER,
                        composition(
                                "복사",
                                entry(null, repsId, 30, reps(15), reps(20)),
                                entry(null, weightId, 90, weight("40", 12), weight("60", 8))));
        Routine original = queries.get(OWNER, saved.getId());
        Long firstItemId = original.getExercises().get(0).getId();
        Long secondItemId = original.getExercises().get(1).getId();
        service.copyTarget(OWNER, saved.getId(), 2, 2);
        Routine copied = queries.get(OWNER, saved.getId());
        assertThat(copied.getExercises())
                .extracting(RoutineExercise::getId)
                .containsExactly(firstItemId, secondItemId);
        assertThat(copied.getExercises().get(0).getTargets())
                .extracting(t -> t.getGoal().getTargetReps())
                .containsExactly(15, 20);
        assertWeights(copied.getExercises().get(1), "40", "60", "60");
        assertThat(copied.getExercises().get(1).getTargets())
                .extracting(t -> t.getGoal().getTargetReps())
                .containsExactly(12, 8, 8);
        assertThat(copied.getExercises().get(1).getTargets())
                .extracting(RoutineSetTarget::getSetNo)
                .containsExactly(1, 2, 3);
        assertThat(copied.getExercises().get(1).getTargets())
                .extracting(RoutineSetTarget::getId)
                .doesNotHaveDuplicates();
        // 편집 입력이 유지하는 하위 ID는 루틴 종목 항목 ID이며 세트는 순번별 목표로 교체한다.
        service.replace(
                OWNER,
                saved.getId(),
                composition(
                        "복사",
                        entry(firstItemId, repsId, 30, reps(15), reps(20)),
                        entry(
                                secondItemId,
                                weightId,
                                90,
                                weight("40", 12),
                                weight("60", 8),
                                weight("65", 6))));
        Routine updated = queries.get(OWNER, saved.getId());
        assertThat(updated.getExercises())
                .extracting(RoutineExercise::getId)
                .containsExactly(firstItemId, secondItemId);
        assertThat(updated.getExercises())
                .extracting(RoutineExercise::getExerciseId)
                .containsExactly(repsId, weightId);
        assertThat(updated.getExercises())
                .extracting(RoutineExercise::getRestSeconds)
                .containsExactly(30, 90);
        assertThat(updated.getExercises().get(0).getTargets())
                .extracting(t -> t.getGoal().getTargetReps())
                .containsExactly(15, 20);
        assertWeights(updated.getExercises().get(1), "40", "60", "65");
        assertThat(updated.getExercises().get(1).getTargets())
                .extracting(t -> t.getGoal().getTargetReps())
                .containsExactly(12, 8, 6);
    }

    @Test
    void preservesWeightMeaning() {
        Long additional =
                saveExercise(
                        "r113a", ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.ADDITIONAL);
        Long assistance =
                saveExercise(
                        "r113s", ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.ASSISTANCE);
        Routine saved =
                service.create(
                        OWNER,
                        composition(
                                "중량 의미",
                                entry(null, additional, 90, weight("0", 10), weight("10", 10)),
                                entry(null, assistance, 90, weight("20", 8)),
                                entry(null, weightId, 90, weight("10", 10))));
        Routine read = queries.get(OWNER, saved.getId());
        assertThat(read.getExercises())
                .extracting(e -> e.getRecordingPolicy().getWeightType())
                .containsExactly(
                        ExerciseWeightType.ADDITIONAL,
                        ExerciseWeightType.ASSISTANCE,
                        ExerciseWeightType.EXTERNAL);
        assertWeights(read.getExercises().get(0), "0", "10");
        assertWeights(read.getExercises().get(1), "20");
        assertWeights(read.getExercises().get(2), "10");
        assertThat(read.getExercises().get(2).getTargets().getFirst().getGoal().getTargetReps())
                .isEqualTo(10);
    }

    @Test
    void allowsRepeatedExerciseAndName() {
        var input =
                composition(
                        "중복 이름",
                        entry(null, weightId, 0, weight("40", 12)),
                        entry(null, weightId, 120, weight("60", 8)));
        Routine first = service.create(OWNER, input);
        Routine second = service.create(OWNER, input);
        assertThat(first.getId()).isNotEqualTo(second.getId());
        Routine read = queries.get(OWNER, first.getId());
        assertThat(read.getExercises()).hasSize(2);
        assertWeights(read.getExercises().get(0), "40");
        assertWeights(read.getExercises().get(1), "60");
        assertThat(read.getExercises())
                .extracting(RoutineExercise::getRestSeconds)
                .containsExactly(0, 120);
    }

    @Test
    void updatesAddsRemovesAndReorders() {
        Routine saved =
                service.create(
                        OWNER,
                        composition(
                                "원본",
                                entry(null, weightId, 90, weight("40", 12)),
                                entry(null, repsId, 0, reps(12)),
                                entry(null, weightId, 30, weight("80", 5))));
        Routine read = queries.get(OWNER, saved.getId());
        Long removedId = read.getExercises().get(2).getId();
        service.replace(
                OWNER,
                saved.getId(),
                composition(
                        "수정",
                        entry(read.getExercises().get(1).getId(), repsId, 15, reps(15)),
                        entry(
                                read.getExercises().get(0).getId(),
                                weightId,
                                100,
                                weight("60", 8),
                                weight("40", 12)),
                        entry(null, repsId, 20, reps(20))));
        Routine updated = queries.get(OWNER, saved.getId());
        assertThat(updated.getName()).isEqualTo("수정");
        assertThat(updated.getExercises())
                .extracting(RoutineExercise::getExerciseId)
                .containsExactly(repsId, weightId, repsId);
        assertThat(updated.getExercises())
                .extracting(RoutineExercise::getSortOrder)
                .containsExactly(1, 2, 3);
        assertWeights(updated.getExercises().get(1), "60", "40");
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from routine_exercise where id = ?",
                                Long.class,
                                removedId))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from routine_set_target", Long.class))
                .isEqualTo(4L);
    }

    @Test
    void rollsBackInvalidReplacement() {
        Routine saved = basic();
        Long child = saved.getExercises().getFirst().getId();
        error(
                () ->
                        service.replace(
                                OWNER,
                                saved.getId(),
                                composition(
                                        "바뀌면 안 됨",
                                        entry(
                                                child,
                                                weightId,
                                                0,
                                                weight("65", 6),
                                                weight("-1", 8)))),
                ErrorCode.WORKOUT_ROUTINE_INVALID);
        Routine read = queries.get(OWNER, saved.getId());
        assertThat(read.getName()).isEqualTo("원본");
        assertThat(read.getExercises().getFirst().getRestSeconds()).isEqualTo(90);
        assertWeights(read.getExercises().getFirst(), "40");
    }

    @Test
    void rollsBackAfterFlushFailure() {
        Routine saved = basic();
        Long child = saved.getExercises().getFirst().getId();
        assertThatThrownBy(
                        () ->
                                tx.executeWithoutResult(
                                        status -> {
                                            service.replace(
                                                    OWNER,
                                                    saved.getId(),
                                                    composition(
                                                            "중간 변경",
                                                            entry(
                                                                    child,
                                                                    weightId,
                                                                    0,
                                                                    weight("65", 6))));
                                            em.flush();
                                            // 서비스와 같은 트랜잭션에서 실제 DB 저장 실패를 유도한다.
                                            jdbc.update(
                                                    "insert into routine_exercise (routine_id, exercise_id, sort_order, rest_seconds, record_type, weight_type, created_at, updated_at) values (-1, -1, 1, 90, 'REPS', 'NONE', current_timestamp, current_timestamp)");
                                        }))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        Routine read = queries.get(OWNER, saved.getId());
        assertThat(read.getName()).isEqualTo("원본");
        assertThat(read.getExercises().getFirst().getRestSeconds()).isEqualTo(90);
        assertWeights(read.getExercises().getFirst(), "40");
    }

    @Test
    void deletesChildrenAndHidesDeletedRoutine() {
        Routine saved = basic();
        Routine other =
                service.create(OWNER + 1, composition("다른 회원", entry(null, repsId, 0, reps(10))));
        error(() -> queries.get(OWNER + 1, saved.getId()), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(() -> service.delete(OWNER + 1, saved.getId()), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(
                () ->
                        service.replace(
                                OWNER + 1,
                                saved.getId(),
                                composition("탈취", entry(null, weightId, 0, weight("60", 8)))),
                ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(
                () -> service.copyTarget(OWNER + 1, saved.getId(), 1, 1),
                ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        service.delete(OWNER, saved.getId());
        error(() -> queries.get(OWNER, saved.getId()), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(() -> service.delete(OWNER, saved.getId()), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        assertThat(queries.get(OWNER + 1, other.getId()).getName()).isEqualTo("다른 회원");
        assertThat(jdbc.queryForObject("select count(*) from routine", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from routine_exercise", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from routine_set_target", Long.class))
                .isEqualTo(1L);
        assertThat(catalog.existsById(weightId)).isTrue();
    }

    @Test
    void serializesConcurrentReplace() throws Exception {
        Routine saved = basic();
        CountDownLatch started = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var later =
                    tx.execute(
                            status -> {
                                routines.findOwnedForUpdate(saved.getId(), OWNER).orElseThrow();
                                var future =
                                        executor.submit(
                                                () -> {
                                                    started.countDown();
                                                    return service.replace(
                                                            OWNER,
                                                            saved.getId(),
                                                            composition(
                                                                    "나중",
                                                                    entry(
                                                                            null,
                                                                            weightId,
                                                                            0,
                                                                            weight("80", 5))));
                                                });
                                await(started);
                                assertThatThrownBy(() -> future.get(200, TimeUnit.MILLISECONDS))
                                        .isInstanceOf(TimeoutException.class);
                                service.replace(
                                        OWNER,
                                        saved.getId(),
                                        composition("먼저", entry(null, repsId, 30, reps(10))));
                                return future;
                            });
            later.get(10, TimeUnit.SECONDS);
        }
        Routine read = queries.get(OWNER, saved.getId());
        assertThat(read.getName()).isEqualTo("나중");
        assertThat(read.getExercises()).hasSize(1);
        assertWeights(read.getExercises().getFirst(), "80");
    }

    @Test
    void serializesReplaceAndDelete() throws Exception {
        Routine saved = basic();
        CountDownLatch started = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var later =
                    tx.execute(
                            status -> {
                                routines.findOwnedForUpdate(saved.getId(), OWNER).orElseThrow();
                                var future =
                                        executor.submit(
                                                () -> {
                                                    started.countDown();
                                                    error(
                                                            () ->
                                                                    service.replace(
                                                                            OWNER,
                                                                            saved.getId(),
                                                                            composition(
                                                                                    "부활 금지",
                                                                                    entry(
                                                                                            null,
                                                                                            repsId,
                                                                                            0,
                                                                                            reps(
                                                                                                    10)))),
                                                            ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
                                                });
                                await(started);
                                assertThatThrownBy(() -> future.get(200, TimeUnit.MILLISECONDS))
                                        .isInstanceOf(TimeoutException.class);
                                service.delete(OWNER, saved.getId());
                                return future;
                            });
            later.get(10, TimeUnit.SECONDS);
        }
        error(() -> queries.get(OWNER, saved.getId()), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        assertThat(jdbc.queryForObject("select count(*) from routine_set_target", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from routine_exercise", Long.class))
                .isZero();
    }

    @Test
    void readsWholeCompositionWithinTransaction() {
        Routine saved = basic();
        Routine detached = queries.get(OWNER, saved.getId());
        assertWeights(detached.getExercises().getFirst(), "40");
        assertThat(detached.getExercises().getFirst().getRecordingPolicy().getRecordType())
                .isEqualTo(ExerciseRecordType.WEIGHT_REPS);
        assertThat(detached.getExercises().getFirst().getRestSeconds()).isEqualTo(90);
    }

    private Routine basic() {
        return service.create(
                OWNER, composition("원본", entry(null, weightId, 90, weight("40", 12))));
    }

    private Long saveExercise(String source, ExerciseRecordType type, ExerciseWeightType weight) {
        return catalog.saveAndFlush(
                        new Exercise(
                                source,
                                source,
                                source,
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(type, weight)))
                .getId();
    }

    private static RoutineCommand composition(String name, Routine.ExerciseInput... entries) {
        return new RoutineCommand(name, List.of(entries));
    }

    private static Routine.ExerciseInput entry(
            Long id, Long exerciseId, int rest, Routine.GoalInput... goals) {
        return new Routine.ExerciseInput(id, exerciseId, rest, List.of(goals));
    }

    private static Routine.GoalInput weight(String kg, int reps) {
        return new Routine.GoalInput(new BigDecimal(kg), reps, null);
    }

    private static Routine.GoalInput reps(int reps) {
        return new Routine.GoalInput(null, reps, null);
    }

    private static void assertWeights(RoutineExercise item, String... expected) {
        assertThat(item.getTargets()).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertThat(item.getTargets().get(i).getGoal().getTargetWeightKg())
                    .isEqualByComparingTo(expected[i]);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
