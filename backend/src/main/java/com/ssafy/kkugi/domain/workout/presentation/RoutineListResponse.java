package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.Routine;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record RoutineListResponse(
        @Schema(
                        description = "본인의 전체 루틴 구성. 루틴 ID 오름차순. 비어 있으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RoutineResponse> items) {

    public static RoutineListResponse from(List<Routine> routines) {
        return new RoutineListResponse(routines.stream().map(RoutineResponse::from).toList());
    }
}
