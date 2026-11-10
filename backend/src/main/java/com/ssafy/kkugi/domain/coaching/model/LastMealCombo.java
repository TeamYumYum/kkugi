package com.ssafy.kkugi.domain.coaching.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 서버가 확정한 음식 조합과 미달 영양을 함께 전달한다(S15P31E101-583). 미달은 영양소가 모자라거나 열량이 하한에 못 미친 가장 가까운 구성이다. 열량만 모자라면
 * shortfalls가 비므로 미달 여부를 따로 둔다(리뷰 U6).
 */
public record LastMealCombo(
        List<LastMealItem> foods,
        boolean lightDinner,
        Map<LastMealMacro, BigDecimal> shortfalls,
        boolean insufficient) {
    public LastMealCombo(
            List<LastMealItem> foods,
            boolean lightDinner,
            Map<LastMealMacro, BigDecimal> shortfalls) {
        this(foods, lightDinner, shortfalls, !shortfalls.isEmpty());
    }

    public LastMealCombo {
        foods = List.copyOf(foods);
        shortfalls = Map.copyOf(shortfalls);
        if (foods.isEmpty() || foods.size() > 3)
            throw new IllegalArgumentException("음식은 1~3개여야 합니다");
    }

    public LastMealItem first() {
        return foods.getFirst();
    }

    public BigDecimal exactKcal() {
        return foods.stream().map(LastMealItem::exactKcal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
