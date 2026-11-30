package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.ChangedMeal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/** 고친 뒤 식사의 현재 값. 영양 값의 소수 자릿수는 계약이 아니다. */
public record ChangedMealResponse(
        @Schema(description = "식사 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "42")
                long id,
        @Schema(
                        description = "폰이 만든 식사 ID(UUID)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90")
                String clientUuid,
        @Schema(
                        description = "수정·삭제 때 If-Match로 보내는 행 버전",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1")
                long version,
        @Schema(
                        description = "식사한 시각(한국 시간, +09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20T12:30:00+09:00")
                OffsetDateTime eatenAt,
        @Schema(description = "식사 구분", requiredMode = Schema.RequiredMode.REQUIRED)
                MealType mealType,
        @Schema(description = "음식 항목. 보낸 순서대로", requiredMode = Schema.RequiredMode.REQUIRED)
                List<ChangedMealItemResponse> items,
        @Schema(
                        description = "항목 영양의 합. 음식 목록에 없는 음식은 0이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                ChangedMealNutritionResponse totalNutrition,
        @Schema(
                        description = "사진과 원본 인식. 일반 식사는 null",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                MealPhotoResponse photo) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static ChangedMealResponse from(ChangedMeal meal) {
        return new ChangedMealResponse(
                meal.id(),
                meal.clientUuid(),
                meal.version(),
                meal.eatenAt().atZone(SEOUL).toOffsetDateTime(),
                meal.mealType(),
                meal.items().stream().map(ChangedMealItemResponse::from).toList(),
                ChangedMealNutritionResponse.from(meal.totalNutrition()),
                MealPhotoResponse.from(meal.photo()));
    }

    /** 음식 항목 하나. 음식 목록에 없는 음식은 음식 ID가 없고 양과 영양이 0이다. */
    public record ChangedMealItemResponse(
            @Schema(
                            description = "음식 목록의 음식 ID. 목록에 없는 음식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long foodId,
            @Schema(
                            description = "음식 이름",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "할머니 손만두")
                    String foodName,
            @Schema(
                            description = "양(그램). 목록에 없는 음식은 0",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    int grams,
            @Schema(
                            description = "음식 목록에 있는 음식인지. false면 화면에 영양 정보 없음을 표시한다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean listed,
            @Schema(description = "이 항목의 영양", requiredMode = Schema.RequiredMode.REQUIRED)
                    ChangedMealNutritionResponse nutrition,
            @Schema(
                            description = "인식 후보의 영역 번호. 후보에서 온 항목만 있다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer candidateRegionNo,
            @Schema(
                            description = "인식 후보의 영역 안 순번. 후보에서 온 항목만 있다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer candidateRank) {

        static ChangedMealItemResponse from(MealItem item) {
            return new ChangedMealItemResponse(
                    item.getFoodId(),
                    item.getFoodName(),
                    item.getAmount().grams(),
                    item.isListed(),
                    ChangedMealNutritionResponse.from(item.nutrition()),
                    item.getCandidateRegionNo(),
                    item.getCandidateRank());
        }
    }

    /** 영양 네 값. 칼로리는 정수, 나머지는 소수 첫째 자리 그램이다(Q-MEAL-19). */
    public record ChangedMealNutritionResponse(
            @Schema(
                            description = "칼로리(kcal)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal kcal,
            @Schema(
                            description = "탄수화물(g)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal carbohydrateG,
            @Schema(
                            description = "단백질(g)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal proteinG,
            @Schema(
                            description = "지방(g)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0")
                    BigDecimal fatG) {

        static ChangedMealNutritionResponse from(Nutrition nutrition) {
            return new ChangedMealNutritionResponse(
                    nutrition.kcal(),
                    nutrition.carbohydrateG(),
                    nutrition.proteinG(),
                    nutrition.fatG());
        }
    }
}
