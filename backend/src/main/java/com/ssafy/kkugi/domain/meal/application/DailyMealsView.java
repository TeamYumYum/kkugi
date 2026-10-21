package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Nutrition;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 한국 날짜 하루의 식사 목록과 하루 합계. 합계는 각 식사의 합을 더한 값이라 화면에 보이는 음식별 값을 모두 더한 것과 같다(Q-MEAL-19).
 *
 * @param meals 식사한 시각 오름차순
 * @param asOf 서버가 읽기 시작한 한국 시각(+09:00)
 */
public record DailyMealsView(
        LocalDate date, List<MealDetailView> meals, Nutrition totalNutrition, OffsetDateTime asOf) {

    static DailyMealsView of(LocalDate date, List<MealDetailView> meals, OffsetDateTime asOf) {
        Nutrition total =
                meals.stream()
                        .map(MealDetailView::totalNutrition)
                        .reduce(Nutrition.ZERO, Nutrition::plus);
        return new DailyMealsView(date, meals, total, asOf);
    }
}
