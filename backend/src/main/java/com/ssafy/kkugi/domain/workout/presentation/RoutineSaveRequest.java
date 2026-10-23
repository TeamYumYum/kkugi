package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.RoutineCommand;
import com.ssafy.kkugi.domain.workout.model.Routine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;

/** 구조만 검사한다. 이름·구성·목표의 업무 규칙은 기존 루틴 모델이 검증한다. */
public record RoutineSaveRequest(
        @Schema(
                        description = "루틴 이름. 공백만 허용하지 않으며 1-50 Unicode 코드 포인트. 중복 허용",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                String name,
        @Schema(
                        description = "순서 있는 전체 종목 구성. 하나 이상이며 배열 순서가 종목 순서다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                List<@NotNull @Valid ExerciseRequest> exercises) {

    public RoutineCommand toCommand() {
        return new RoutineCommand(name, exercises.stream().map(ExerciseRequest::toInput).toList());
    }

    @Schema(name = "RoutineExerciseRequest")
    public record ExerciseRequest(
            @Schema(
                            description = "유지할 기존 종목 항목 ID. 생성·신규 추가 시 생략/null. 빠진 항목은 삭제한다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Long routineExerciseId,
            @Schema(
                            description = "카탈로그 종목 ID. 기존 항목 ID를 유지하면 종목을 바꿀 수 없다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    Long exerciseId,
            @Schema(
                            description = "휴식(초). 생략/null이면 90초",
                            minimum = "0",
                            maximum = "3600",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer restSeconds,
            @Schema(
                            description =
                                    "전체 세트 목표. 하나 이상이며 배열 순서가 세트 순서다. 목표 복사는 같은 값을 새 원소로 추가한다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    List<@NotNull @Valid TargetRequest> targets) {

        Routine.ExerciseInput toInput() {
            return new Routine.ExerciseInput(
                    routineExerciseId,
                    exerciseId,
                    restSeconds,
                    targets.stream().map(TargetRequest::toInput).toList());
        }
    }

    @Schema(name = "RoutineTargetRequest")
    public record TargetRequest(
            @Schema(
                            description = "WEIGHT_REPS에만 필수인 목표 kg. 유효 소수 둘째 자리까지. 다른 방식은 null",
                            minimum = "0",
                            maximum = "1000",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    BigDecimal targetWeightKg,
            @Schema(
                            description = "WEIGHT_REPS·REPS에만 필수인 목표 횟수. DURATION은 null",
                            minimum = "1",
                            maximum = "999",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer targetReps,
            @Schema(
                            description = "DURATION에만 필수인 목표 초. 다른 방식은 null",
                            minimum = "1",
                            maximum = "86400",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                    Integer targetDurationSeconds) {

        Routine.GoalInput toInput() {
            return new Routine.GoalInput(targetWeightKg, targetReps, targetDurationSeconds);
        }
    }
}
