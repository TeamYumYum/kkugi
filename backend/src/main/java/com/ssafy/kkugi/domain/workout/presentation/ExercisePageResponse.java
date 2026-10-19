package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.Exercise;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.springframework.data.domain.Page;

/** API 규약 4장의 목록 형식. 공통 타입이 생기기 전까지 Workout 안에 둔다. */
public record ExercisePageResponse(
        @Schema(
                        description = "이 페이지의 운동. 한국어 이름순",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<ExerciseResponse> items,
        @Schema(
                        description = "페이지 번호. 0부터",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int page,
        @Schema(
                        description = "페이지 크기",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int size,
        @Schema(
                        description = "조건에 맞는 운동 전체 수",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long totalElements) {

    public static ExercisePageResponse from(Page<Exercise> exercises) {
        return new ExercisePageResponse(
                exercises.map(ExerciseResponse::from).getContent(),
                exercises.getNumber(),
                exercises.getSize(),
                exercises.getTotalElements());
    }
}
