package com.ssafy.kkugi.domain.coaching.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 회원이 목표를 직접 고칠 수 있는 범위(REQ-COACH-14, 구현 기준 1장 정책 6). 추천값의 80% 이상 120% 이하이고 성별 하한 이상이다. 양 끝을 포함한다.
 * 식단 스트릭을 조작하려고 그날 먹은 양에 목표를 맞추는 것을 막는다.
 *
 * @param minKcal 저장할 수 있는 가장 작은 정수 목표
 * @param maxKcal 저장할 수 있는 가장 큰 정수 목표
 */
public record ManualRange(int minKcal, int maxKcal) {

    static final BigDecimal LOWER = new BigDecimal("0.8");
    static final BigDecimal UPPER = new BigDecimal("1.2");

    static ManualRange of(BigDecimal recommendedKcal, Gender gender) {
        int lower =
                recommendedKcal.multiply(LOWER).setScale(0, RoundingMode.CEILING).intValueExact();
        int upper = recommendedKcal.multiply(UPPER).setScale(0, RoundingMode.FLOOR).intValueExact();
        int min = Math.max(lower, gender.minTargetKcal);
        // 성별이 바뀐 뒤 목표를 유지하면 추천값의 120%가 새 하한보다 낮을 수 있다. 그때도 하한 값 하나는 고를 수 있게 둔다(리뷰)
        return new ManualRange(min, Math.max(upper, min));
    }

    public boolean contains(int kcal) {
        return kcal >= minKcal && kcal <= maxKcal;
    }
}
