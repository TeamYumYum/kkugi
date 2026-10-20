package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 음식의 양. 그램 단위의 정수다. 음식 목록에 있는 음식은 1 이상 5000 이하이고(Q-MEAL-03), 목록에 없는 음식은 양을 받지 않아 0이다(Q-MEAL-07). 1
 * 이상인지는 음식 종류에 따른 규칙이라 음식 항목이 확인하고, 이 타입은 0 이상 5000 이하만 지킨다.
 *
 * <p>영양소의 질량(탄수화물·단백질·지방의 그램)은 소수이므로 이 타입을 쓰지 않는다.
 */
@Embeddable
public record FoodAmount(@Column(name = "grams", nullable = false) int grams) {

    static final int MAX = 5000;

    /** 회원이 양을 입력하는 것은 음식 목록에 있는 음식뿐이라, 안내는 그 범위로 한다. */
    static final String RANGE_MESSAGE = "양은 1g 이상 " + MAX + "g 이하여야 한다";

    /** 음식 목록에 없는 음식의 양. */
    public static final FoodAmount ZERO = new FoodAmount(0);

    public FoodAmount {
        if (grams < 0 || grams > MAX) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, RANGE_MESSAGE);
        }
    }

    boolean isZero() {
        return grams == 0;
    }
}
