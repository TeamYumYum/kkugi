package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class LastMealComboPersistenceTest {
    @Autowired LastMealRecommendationRepository recommendations;
    @Autowired LastMealRefreshPageRepository pages;
    @Autowired LastMealComboStore combos;
    @Autowired LastMealRecommendationQueryService queries;
    @Autowired EntityManager em;
    @MockitoBean MealQueryService meals;

    static LastMealItem item(long id, Integer count) {
        return new LastMealItem(
                        id,
                        "음식 " + id,
                        100,
                        new BigDecimal("150"),
                        BigDecimal.TEN,
                        BigDecimal.TEN,
                        BigDecimal.ONE,
                        "가벼운 음식 조합이에요")
                .withCount(count);
    }

    @Test
    void T9_andT10_roundTripsItemsOrderCountsLightShortfallsAndSeparatePages() {
        var day = LocalDate.of(2026, 1, 1);
        var basis = LastMealComboPlannerTest.basis(1600, "100");
        var batch =
                new LastMealCombo(
                        List.of(item(10, null), item(11, 2)),
                        true,
                        Map.of(LastMealMacro.PROTEIN, new BigDecimal("5.25")));
        var saved =
                recommendations.saveAndFlush(
                        LastMealRecommendation.recommendedCombo(583001L, day, basis, batch));
        combos.save(saved.getId(), 0, batch);
        for (int number = 1; number <= 2; number++) {
            var combo =
                    new LastMealCombo(
                            List.of(item(20L * number, null), item(20L * number + 1, 1)),
                            false,
                            Map.of());
            pages.save(LastMealRefreshPage.ofCombo(saved.getId(), number, basis, combo));
            combos.save(saved.getId(), number, combo);
        }
        em.flush();
        em.clear();
        var view = queries.get(583001L, day);
        assertThat(view.combo().foods())
                .extracting(LastMealItem::getFoodId)
                .containsExactly(10L, 11L);
        assertThat(view.item().getFoodId()).isEqualTo(10);
        assertThat(view.combo().foods().getLast().getCount()).isEqualTo(2);
        assertThat(view.combo().lightDinner()).isTrue();
        assertThat(view.combo().shortfalls().get(LastMealMacro.PROTEIN))
                .isEqualByComparingTo("5.25");
        assertThat(view.pages()).hasSize(3);
        assertThat(view.pages().get(1).combo().foods())
                .extracting(LastMealItem::getFoodId)
                .containsExactly(20L, 21L);
        assertThat(view.pages().get(2).combo().foods())
                .extracting(LastMealItem::getFoodId)
                .containsExactly(40L, 41L);
        assertThat(view.pages().get(1).combo().shortfalls()).isEmpty();
    }
}
