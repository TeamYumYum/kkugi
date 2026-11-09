package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class PersonalRecordJudgeTest {
    private static final long EXERCISE = 1L;

    @Test
    void firstCombinationIsBaseline() {
        var result = PersonalRecordJudge.judge(List.of(), completed(10, "60"));
        assertThat(result.baselines())
                .singleElement()
                .satisfies(
                        c -> {
                            assertThat(c.key())
                                    .isEqualTo(new PersonalRecordJudge.Key(EXERCISE, 10));
                            assertThat(c.weightKg()).isEqualByComparingTo("60");
                        });
        assertThat(result.newRecords()).isEmpty();
    }

    @Test
    void heavierWeightIsRecord() {
        var result = PersonalRecordJudge.judge(previous(), completed(10, "62.5"));
        assertThat(result.baselines()).isEmpty();
        assertThat(result.newRecords())
                .singleElement()
                .satisfies(c -> assertThat(c.weightKg()).isEqualByComparingTo("62.5"));
    }

    @Test
    void equalOrLighterWeightIsNotRecord() {
        var result = PersonalRecordJudge.judge(previous(), completed(10, "60", "57.5"));
        assertThat(result.baselines()).isEmpty();
        assertThat(result.newRecords()).isEmpty();
    }

    @Test
    void differentRepsAreIndependent() {
        var result = PersonalRecordJudge.judge(previous(), completed(8, "55"));
        assertThat(result.baselines())
                .singleElement()
                .satisfies(c -> assertThat(c.key().reps()).isEqualTo(8));
        assertThat(result.newRecords()).isEmpty();
    }

    @Test
    void onlyHeaviestInWorkoutCounts() {
        var result = PersonalRecordJudge.judge(previous(), completed(10, "62.5", "65"));
        assertThat(result.newRecords())
                .singleElement()
                .satisfies(
                        c -> {
                            assertThat(c.weightKg()).isEqualByComparingTo("65");
                            assertThat(c.achievedAt()).isEqualTo(START.plusMinutes(2));
                        });
        assertThat(result.baselines()).isEmpty();
    }

    @Test
    void incompleteSetsAreIgnored() {
        var pending =
                new WorkoutRecordData.SetData(
                        1, null, weight("70", 10), null, WorkoutRecordSetStatus.PENDING, null);
        var result =
                PersonalRecordJudge.judge(
                        previous(), List.of(exercise(EXERCISE, 1, List.of(pending), false)));
        assertThat(result.baselines()).isEmpty();
        assertThat(result.newRecords()).isEmpty();
    }

    @Test
    void repsOnlyAndTimeOnlySetsAreIgnored() {
        var reps = new WorkoutRecordValues(null, 10, null);
        var duration = new WorkoutRecordValues(null, null, 60);
        var result =
                PersonalRecordJudge.judge(
                        List.of(),
                        List.of(
                                withoutWeight(1, ExerciseRecordType.REPS, reps),
                                withoutWeight(2, ExerciseRecordType.DURATION, duration)));
        assertThat(result.baselines()).isEmpty();
        assertThat(result.newRecords()).isEmpty();
    }

    private static List<PersonalRecordJudge.Best> previous() {
        return List.of(
                new PersonalRecordJudge.Best(
                        new PersonalRecordJudge.Key(EXERCISE, 10), new BigDecimal("60.00")));
    }

    private static List<WorkoutRecordData.ExerciseData> completed(int reps, String... weights) {
        var sets = new java.util.ArrayList<WorkoutRecordData.SetData>();
        for (int i = 0; i < weights.length; i++) {
            sets.add(
                    new WorkoutRecordData.SetData(
                            i + 1,
                            null,
                            weight("100", 12),
                            weight(weights[i], reps),
                            WorkoutRecordSetStatus.COMPLETED,
                            START.plusMinutes(i + 1)));
        }
        return List.of(exercise(EXERCISE, 1, sets, false));
    }

    private static WorkoutRecordData.ExerciseData withoutWeight(
            int order, ExerciseRecordType type, WorkoutRecordValues values) {
        return new WorkoutRecordData.ExerciseData(
                order,
                null,
                (long) order,
                "운동",
                type,
                ExerciseWeightType.NONE,
                0,
                false,
                List.of(
                        new WorkoutRecordData.SetData(
                                1,
                                null,
                                values,
                                values,
                                WorkoutRecordSetStatus.COMPLETED,
                                START.plusMinutes(1))));
    }
}
