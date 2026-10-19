package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 영양 정보. 칼로리(kcal)와 탄수화물·단백질·지방(g) 네 값이 항상 함께 다니며, 0 이상이고 소수 둘째 자리까지 둔다(Q-MEAL-19).
 *
 * <p>화면에 보일 때의 반올림(칼로리 정수, 나머지 소수 첫째 자리)은 폰이 한다. 서버는 둘째 자리 값을 그대로 더한다.
 */
public record Nutrition(
        BigDecimal kcal, BigDecimal carbohydrateG, BigDecimal proteinG, BigDecimal fatG) {

    static final int SCALE = 2;

    public static final Nutrition ZERO =
            new Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public Nutrition {
        kcal = normalize(kcal, "칼로리");
        carbohydrateG = normalize(carbohydrateG, "탄수화물");
        proteinG = normalize(proteinG, "단백질");
        fatG = normalize(fatG, "지방");
    }

    public Nutrition plus(Nutrition other) {
        return new Nutrition(
                kcal.add(other.kcal),
                carbohydrateG.add(other.carbohydrateG),
                proteinG.add(other.proteinG),
                fatG.add(other.fatG));
    }

    static BigDecimal normalize(BigDecimal value, String name) {
        if (value == null || value.signum() < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, name + "은(는) 0 이상이어야 한다");
        }
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }
}
