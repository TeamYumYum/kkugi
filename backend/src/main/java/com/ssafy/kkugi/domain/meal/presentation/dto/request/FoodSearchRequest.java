package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 음식 검색 조건(GET /api/v1/foods의 쿼리). 앞뒤 공백을 지운 검색어가 비었거나 50자를 넘으면 400 INVALID_INPUT이다.
 *
 * @param keyword 음식 이름이나 업체명의 일부. 한 글자 이상이고 대소문자와 공백을 무시한다. 50자는 식사 항목의 음식 이름 상한과 같다
 */
public record FoodSearchRequest(
        @Schema(
                        description = "음식 이름이나 업체명의 일부. 한 글자 이상이고 대소문자와 공백을 무시한다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        minLength = 1,
                        maxLength = 50,
                        example = "김밥")
                @NotBlank
                @Size(min = 1, max = 50)
                String keyword,
        @Schema(
                        description = "페이지 번호. 0부터 시작",
                        defaultValue = "0",
                        minimum = "0",
                        maximum = "10000")
                @Min(0)
                @Max(10_000)
                Integer page,
        @Schema(description = "페이지 크기. 최대 20개", defaultValue = "20", minimum = "1", maximum = "20")
                @Min(1)
                @Max(20)
                Integer size) {

    public FoodSearchRequest {
        keyword = keyword == null ? null : keyword.replaceAll("(?U)^\\s+|\\s+$", "");
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
    }
}
