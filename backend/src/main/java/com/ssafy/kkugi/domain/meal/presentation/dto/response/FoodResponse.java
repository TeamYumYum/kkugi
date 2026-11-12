package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.FoodSearchResult;
import io.swagger.v3.oas.annotations.media.Schema;

/** 음식 목록의 음식 하나. 식사를 저장할 때 이 ID와 양을 보낸다. */
public record FoodResponse(
        @Schema(
                        description = "음식 ID. 식사 항목이 이 값으로 음식 목록의 음식을 가리킨다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long id,
        @Schema(
                        description = "음식 이름. 화면에 보이는 이름",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "김밥")
                String name,
        @Schema(
                        description = "100그램당 영양. 양을 곱한 영양은 서버가 식사를 저장할 때 다시 계산한다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                FoodNutritionResponse nutritionPer100g,
        @Schema(
                        description =
                                "기준 중량(g). 개인 음식은 만들 때의 1회 섭취량이다. 모르면 null이며 폰은 100g을 입력 기본값으로 쓴다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "200")
                Integer servingGrams,
        @Schema(
                        description = "요청한 회원이 만든 개인 음식인지. 개인 음식은 만든 회원에게만 보인다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean owned) {

    public static FoodResponse from(FoodSearchResult.Item food) {
        return new FoodResponse(
                food.id(),
                food.name(),
                FoodNutritionResponse.from(food.nutritionPer100g()),
                food.servingGrams(),
                food.owned());
    }
}
