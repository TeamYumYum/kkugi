package com.ssafy.kkugi.domain.meal.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class NutritionTest {

    // T2
    @Test
    void 음수는_만들어지지_않는다() {
        assertThatThrownBy(() -> nutrition("100", "10", "-3", "5"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    // T3
    @Test
    void 더하면_네_값이_각각_더해진다() {
        Nutrition sum =
                nutrition("400", "50.0", "20.0", "10.0")
                        .plus(nutrition("650", "80.0", "30.0", "20.0"));

        assertThat(sum).isEqualTo(nutrition("1050", "130.0", "50.0", "30.0"));
        assertThat(sum.kcal().scale()).isEqualTo(0);
        assertThat(sum.proteinG().scale()).isEqualTo(1);
    }

    static Nutrition nutrition(String kcal, String carbohydrate, String protein, String fat) {
        return new Nutrition(
                new BigDecimal(kcal),
                new BigDecimal(carbohydrate),
                new BigDecimal(protein),
                new BigDecimal(fat));
    }
}
