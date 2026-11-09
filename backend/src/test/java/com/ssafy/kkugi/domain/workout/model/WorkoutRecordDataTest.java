package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class WorkoutRecordDataTest {
    @Test
    void 총볼륨은_완료한_세트의_무게와_횟수_곱의_합이다() {
        var data =
                record(
                        exercise(
                                1L,
                                1,
                                List.of(
                                        completed(1, weight("60", 10)),
                                        completed(2, weight("60", 10)),
                                        completed(3, weight("62.5", 10))),
                                false));
        assertThat(data.totalVolumeKg()).isEqualTo(1825);
    }

    @Test
    void 완료하지_않은_세트는_볼륨에_들어가지_않는다() {
        var data =
                record(
                        exercise(
                                1L,
                                1,
                                List.of(
                                        completed(1, weight("60", 10)),
                                        set(2, WorkoutRecordSetStatus.PENDING)),
                                false),
                        exercise(2L, 2, List.of(set(1, WorkoutRecordSetStatus.SKIPPED)), true));
        assertThat(data.totalVolumeKg()).isEqualTo(600);
    }

    @Test
    void 맨몸과_시간_종목은_볼륨에_들어가지_않는다() {
        var reps = new WorkoutRecordValues(null, 10, null);
        var duration = new WorkoutRecordValues(null, null, 60);
        var data =
                record(
                        new WorkoutRecordData.ExerciseData(
                                1,
                                null,
                                1L,
                                "푸시업",
                                ExerciseRecordType.REPS,
                                ExerciseWeightType.NONE,
                                90,
                                false,
                                List.of(completed(1, reps))),
                        new WorkoutRecordData.ExerciseData(
                                2,
                                null,
                                2L,
                                "플랭크",
                                ExerciseRecordType.DURATION,
                                ExerciseWeightType.NONE,
                                90,
                                false,
                                List.of(completed(1, duration))));
        assertThat(data.totalVolumeKg()).isZero();
    }

    @Test
    void 무게를_양측으로_더하지_않는다() {
        var data =
                record(
                        new WorkoutRecordData.ExerciseData(
                                1,
                                null,
                                1L,
                                "덤벨 컬",
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                90,
                                false,
                                List.of(completed(1, weight("15", 10)))));
        assertThat(data.totalVolumeKg()).isEqualTo(150);
    }

    @Test
    void 볼륨은_소수를_반올림한다() {
        var data = record(exercise(1L, 1, List.of(completed(1, weight("62.5", 3))), false));
        assertThat(data.totalVolumeKg()).isEqualTo(188);
    }

    /**
     * 세트마다 반올림하지 않고 다 더한 뒤 한 번만 반올림하는지 본다.
     *
     * <p>0.25kg 한 번짜리 세트 둘은 합이 0.5라 1로 올라간다. 세트마다 먼저 반올림하면 0 + 0 = 0이 된다. 리뷰 R1 F2 · R2 F2에서 두 세션이
     * 함께 짚었다.
     */
    @Test
    void 볼륨은_세트마다가_아니라_다_더한_뒤_반올림한다() {
        var data =
                record(
                        exercise(
                                1L,
                                1,
                                List.of(
                                        completed(1, weight("0.25", 1)),
                                        completed(2, weight("0.25", 1))),
                                false));
        assertThat(data.totalVolumeKg()).isEqualTo(1);
    }

    /** 합이 0.5보다 작으면 0으로 내려간다. 무조건 올림으로 바뀌는 회귀를 함께 막는다. */
    @Test
    void 볼륨은_합이_반보다_작으면_0이다() {
        var data = record(exercise(1L, 1, List.of(completed(1, weight("0.49", 1))), false));
        assertThat(data.totalVolumeKg()).isEqualTo(0);
    }

    private static WorkoutRecordData record(WorkoutRecordData.ExerciseData... exercises) {
        return new WorkoutRecordData(
                null, null, null, null, START, END, List.of(), List.of(exercises));
    }

    private static WorkoutRecordData.SetData completed(int no, WorkoutRecordValues actual) {
        return new WorkoutRecordData.SetData(
                no, null, actual, actual, WorkoutRecordSetStatus.COMPLETED, START.plusMinutes(30));
    }
}
