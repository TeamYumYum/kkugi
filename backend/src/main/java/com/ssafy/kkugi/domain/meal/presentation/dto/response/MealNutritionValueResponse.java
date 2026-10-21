package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.Nutrition;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 영양 네 값. 칼로리는 정수, 나머지는 소수 첫째 자리 그램이다(Q-MEAL-19). */
public record MealNutritionValueResponse(
        @Schema(
                        description = "칼로리(kcal)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "273")
                BigDecimal kcal,
        @Schema(
                        description = "탄수화물(g)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "59.0")
                BigDecimal carbohydrateG,
        @Schema(
                        description = "단백질(g)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "5.3")
                BigDecimal proteinG,
        @Schema(description = "지방(g)", requiredMode = Schema.RequiredMode.REQUIRED, example = "0.6")
                BigDecimal fatG) {

    static MealNutritionValueResponse from(Nutrition nutrition) {
        return new MealNutritionValueResponse(
                nutrition.kcal(),
                nutrition.carbohydrateG(),
                nutrition.proteinG(),
                nutrition.fatG());
    }
}
