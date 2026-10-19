package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 음식의 양. 그램 단위의 정수이고 1 이상 5000 이하다(Q-MEAL-03).
 *
 * <p>영양소의 질량(탄수화물·단백질·지방의 그램)은 소수이고 0을 허용하므로 이 타입을 쓰지 않는다.
 */
@Embeddable
public record FoodAmount(@Column(name = "grams", nullable = false) int grams) {

    static final int MIN = 1;
    static final int MAX = 5000;

    public FoodAmount {
        if (grams < MIN || grams > MAX) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "양은 " + MIN + "g 이상 " + MAX + "g 이하여야 한다");
        }
    }
}
