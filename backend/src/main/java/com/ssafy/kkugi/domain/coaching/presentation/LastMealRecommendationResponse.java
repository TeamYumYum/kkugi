package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.LastMealView;
import com.ssafy.kkugi.domain.coaching.model.LastMealMacro;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Set;

/** 추천의 시점 값과 조회 시 숨김 여부(S15P31E101-476 D8). */
public record LastMealRecommendationResponse(
        @Schema(description = "공개 추천 상태", requiredMode = Schema.RequiredMode.REQUIRED)
                LastMealView.Status status,
        @Schema(
                        description = "기준 시각 이후 먹은 식사나 추천을 만든 뒤 기록한 그날 식사가 있으면 true",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean hidden,
        @Schema(
                        description = "추천 음식. 음식이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Food food,
        @Schema(
                        description = "추천 이유. 음식이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String reason,
        @Schema(
                        description = "저장된 판단 근거. 행이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Basis basis,
        @Schema(description = "조회 기준 한국 시각", requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime asOf) {
    static LastMealRecommendationResponse from(LastMealView view) {
        var item = view.item();
        var basis = view.basis();
        return new LastMealRecommendationResponse(
                view.status(),
                view.hidden(),
                item == null
                        ? null
                        : new Food(
                                item.getFoodId(),
                                item.getFoodName(),
                                item.getGrams(),
                                new Nutrition(
                                        BigDecimal.valueOf(item.kcal()),
                                        item.carbG(),
                                        item.proteinG(),
                                        item.fatG()),
                                new Nutrition(
                                        item.getKcalPer100g(),
                                        item.getCarbPer100g(),
                                        item.getProteinPer100g(),
                                        item.getFatPer100g())),
                item == null ? null : item.getReason(),
                basis == null
                        ? null
                        : new Basis(
                                basis.getTargetKcal(),
                                basis.getIntakeKcal(),
                                basis.deficientMacros()),
                view.asOf());
    }

    @Schema(name = "LastMealFood")
    public record Food(
            @Schema(description = "음식 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long foodId,
            @Schema(description = "저장된 음식 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String foodName,
            @Schema(description = "권장 양(g)", requiredMode = Schema.RequiredMode.REQUIRED) int grams,
            @Schema(
                            description = "권장 양의 영양",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            ref = "#/components/schemas/NutritionResponse")
                    Nutrition nutrition,
            @Schema(
                            description = "저장된 100g당 영양",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            ref = "#/components/schemas/FoodNutritionResponse")
                    Nutrition nutritionPer100g) {}

    /** 다른 컨텍스트의 표현 타입에 의존하지 않고 기존 영양 스키마를 재사용한다. */
    public record Nutrition(
            BigDecimal kcal, BigDecimal carbohydrateG, BigDecimal proteinG, BigDecimal fatG) {}

    @Schema(name = "LastMealBasis")
    public record Basis(
            @Schema(description = "기준 kcal", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal targetKcal,
            @Schema(description = "판단 당시 섭취 kcal", requiredMode = Schema.RequiredMode.REQUIRED)
                    int intakeKcal,
            @Schema(description = "판단 당시 부족한 영양소", requiredMode = Schema.RequiredMode.REQUIRED)
                    Set<LastMealMacro> deficientNutrients) {}
}
