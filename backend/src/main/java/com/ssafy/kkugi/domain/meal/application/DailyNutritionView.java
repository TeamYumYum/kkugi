package com.ssafy.kkugi.domain.meal.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Coaching 주간 리포트용 하루 섭취 합계(S15P31E101-460 D1). 하루 목록과 같은 합계 규칙(반올림한 항목 값의 합, Q-MEAL-19)을 쓴다. Meal
 * 모델 타입을 내보내지 않으려고 숫자만 담는다.
 *
 * @param date 식사한 시각의 한국 날짜
 * @param mealCount 그날 지우지 않은 식사 수. 0이면 그날은 식사를 기록하지 않은 날이다
 * @param kcal 칼로리 합계(정수)
 * @param carbohydrateG 탄수화물 합계(g, 소수 첫째 자리)
 * @param proteinG 단백질 합계(g, 소수 첫째 자리)
 * @param fatG 지방 합계(g, 소수 첫째 자리)
 */
public record DailyNutritionView(
        LocalDate date,
        int mealCount,
        int kcal,
        BigDecimal carbohydrateG,
        BigDecimal proteinG,
        BigDecimal fatG) {}
