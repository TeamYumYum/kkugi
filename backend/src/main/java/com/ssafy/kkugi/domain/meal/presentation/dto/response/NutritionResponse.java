package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.Nutrition;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 어떤 양에 대한 영양. 칼로리는 정수, 탄수화물·단백질·지방은 소수 첫째 자리로 반올림한 값이며 화면에 그대로 보인다(Q-MEAL-19). */
public record NutritionResponse(
        @Schema(
                        description = "칼로리(kcal). 정수",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "273")
                BigDecimal kcal,
        @Schema(
                        description = "탄수화물(g). 소수 첫째 자리",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "59.0")
                BigDecimal carbohydrateG,
        @Schema(
                        description = "단백질(g). 소수 첫째 자리",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "5.3")
                BigDecimal proteinG,
        @Schema(
                        description = "지방(g). 소수 첫째 자리",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0.6")
                BigDecimal fatG) {

    public static NutritionResponse from(Nutrition nutrition) {
        return new NutritionResponse(
                nutrition.kcal(),
                nutrition.carbohydrateG(),
                nutrition.proteinG(),
                nutrition.fatG());
    }
}
