package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.FoodSearchResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 음식 검색 결과와 페이지 정보. */
public record FoodSearchResponse(
        @Schema(
                        description =
                                "현재 페이지의 음식. 최대 20개이고 없으면 빈 배열이다. 공백과 대소문자를 무시한 이름의 정확 일치, 앞부분 일치, 부분 일치, 업체명만 일치 순이다."
                                        + " 같은 등급은 업체 없는 음식, 짧은 이름, 이름, ID 순이다. 이름순은 서버 DB의 정렬 규칙"
                                        + "(MySQL utf8mb4_0900_ai_ci)을 따르므로 기호가 섞인 이름은 코드 포인트 순서와 다를 수 있다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<FoodResponse> items,
        @Schema(description = "현재 페이지 번호. 0부터 시작", requiredMode = Schema.RequiredMode.REQUIRED)
                int page,
        @Schema(description = "페이지 크기", requiredMode = Schema.RequiredMode.REQUIRED) int size,
        @Schema(description = "검색 조건에 맞는 음식 전체 건수", requiredMode = Schema.RequiredMode.REQUIRED)
                long totalElements) {

    public static FoodSearchResponse from(FoodSearchResult foods) {
        return new FoodSearchResponse(
                foods.items().stream().map(FoodResponse::from).toList(),
                foods.page(),
                foods.size(),
                foods.totalElements());
    }
}
