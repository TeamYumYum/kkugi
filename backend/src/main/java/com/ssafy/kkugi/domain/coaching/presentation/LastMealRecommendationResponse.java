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
        @Schema(description = "기준 시각 이후 식사가 있으면 true", requiredMode = Schema.RequiredMode.REQUIRED)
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
                                item.kcal(),
                                item.carbG(),
                                item.proteinG(),
                                item.fatG(),
                                item.getKcalPer100g(),
                                item.getCarbPer100g(),
                                item.getProteinPer100g(),
                                item.getFatPer100g()),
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
            @Schema(description = "음식 ID", requiredMode = Schema.RequiredMode.REQUIRED) long foodId,
            @Schema(description = "저장된 음식 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String name,
            @Schema(description = "권장 양(g)", requiredMode = Schema.RequiredMode.REQUIRED) int grams,
            @Schema(description = "권장 양의 kcal", requiredMode = Schema.RequiredMode.REQUIRED)
                    int kcal,
            @Schema(description = "권장 양의 탄수화물(g)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal carbG,
            @Schema(description = "권장 양의 단백질(g)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal proteinG,
            @Schema(description = "권장 양의 지방(g)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal fatG,
            @Schema(description = "저장된 100g당 kcal", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal kcalPer100g,
            @Schema(description = "저장된 100g당 탄수화물(g)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal carbPer100g,
            @Schema(description = "저장된 100g당 단백질(g)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal proteinPer100g,
            @Schema(description = "저장된 100g당 지방(g)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal fatPer100g) {}

    @Schema(name = "LastMealBasis")
    public record Basis(
            @Schema(description = "기준 kcal", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal targetKcal,
            @Schema(description = "판단 당시 섭취 kcal", requiredMode = Schema.RequiredMode.REQUIRED)
                    int intakeKcal,
            @Schema(description = "판단 당시 부족한 영양소", requiredMode = Schema.RequiredMode.REQUIRED)
                    Set<LastMealMacro> deficientNutrients) {}
}
