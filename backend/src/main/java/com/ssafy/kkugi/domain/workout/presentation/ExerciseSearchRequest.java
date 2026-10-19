package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 운동 목록 검색 조건(GET /api/v1/exercises의 쿼리). 모르는 부위나 범위를 벗어난 page·size는 400 INVALID_INPUT이다.
 *
 * @param keyword 한국어 이름이나 영어 이름의 일부. 비어 있으면 조건 없음
 * @param bodyPart 부위. 없으면 전체
 * @param page 0부터. 없으면 0. offset이 int를 넘지 않도록 상한을 둔다
 * @param size 1-100. 없으면 20(API 규약 4장)
 */
public record ExerciseSearchRequest(
        @Schema(
                        description = "한국어 이름이나 영어 이름의 일부. 대소문자와 앞뒤 공백을 무시한다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        example = "벤치")
                String keyword,
        @Schema(
                        description = "부위. 없으면 전체",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                BodyPart bodyPart,
        @Schema(
                        description = "페이지 번호. 0부터",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        defaultValue = "0",
                        minimum = "0",
                        maximum = "10000")
                @Min(0)
                @Max(MAX_PAGE)
                Integer page,
        @Schema(
                        description = "페이지 크기",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        defaultValue = "20",
                        minimum = "1",
                        maximum = "100")
                @Min(1)
                @Max(100)
                Integer size) {

    private static final int MAX_PAGE = 10_000;
    private static final int DEFAULT_SIZE = 20;

    public ExerciseSearchRequest {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }
}
