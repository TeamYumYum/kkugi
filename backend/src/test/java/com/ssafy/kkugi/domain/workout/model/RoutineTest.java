package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RoutineTest {
    private final ExerciseRecordingPolicy policy =
            new ExerciseRecordingPolicy(
                    ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL);
    private final Exercise exercise =
            new Exercise("r1", "벤치", "bench", BodyPart.CHEST, Equipment.BARBELL, true, policy);

    @Test
    void copyTargetIsIndependent() {
        Routine routine = create("루틴", null);
        RoutineExercise item = routine.getExercises().getFirst();
        // 생성 직후에는 DB 식별자가 없으므로 도메인 내부 복사는 순번으로 지정한다.
        routine.copyTarget(1, 1);
        assertThat(item.getTargets()).hasSize(2);
        var inputs =
                List.of(
                        new Routine.ExerciseInput(
                                null, 1L, 90, List.of(goal("40", 12), goal("65", 6))));
        routine.replace("루틴", inputs, Map.of(1L, exercise));
        assertThat(
                        routine.getExercises()
                                .getFirst()
                                .getTargets()
                                .get(0)
                                .getGoal()
                                .getTargetWeightKg())
                .isEqualByComparingTo("40");
        assertThat(
                        routine.getExercises()
                                .getFirst()
                                .getTargets()
                                .get(1)
                                .getGoal()
                                .getTargetWeightKg())
                .isEqualByComparingTo("65");
    }

    @ParameterizedTest
    @CsvSource({"-1,false", "0,true", "90,true", "3600,true", "3601,false"})
    void checksRestAndDefault(int seconds, boolean valid) {
        assertThat(create("루틴", null).getExercises().getFirst().getRestSeconds()).isEqualTo(90);
        if (valid) {
            assertThat(create("루틴", seconds).getExercises().getFirst().getRestSeconds())
                    .isEqualTo(seconds);
        } else {
            invalid(() -> create("루틴", seconds));
        }
    }

    @Test
    void rejectsInvalidStructure() {
        invalid(() -> create(null, 90));
        invalid(() -> create("  ", 90));
        invalid(() -> create("가".repeat(51), 90));
        invalid(() -> Routine.create(1L, "루틴", List.of(), Map.of()));
        invalid(() -> Routine.create(1L, "루틴", null, Map.of()));
        invalid(
                () ->
                        Routine.create(
                                1L,
                                "루틴",
                                List.of(new Routine.ExerciseInput(null, 1L, 90, List.of())),
                                Map.of(1L, exercise)));
        assertThat(create("가", 90).getName()).isEqualTo("가");
        assertThat(create("가".repeat(50), 90).getName()).hasSize(50);
    }

    private Routine create(String name, Integer rest) {
        return Routine.create(
                1L,
                name,
                List.of(new Routine.ExerciseInput(null, 1L, rest, List.of(goal("40", 12)))),
                Map.of(1L, exercise));
    }

    private static Routine.GoalInput goal(String weight, int reps) {
        return new Routine.GoalInput(new BigDecimal(weight), reps, null);
    }

    private static void invalid(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WORKOUT_ROUTINE_INVALID);
    }
}
