package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.Routine;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record RoutineListResponse(
        @Schema(
                        description =
                                "루틴 구성 목록. 루틴 ID 오름차순. 목록 조회는 본인의 전체 루틴이고 추천 루틴 저장은 이번에 만든 루틴만이다. 비어 있으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RoutineResponse> items) {

    public static RoutineListResponse from(List<Routine> routines) {
        return new RoutineListResponse(routines.stream().map(RoutineResponse::from).toList());
    }
}
