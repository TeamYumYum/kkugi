package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.MealDetailView;
import com.ssafy.kkugi.domain.meal.model.MealType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

/** 식사 하나의 현재 값(REQ-MEAL-08). 영양 값의 소수 자릿수는 계약이 아니다. */
public record MealDetailResponse(
        @Schema(description = "식사 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "42")
                long id,
        @Schema(
                        description = "폰이 만든 식사 ID(UUID)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90")
                String clientUuid,
        @Schema(
                        description = "식사한 시각(한국 시간, +09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20T12:30:00+09:00")
                OffsetDateTime eatenAt,
        @Schema(description = "식사 구분", requiredMode = Schema.RequiredMode.REQUIRED)
                MealType mealType,
        @Schema(description = "음식 항목. 저장한 순서대로", requiredMode = Schema.RequiredMode.REQUIRED)
                List<MealDetailItemResponse> items,
        @Schema(
                        description = "항목 영양의 합. 음식 목록에 없는 음식은 0이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                MealNutritionValueResponse totalNutrition) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static MealDetailResponse from(MealDetailView meal) {
        return new MealDetailResponse(
                meal.id(),
                meal.clientUuid(),
                meal.eatenAt().atZone(SEOUL).toOffsetDateTime(),
                meal.mealType(),
                meal.items().stream().map(MealDetailItemResponse::from).toList(),
                MealNutritionValueResponse.from(meal.totalNutrition()));
    }
}
