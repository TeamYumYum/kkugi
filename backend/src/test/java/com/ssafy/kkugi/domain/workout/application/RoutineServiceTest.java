package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

class RoutineServiceTest {
    private final RoutineRepository repository = mock(RoutineRepository.class);
    private final ExerciseRepository catalog = mock(ExerciseRepository.class);
    private final RoutineService service =
            new RoutineService(repository, catalog, mock(WorkoutScheduleRepository.class));
    private final RoutineQueryService queries = new RoutineQueryService(repository);

    @ParameterizedTest
    @CsvSource(
            value = {
                "WEIGHT_REPS,EXTERNAL,40,12,null",
                "REPS,NONE,null,12,null",
                "DURATION,NONE,null,null,30"
            },
            nullValues = "null")
    void usesCatalogPolicy(
            ExerciseRecordType recordType,
            ExerciseWeightType weightType,
            BigDecimal weight,
            Integer reps,
            Integer seconds) {
        Exercise exercise = exercise(1L, true, recordType, weightType);
        given(catalog.findAllById(any())).willReturn(List.of(exercise));
        given(repository.save(any())).willAnswer(call -> call.getArgument(0));
        Routine saved = service.create(10L, command(null, 1L, weight, reps, seconds));
        assertThat(saved.getExercises().getFirst().getRecordingPolicy().getRecordType())
                .isEqualTo(recordType);
        assertThat(saved.getExercises().getFirst().getRecordingPolicy().getWeightType())
                .isEqualTo(weightType);
        RoutineSetGoal goal = saved.getExercises().getFirst().getTargets().getFirst().getGoal();
        if (weight == null) {
            assertThat(goal.getTargetWeightKg()).isNull();
        } else {
            assertThat(goal.getTargetWeightKg()).isEqualByComparingTo(weight);
        }
        assertThat(goal.getTargetReps()).isEqualTo(reps);
        assertThat(goal.getTargetDurationSeconds()).isEqualTo(seconds);
        RoutineCommand invalid =
                switch (recordType) {
                    case WEIGHT_REPS -> command(null, 1L, weight, reps, 0);
                    case REPS -> command(null, 1L, BigDecimal.ZERO, reps, null);
                    case DURATION -> command(null, 1L, null, 1, seconds);
                };
        error(() -> service.create(10L, invalid), ErrorCode.WORKOUT_ROUTINE_INVALID);
    }

    @Test
    void rejectsUnavailableNewExercise() {
        given(catalog.findAllById(any())).willReturn(List.of());
        error(
                () -> service.create(10L, command(null, 1L, null, 12, null)),
                ErrorCode.WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE);
        given(catalog.findAllById(any()))
                .willReturn(
                        List.of(
                                exercise(
                                        1L,
                                        false,
                                        ExerciseRecordType.REPS,
                                        ExerciseWeightType.NONE)));
        error(
                () -> service.create(10L, command(null, 1L, null, 12, null)),
                ErrorCode.WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE);
        Exercise unmigrated = exercise(1L, false, ExerciseRecordType.REPS, ExerciseWeightType.NONE);
        ReflectionTestUtils.setField(unmigrated, "recordingPolicy", null);
        given(catalog.findAllById(any())).willReturn(List.of(unmigrated));
        error(
                () -> service.create(10L, command(null, 1L, null, 12, null)),
                ErrorCode.WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE);
    }

    @Test
    void retainsExistingInactiveExercise() {
        Exercise selected = exercise(1L, true, ExerciseRecordType.REPS, ExerciseWeightType.NONE);
        Routine existing =
                Routine.create(
                        10L,
                        "원본",
                        command(null, 1L, null, 12, null).exercises(),
                        Map.of(1L, selected));
        ReflectionTestUtils.setField(existing.getExercises().getFirst(), "id", 100L);
        ReflectionTestUtils.setField(selected, "active", false);
        given(repository.findOwnedForUpdate(7L, 10L)).willReturn(Optional.of(existing));
        given(catalog.findAllById(any())).willReturn(List.of(selected));
        service.replace(10L, 7L, command(100L, 1L, null, 20, null));
        assertThat(
                        existing.getExercises()
                                .getFirst()
                                .getTargets()
                                .getFirst()
                                .getGoal()
                                .getTargetReps())
                .isEqualTo(20);
        error(
                () -> service.replace(10L, 7L, command(null, 1L, null, 20, null)),
                ErrorCode.WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE);
        assertThat(
                        existing.getExercises()
                                .getFirst()
                                .getTargets()
                                .getFirst()
                                .getGoal()
                                .getTargetReps())
                .isEqualTo(20);
        // 카탈로그 방식 정정도 기존 항목의 선택 당시 기준을 덮어쓰지 않는다.
        ReflectionTestUtils.setField(
                selected,
                "recordingPolicy",
                new ExerciseRecordingPolicy(ExerciseRecordType.DURATION, ExerciseWeightType.NONE));
        service.replace(10L, 7L, command(100L, 1L, null, 21, null));
        assertThat(existing.getExercises().getFirst().getRecordingPolicy().getRecordType())
                .isEqualTo(ExerciseRecordType.REPS);
    }

    @Test
    void rejectsForeignOrDuplicateChildIdentity() {
        Exercise selected = exercise(1L, true, ExerciseRecordType.REPS, ExerciseWeightType.NONE);
        Routine existing =
                Routine.create(
                        10L,
                        "원본",
                        command(null, 1L, null, 12, null).exercises(),
                        Map.of(1L, selected));
        ReflectionTestUtils.setField(existing.getExercises().getFirst(), "id", 100L);
        given(repository.findOwnedForUpdate(7L, 10L)).willReturn(Optional.of(existing));
        given(catalog.findAllById(any())).willReturn(List.of(selected));
        error(
                () -> service.replace(10L, 7L, command(200L, 1L, null, 20, null)),
                ErrorCode.WORKOUT_ROUTINE_INVALID);
        error(
                () -> service.replace(10L, 7L, command(100L, 2L, null, 20, null)),
                ErrorCode.WORKOUT_ROUTINE_INVALID);
        var input = command(100L, 1L, null, 20, null).exercises().getFirst();
        error(
                () -> service.replace(10L, 7L, new RoutineCommand("중복", List.of(input, input))),
                ErrorCode.WORKOUT_ROUTINE_INVALID);
        assertThat(existing.getName()).isEqualTo("원본");
        assertThat(
                        existing.getExercises()
                                .getFirst()
                                .getTargets()
                                .getFirst()
                                .getGoal()
                                .getTargetReps())
                .isEqualTo(12);
    }

    @Test
    void hidesOtherMembersRoutine() {
        assertMissingFor(20L, 7L);
    }

    @Test
    void rejectsMissingRoutine() {
        assertMissingFor(10L, 999L);
    }

    private void assertMissingFor(Long member, Long id) {
        given(repository.findOwnedForUpdate(id, member)).willReturn(Optional.empty());
        given(repository.findByIdAndMemberId(id, member)).willReturn(Optional.empty());
        error(() -> queries.get(member, id), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(
                () -> service.replace(member, id, command(null, 1L, null, 12, null)),
                ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(() -> service.copyTarget(member, id, 1, 1), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
        error(() -> service.delete(member, id), ErrorCode.WORKOUT_ROUTINE_NOT_FOUND);
    }

    static RoutineCommand command(
            Long itemId, Long exerciseId, BigDecimal weight, Integer reps, Integer seconds) {
        return new RoutineCommand(
                "루틴",
                List.of(
                        new Routine.ExerciseInput(
                                itemId,
                                exerciseId,
                                90,
                                List.of(new Routine.GoalInput(weight, reps, seconds)))));
    }

    static Exercise exercise(
            Long id, boolean active, ExerciseRecordType record, ExerciseWeightType weight) {
        Exercise result =
                new Exercise(
                        "x" + id,
                        "종목" + id,
                        "exercise" + id,
                        BodyPart.CHEST,
                        Equipment.BARBELL,
                        active,
                        new ExerciseRecordingPolicy(record, weight));
        ReflectionTestUtils.setField(result, "id", id);
        return result;
    }

    static void error(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(code);
    }
}
