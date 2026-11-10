package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.*;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

class LastMealCalculatorTest {
    final FoodNutritionQueryService foods = mock(FoodNutritionQueryService.class);
    final LastMealSuggester ai = mock(LastMealSuggester.class);
    final LastMealProperties properties = mock(LastMealProperties.class);
    final LastMealCalculator calculator =
            new LastMealCalculator(foods, ai, properties, new LastMealFoodRoles());

    static BigDecimal n(int x) {
        return BigDecimal.valueOf(x);
    }

    static LastMealFoodView food(long id, String source, int protein) {
        return new LastMealFoodView(
                id, source, "음식 " + id, n(200), n(0), n(protein), n(0), 100, true);
    }

    @Test
    void T8_selectsRequestedOptionAndUsesFirstForNullAndRejectsInvalidId() {
        when(properties.lightDinnerKcal()).thenReturn(300);
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(
                        List.of(
                                food(10, "D101-004160000-0001", 40),
                                food(20, "D101-004310000-0001", 40)));
        var basis = LastMealComboPlannerTest.basis(1600, "100");
        when(ai.suggest(any())).thenReturn(new LastMealSuggester.Suggested("2", "test"));
        assertThat(calculator.suggest(basis, HealthGoal.MAINTAIN, Set.of()).item().getFoodId())
                .isEqualTo(20);
        when(ai.suggest(any())).thenReturn(new LastMealSuggester.Suggested(null, "test"));
        assertThat(calculator.suggest(basis, HealthGoal.MAINTAIN, Set.of()).item().getFoodId())
                .isEqualTo(10);
        when(ai.suggest(any())).thenReturn(new LastMealSuggester.Suggested("99", "test"));
        assertThat(calculator.suggest(basis, HealthGoal.MAINTAIN, Set.of()).result())
                .isEqualTo(LastMealRefreshResult.AI_FAILED);
    }

    @Test
    void T6_fallbackDoesNotCallAiAndNamesMissingNutrient() {
        when(properties.lightDinnerKcal()).thenReturn(300);
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(List.of(food(10, "D101-004160000-0001", 30)));
        var result =
                calculator.suggest(
                        LastMealComboPlannerTest.basis(1600, "100"), HealthGoal.MAINTAIN, Set.of());
        assertThat(result.result()).isEqualTo(LastMealRefreshResult.SUGGESTED);
        assertThat(result.combo().shortfalls().get(LastMealMacro.PROTEIN))
                .isEqualByComparingTo("5");
        assertThat(result.item().getReason()).contains("단백질");
        verifyNoInteractions(ai);
    }
}
