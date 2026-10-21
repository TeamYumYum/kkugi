package com.ssafy.kkugi.domain.workout;

import com.ssafy.kkugi.domain.workout.model.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class WorkoutRecordFixtures {
    public static final LocalDateTime START = LocalDateTime.of(2026, 10, 20, 18, 0);
    public static final LocalDateTime END = START.plusHours(1);
    public static final LocalDateTime NOW = END.plusHours(1);

    private WorkoutRecordFixtures() {}

    public static WorkoutRecordValues weight(String value, int reps) {
        return new WorkoutRecordValues(new BigDecimal(value), reps, null);
    }

    public static WorkoutRecordData.SetData set(int no, WorkoutRecordSetStatus status) {
        return new WorkoutRecordData.SetData(
                no,
                no,
                weight("60", 8),
                status == WorkoutRecordSetStatus.COMPLETED ? weight("55", 7) : null,
                status,
                status == WorkoutRecordSetStatus.COMPLETED ? START.plusMinutes(30) : null);
    }

    public static WorkoutRecordData.ExerciseData exercise(
            long id, int order, List<WorkoutRecordData.SetData> sets, boolean skipped) {
        return new WorkoutRecordData.ExerciseData(
                order,
                order,
                id,
                "벤치프레스",
                ExerciseRecordType.WEIGHT_REPS,
                ExerciseWeightType.EXTERNAL,
                90,
                skipped,
                sets);
    }

    public static WorkoutRecordData data(long exerciseId) {
        var startSet =
                new WorkoutRecordData.SetData(
                        1, null, weight("60", 8), null, WorkoutRecordSetStatus.PENDING, null);
        var start =
                new WorkoutRecordData.ExerciseData(
                        1,
                        null,
                        exerciseId,
                        "벤치프레스",
                        ExerciseRecordType.WEIGHT_REPS,
                        ExerciseWeightType.EXTERNAL,
                        90,
                        false,
                        List.of(startSet));
        return new WorkoutRecordData(
                99L,
                null,
                null,
                "상체",
                START,
                END,
                List.of(start),
                List.of(
                        exercise(
                                exerciseId,
                                1,
                                List.of(set(1, WorkoutRecordSetStatus.COMPLETED)),
                                false)));
    }

    public static WorkoutRecordData change(
            WorkoutRecordData data,
            LocalDateTime start,
            LocalDateTime end,
            List<WorkoutRecordData.ExerciseData> performed) {
        return new WorkoutRecordData(
                data.routineId(),
                data.scheduleId(),
                data.scheduledDateSnapshot(),
                data.routineNameSnapshot(),
                start,
                end,
                data.startComposition(),
                performed);
    }

    public static WorkoutRecordData dataWithChangedTarget(long exerciseId) {
        var original = data(exerciseId);
        var performedSet =
                new WorkoutRecordData.SetData(
                        1,
                        1,
                        weight("55", 8),
                        weight("55", 7),
                        WorkoutRecordSetStatus.COMPLETED,
                        START.plusMinutes(30));
        return change(
                original,
                START,
                END,
                List.of(exercise(exerciseId, 1, List.of(performedSet), false)));
    }
}
