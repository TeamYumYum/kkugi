package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 음식의 100그램당 영양. 음식 목록의 값 그대로이며 소수 둘째 자리까지다. */
public record FoodNutritionResponse(
        @Schema(
                        description = "100그램당 칼로리(kcal)",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "140.00")
                BigDecimal kcal,
        @Schema(
                        description = "100그램당 탄수화물(g)",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "19.98")
                BigDecimal carbohydrateG,
        @Schema(
                        description = "100그램당 단백질(g)",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "4.84")
                BigDecimal proteinG,
        @Schema(
                        description = "100그램당 지방(g)",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "4.55")
                BigDecimal fatG) {

    public static FoodNutritionResponse from(NutritionPer100g nutrition) {
        return new FoodNutritionResponse(
                nutrition.kcal(),
                nutrition.carbohydrateG(),
                nutrition.proteinG(),
                nutrition.fatG());
    }
}
