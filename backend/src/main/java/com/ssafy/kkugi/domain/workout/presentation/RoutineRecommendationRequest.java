package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.WorkoutStyle;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 루틴 추천 미리보기 조건(GET /api/v1/routine-recommendations의 쿼리). 누락·범위 밖·모르는 값은 400 INVALID_INPUT이다. */
public record RoutineRecommendationRequest(
        @Schema(
                        description = "주당 운동 횟수",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        minimum = "1",
                        maximum = "7",
                        example = "3")
                @NotNull
                @Min(1)
                @Max(7)
                Integer timesPerWeek,
        @Schema(description = "운동 방식. 전신 또는 분할", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                WorkoutStyle style) {}
