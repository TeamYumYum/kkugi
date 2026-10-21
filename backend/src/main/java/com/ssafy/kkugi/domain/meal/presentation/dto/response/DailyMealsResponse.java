package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.DailyMealsView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 한국 날짜 하루의 식사 목록과 하루 합계(REQ-MEAL-08). 기록이 없는 날은 빈 목록과 0 합계다. 폰은 이 응답을 기준 시각과 함께 캐시해 보여
 * 준다(REQ-NF-01, REQ-HOME-06).
 */
public record DailyMealsResponse(
        @Schema(
                        description = "조회한 날짜(한국 시간)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20")
                LocalDate date,
        @Schema(
                        description = "이 목록과 합계의 기준 시각. 서버가 읽기 시작한 한국 시각(+09:00)이다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20T21:05:13.482+09:00")
                OffsetDateTime asOf,
        @Schema(
                        description = "그날의 지우지 않은 식사. 식사한 시각 오름차순, 같으면 식사 ID 오름차순",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<MealDetailResponse> meals,
        @Schema(
                        description = "하루 합계. 식사별 합을 더한 값이라 화면의 음식별 값을 모두 더한 것과 같다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                MealNutritionValueResponse totalNutrition) {

    public static DailyMealsResponse from(DailyMealsView daily) {
        return new DailyMealsResponse(
                daily.date(),
                daily.asOf(),
                daily.meals().stream().map(MealDetailResponse::from).toList(),
                MealNutritionValueResponse.from(daily.totalNutrition()));
    }
}
