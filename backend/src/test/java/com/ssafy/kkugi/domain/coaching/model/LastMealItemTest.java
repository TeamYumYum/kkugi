package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class LastMealItemTest {
    private LastMealItem item(String reason) {
        return new LastMealItem(
                1L,
                "닭가슴살",
                150,
                new BigDecimal("165"),
                BigDecimal.ZERO,
                new BigDecimal("31"),
                new BigDecimal("3.6"),
                reason);
    }

    @Test
    void computesNutritionFromPer100g() {
        LastMealItem item = item("단백질을 채워요");
        assertThat(item.kcal()).isEqualTo(248);
        assertThat(item.carbG()).isEqualByComparingTo("0.0");
        assertThat(item.proteinG()).isEqualByComparingTo("46.5");
        assertThat(item.fatG()).isEqualByComparingTo("5.4");
    }

    @Test
    void reasonLength() {
        assertThatThrownBy(() -> item("")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> item("가".repeat(201))).isInstanceOf(BusinessException.class);
        assertThat(item("가").getReason()).hasSize(1);
        assertThat(item("가".repeat(200)).getReason()).hasSize(200);
    }
}
