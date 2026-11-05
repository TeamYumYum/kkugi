package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.SaveExercise;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.SaveRoutine;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 구조만 검사한다. 키·자리와 운동의 업무 규칙은 서비스가 검사한다. */
public record RoutineRecommendationSaveRequest(
        @Schema(description = "저장할 추천 루틴. 1-10개", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Size(min = 1, max = 10)
                List<@NotNull @Valid RoutineRequest> routines) {

    public List<SaveRoutine> toSelection() {
        return routines.stream().map(RoutineRequest::toSaveRoutine).toList();
    }

    @Schema(name = "RecommendedRoutineSaveRequest")
    public record RoutineRequest(
            @Schema(
                            description = "미리보기의 루틴 키. 한 요청에 같은 키는 한 번만",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "FULL_A")
                    @NotBlank
                    String key,
            @Schema(
                            description =
                                    "남길 종목. 1-10개. 뺀 자리는 보내지 않고, 바꾼 종목은 같은 자리에 새 exerciseId를 보낸다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    @Size(min = 1, max = 10)
                    List<@NotNull @Valid ExerciseRequest> exercises) {

        SaveRoutine toSaveRoutine() {
            return new SaveRoutine(key, exercises.stream().map(ExerciseRequest::toSave).toList());
        }
    }

    @Schema(name = "RecommendedExerciseSaveRequest")
    public record ExerciseRequest(
            @Schema(
                            description = "미리보기의 자리 번호. 한 루틴 안에서 한 번만",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            minimum = "1")
                    @NotNull
                    @Min(1)
                    Integer slot,
            @Schema(description = "카탈로그 종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    @NotNull
                    Long exerciseId) {

        SaveExercise toSave() {
            return new SaveExercise(slot, exerciseId);
        }
    }
}
