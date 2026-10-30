package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 종목별 최근 수행 기록 조건(GET /api/v1/workout-sessions/recent-sets의 쿼리, S15P31E101-384). 누락·빈 값·50개 초과·숫자가
 * 아닌 값은 400 INVALID_INPUT이다.
 *
 * @param exerciseIds 조회할 종목 ID. 쉼표 구분 또는 반복. 겹치면 한 번만 본다
 */
public record WorkoutRecentSetRequest(
        @ArraySchema(
                        arraySchema =
                                @Schema(
                                        description = "조회할 종목 ID 1-50개. 겹치는 ID는 한 번만 본다",
                                        requiredMode = Schema.RequiredMode.REQUIRED),
                        minItems = 1,
                        maxItems = MAX_EXERCISES)
                @NotNull
                @Size(min = 1, max = MAX_EXERCISES)
                List<@NotNull Long> exerciseIds) {
    static final int MAX_EXERCISES = 50;
}
