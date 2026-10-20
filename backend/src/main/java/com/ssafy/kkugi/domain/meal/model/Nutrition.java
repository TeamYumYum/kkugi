package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 영양 정보. 칼로리(kcal)와 탄수화물·단백질·지방(g) 네 값이 항상 함께 다니며 0 이상이다.
 *
 * <p>칼로리는 정수, 나머지는 소수 첫째 자리로 화면과 같은 자릿수를 둔다. 생성자가 받은 값을 이 자릿수로 한 번 반올림(0.5는 올림)하므로, 항목 값을 더한 합계는
 * 화면에 보이는 항목 값의 합과 같다(Q-MEAL-19).
 */
public record Nutrition(
        BigDecimal kcal, BigDecimal carbohydrateG, BigDecimal proteinG, BigDecimal fatG) {

    static final int KCAL_SCALE = 0;
    static final int GRAM_SCALE = 1;

    public static final Nutrition ZERO =
            new Nutrition(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public Nutrition {
        kcal = normalize(kcal, KCAL_SCALE, "칼로리");
        carbohydrateG = normalize(carbohydrateG, GRAM_SCALE, "탄수화물");
        proteinG = normalize(proteinG, GRAM_SCALE, "단백질");
        fatG = normalize(fatG, GRAM_SCALE, "지방");
    }

    public Nutrition plus(Nutrition other) {
        return new Nutrition(
                kcal.add(other.kcal),
                carbohydrateG.add(other.carbohydrateG),
                proteinG.add(other.proteinG),
                fatG.add(other.fatG));
    }

    static BigDecimal normalize(BigDecimal value, int scale, String name) {
        if (value == null || value.signum() < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, name + "은(는) 0 이상이어야 한다");
        }
        return value.setScale(scale, RoundingMode.HALF_UP);
    }
}
