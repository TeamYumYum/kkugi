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
                        description = "추천 첫 음식. foods로 대체 예정. 음식이 없으면 null",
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
                OffsetDateTime asOf,
        @Schema(description = "생성 순서의 추천 장", requiredMode = Schema.RequiredMode.REQUIRED)
                java.util.List<Page> pages,
        @Schema(description = "남은 다시 추천 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
                int refreshRemaining,
        @Schema(description = "만료되지 않은 다시 추천 진행 여부", requiredMode = Schema.RequiredMode.REQUIRED)
                boolean refreshing,
        @Schema(
                        description = "마지막 다시 추천 결과. 만료는 AI_FAILED",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                com.ssafy.kkugi.domain.coaching.model.LastMealRefreshResult lastRefreshResult,
        @Schema(
                        description = "조회 시점 막힌 이유. 행이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                com.ssafy.kkugi.domain.coaching.model.LastMealRefreshBlockedReason
                        refreshBlockedReason,
        @Schema(description = "추천 음식 목록", requiredMode = Schema.RequiredMode.REQUIRED)
                java.util.List<Food> foods,
        @Schema(description = "가벼운 저녁 여부", requiredMode = Schema.RequiredMode.REQUIRED)
                boolean lightDinner,
        @Schema(description = "목표 90%까지 모자라는 영양소", requiredMode = Schema.RequiredMode.REQUIRED)
                java.util.List<Shortfall> shortfalls,
        @Schema(
                        description =
                                "미달 추천 여부. 기준을 맞추는 구성이 없어 가장 가까운 구성을 추천했으면 true다. 열량만 모자라면 shortfalls는 비어 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean insufficient) {
    static LastMealRecommendationResponse from(LastMealView view) {
        var item = view.item();
        var basis = view.basis();
        return new LastMealRecommendationResponse(
                view.status(),
                view.hidden(),
                item == null ? null : food(view.combo() == null ? item : view.combo().first()),
                item == null ? null : item.getReason(),
                basis == null ? null : basis(basis),
                view.asOf(),
                view.pages().stream()
                        .map(
                                p ->
                                        new Page(
                                                food(p.combo().first()),
                                                p.item().getReason(),
                                                basis(p.basis()),
                                                p.createdAt()
                                                        .atOffset(java.time.ZoneOffset.ofHours(9)),
                                                foods(p.combo()),
                                                p.combo().lightDinner(),
                                                shortfalls(p.combo()),
                                                p.combo().insufficient()))
                        .toList(),
                view.refreshRemaining(),
                view.refreshing(),
                view.lastRefreshResult(),
                view.refreshBlockedReason(),
                foods(view.combo()),
                view.combo() != null && view.combo().lightDinner(),
                shortfalls(view.combo()),
                view.combo() != null && view.combo().insufficient());
    }

    private static Food food(com.ssafy.kkugi.domain.coaching.model.LastMealItem item) {
        return new Food(
                item.getFoodId(),
                item.getFoodName(),
                item.getGrams(),
                item.getCount(),
                new Nutrition(
                        BigDecimal.valueOf(item.kcal()),
                        item.carbG(),
                        item.proteinG(),
                        item.fatG()),
                new Nutrition(
                        item.getKcalPer100g(),
                        item.getCarbPer100g(),
                        item.getProteinPer100g(),
                        item.getFatPer100g()));
    }

    private static java.util.List<Food> foods(
            com.ssafy.kkugi.domain.coaching.model.LastMealCombo combo) {
        return combo == null
                ? java.util.List.of()
                : combo.foods().stream().map(LastMealRecommendationResponse::food).toList();
    }

    private static java.util.List<Shortfall> shortfalls(
            com.ssafy.kkugi.domain.coaching.model.LastMealCombo combo) {
        return combo == null
                ? java.util.List.of()
                : combo.shortfalls().entrySet().stream()
                        .sorted(java.util.Map.Entry.comparingByKey())
                        .map(e -> new Shortfall(e.getKey(), e.getValue()))
                        .toList();
    }

    @Schema(name = "LastMealShortfall")
    public record Shortfall(
            @Schema(description = "미달 영양소", requiredMode = Schema.RequiredMode.REQUIRED)
                    LastMealMacro nutrient,
            @Schema(description = "목표 90%까지 모자라는 g", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal grams) {}

    private static Basis basis(com.ssafy.kkugi.domain.coaching.model.LastMealBasis basis) {
        return new Basis(basis.getTargetKcal(), basis.getIntakeKcal(), basis.deficientMacros());
    }

    @Schema(name = "LastMealPage")
    public record Page(
            @Schema(
                            description = "장에 저장한 첫 음식과 영양. foods로 대체 예정",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Food food,
            @Schema(description = "이 장의 추천 이유", requiredMode = Schema.RequiredMode.REQUIRED)
                    String reason,
            @Schema(description = "이 장의 판단 근거", requiredMode = Schema.RequiredMode.REQUIRED)
                    Basis basis,
            @Schema(
                            description = "장을 만든 한국 시각. 배치 장은 추천 행 생성 시각",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime createdAt,
            @Schema(description = "장에 저장한 음식 목록", requiredMode = Schema.RequiredMode.REQUIRED)
                    java.util.List<Food> foods,
            @Schema(description = "가벼운 저녁 여부", requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean lightDinner,
            @Schema(description = "목표 90%까지 모자라는 영양소", requiredMode = Schema.RequiredMode.REQUIRED)
                    java.util.List<Shortfall> shortfalls,
            @Schema(description = "미달 추천 여부", requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean insufficient) {}

    @Schema(name = "LastMealFood")
    public record Food(
            @Schema(description = "음식 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long foodId,
            @Schema(description = "저장된 음식 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String foodName,
            @Schema(description = "권장 양(g)", requiredMode = Schema.RequiredMode.REQUIRED) int grams,
            @Schema(
                            description = "명확한 개수. 해당 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer count,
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
