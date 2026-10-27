package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.global.error.BusinessException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkoutSessionTest {
    @Test
    void preservesStartAndPerformedComposition() {
        var original = dataWithChangedTarget(1);
        var performed = new ArrayList<>(original.performedComposition());
        var input = change(original, START, END, performed);
        var session = WorkoutSession.complete(1, UUID.randomUUID(), input, NOW);
        performed.clear();
        assertThat(session.content()).isEqualTo(input);
        assertThat(session.content().startComposition().getFirst().sets().getFirst().target())
                .isEqualTo(weight("60", 8));
        assertThat(session.content().performedComposition().getFirst().sets().getFirst().target())
                .isEqualTo(weight("55", 8));
        assertThat(session.content().performedComposition().getFirst().sets().getFirst().actual())
                .isEqualTo(weight("55", 7));
    }

    @Test
    void preservesSkippedAndPartialExercise() {
        var completed = set(1, WorkoutRecordSetStatus.COMPLETED);
        var skipped =
                new WorkoutRecordData.SetData(
                        2, null, weight("60", 8), null, WorkoutRecordSetStatus.SKIPPED, null);
        var input =
                change(
                        data(1),
                        START,
                        END,
                        List.of(
                                exercise(1, 1, List.of(completed, skipped), true),
                                new WorkoutRecordData.ExerciseData(
                                        2,
                                        null,
                                        1L,
                                        "건너뜀",
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL,
                                        0,
                                        true,
                                        List.of())));
        assertThat(WorkoutSession.complete(1, UUID.randomUUID(), input, NOW).content())
                .isEqualTo(input);
    }

    @Test
    void validatesCompletionAndTimeBounds() {
        var input = data(1);
        for (var end : List.of(START.minusSeconds(1), START.plusMinutes(29), NOW.plusSeconds(1))) {
            assertInvalid(
                    () ->
                            WorkoutSession.complete(
                                    1,
                                    UUID.randomUUID(),
                                    change(input, START, end, input.performedComposition()),
                                    NOW));
        }
        assertInvalid(
                () ->
                        WorkoutSession.complete(
                                1, UUID.randomUUID(), change(input, START, END, List.of()), NOW));
        assertInvalid(
                () ->
                        WorkoutSession.complete(
                                1,
                                UUID.randomUUID(),
                                change(
                                        input,
                                        START.plusMinutes(31),
                                        END,
                                        input.performedComposition()),
                                NOW));
        var time =
                new WorkoutRecordData.SetData(
                        1,
                        null,
                        new WorkoutRecordValues(null, null, 30),
                        new WorkoutRecordValues(null, null, 30),
                        WorkoutRecordSetStatus.COMPLETED,
                        START);
        var exercise =
                new WorkoutRecordData.ExerciseData(
                        1,
                        null,
                        1L,
                        "플랭크",
                        ExerciseRecordType.DURATION,
                        ExerciseWeightType.NONE,
                        3600,
                        false,
                        List.of(time));
        var boundary =
                new WorkoutRecordData(
                        null, null, null, null, START, START, List.of(), List.of(exercise));
        assertThat(WorkoutSession.complete(1, UUID.randomUUID(), boundary, START).content())
                .isEqualTo(boundary);
    }

    @Test
    void preservesFreeRoutineAndScheduledOrigins() {
        var input = data(1);
        for (Long routine : new Long[] {null, 99L}) {
            var value =
                    new WorkoutRecordData(
                            routine,
                            routine == null ? null : 50L,
                            routine == null ? null : START.toLocalDate().minusDays(2),
                            routine == null ? null : "상체",
                            START,
                            END,
                            List.of(),
                            input.performedComposition().stream()
                                    .map(
                                            e ->
                                                    new WorkoutRecordData.ExerciseData(
                                                            e.sortOrder(),
                                                            null,
                                                            e.exerciseId(),
                                                            e.exerciseName(),
                                                            e.recordType(),
                                                            e.weightType(),
                                                            e.restSeconds(),
                                                            e.skipped(),
                                                            e.sets().stream()
                                                                    .map(
                                                                            s ->
                                                                                    new WorkoutRecordData
                                                                                            .SetData(
                                                                                            s
                                                                                                    .setNo(),
                                                                                            null,
                                                                                            s
                                                                                                    .target(),
                                                                                            s
                                                                                                    .actual(),
                                                                                            s
                                                                                                    .status(),
                                                                                            s
                                                                                                    .completedAt()))
                                                                    .toList()))
                                    .toList());
            assertThat(WorkoutSession.complete(1, UUID.randomUUID(), value, NOW).content())
                    .isEqualTo(value);
        }
    }

    @Test
    void rejectsInvalidStructure() {
        var input = data(1);
        var e = input.performedComposition().getFirst();
        assertInvalid(() -> change(input, START, END, List.of(e, e)));
        assertInvalid(() -> exercise(1, 0, e.sets(), false));
        assertInvalid(
                () -> exercise(1, 1, List.of(e.sets().getFirst(), e.sets().getFirst()), false));
        assertInvalid(
                () ->
                        new WorkoutRecordData.SetData(
                                1,
                                null,
                                weight("60", 8),
                                null,
                                WorkoutRecordSetStatus.COMPLETED,
                                START));
        assertInvalid(
                () ->
                        new WorkoutRecordData.SetData(
                                1,
                                null,
                                weight("60", 8),
                                weight("55", 7),
                                WorkoutRecordSetStatus.SKIPPED,
                                null));
        for (int rest : new int[] {-1, 3601}) {
            assertInvalid(
                    () ->
                            new WorkoutRecordData.ExerciseData(
                                    1,
                                    null,
                                    1L,
                                    "벤치",
                                    ExerciseRecordType.WEIGHT_REPS,
                                    ExerciseWeightType.EXTERNAL,
                                    rest,
                                    false,
                                    e.sets()));
        }
        var missingOrigin = exercise(1, 2, e.sets(), false);
        assertInvalid(
                () ->
                        WorkoutSession.complete(
                                1,
                                UUID.randomUUID(),
                                change(input, START, END, List.of(missingOrigin)),
                                NOW));
        assertInvalid(
                () ->
                        new WorkoutRecordData(
                                99L,
                                null,
                                null,
                                "상체",
                                START,
                                END,
                                input.performedComposition(),
                                input.performedComposition()));
    }

    @Test
    void acceptsOldRecordAndRejectsExcessPrecision() {
        assertThat(
                        WorkoutSession.complete(1, UUID.randomUUID(), data(1), NOW.plusYears(20))
                                .content())
                .isEqualTo(data(1));
        assertThat(WorkoutRecordData.seoul(OffsetDateTime.parse("2026-10-20T09:00:00.123456Z")))
                .isEqualTo(START.withNano(123456000));
        assertInvalid(
                () ->
                        WorkoutRecordData.seoul(
                                OffsetDateTime.parse("2026-10-20T09:00:00.1234567Z")));
        assertInvalid(
                () -> change(data(1), START.withNano(1), END, data(1).performedComposition()));
    }

    @Test
    void exposesNoMutableCompletionState() {
        var session = WorkoutSession.complete(1, UUID.randomUUID(), data(1), NOW);
        assertThatThrownBy(() -> session.content().performedComposition().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> session.content().startComposition().getFirst().sets().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // 플랜 S15P31E101-259 T5b. 서버 처음 저장 시각은 JVM 시간대가 아니라 저장할 때 넘긴 한국 시간 시계 값이다
    @Test
    void firstSavedAtUsesGivenClock() {
        var session = WorkoutSession.complete(1, UUID.randomUUID(), data(1), NOW);
        assertThat(session.getCreatedAt()).isEqualTo(NOW);
    }

    private static void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsNonSkippedExerciseWithoutSets() {
        assertInvalid(
                () ->
                        new WorkoutRecordData.ExerciseData(
                                1,
                                null,
                                1L,
                                "빈 목표",
                                ExerciseRecordType.REPS,
                                ExerciseWeightType.NONE,
                                90,
                                false,
                                List.of()));
    }

    @Test
    void acceptsEmptyStartComposition() {
        var set =
                new WorkoutRecordData.SetData(
                        1,
                        null,
                        weight("60", 8),
                        weight("55", 7),
                        WorkoutRecordSetStatus.COMPLETED,
                        START.plusMinutes(30));
        var performed =
                new WorkoutRecordData.ExerciseData(
                        1,
                        null,
                        1L,
                        "자유 운동",
                        ExerciseRecordType.WEIGHT_REPS,
                        ExerciseWeightType.EXTERNAL,
                        90,
                        false,
                        List.of(set));
        var input =
                new WorkoutRecordData(
                        null, null, null, null, START, END, List.of(), List.of(performed));
        assertThat(
                        WorkoutSession.complete(1, UUID.randomUUID(), input, NOW)
                                .content()
                                .startComposition())
                .isEmpty();
    }

    @Test
    void acceptsSkippedExerciseWithoutSets() {
        var original = data(1);
        var skipped =
                new WorkoutRecordData.ExerciseData(
                        2,
                        null,
                        1L,
                        "건너뜀",
                        ExerciseRecordType.REPS,
                        ExerciseWeightType.NONE,
                        90,
                        true,
                        List.of());
        var input =
                change(
                        original,
                        START,
                        END,
                        List.of(original.performedComposition().getFirst(), skipped));
        var stored = WorkoutSession.complete(1, UUID.randomUUID(), input, NOW).content();
        assertThat(stored.performedComposition().get(1).skipped()).isTrue();
        assertThat(stored.performedComposition().get(1).sets()).isEmpty();
    }
}
