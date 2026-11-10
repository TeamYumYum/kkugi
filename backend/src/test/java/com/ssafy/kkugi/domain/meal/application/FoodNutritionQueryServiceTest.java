package com.ssafy.kkugi.domain.meal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class FoodNutritionQueryServiceTest {
    @Autowired private FoodNutritionQueryService service;
    @Autowired private FoodRepository repository;

    @Test
    void sourceIdsReturnOnlyActiveFoodsWithServingAndBrand() {
        var nutrition =
                new NutritionPer100g(
                        new BigDecimal("120"), new BigDecimal("10"),
                        new BigDecimal("15"), new BigDecimal("2"));
        String prefix = UUID.randomUUID().toString().substring(0, 20);
        Food branded =
                repository.save(new Food(prefix + "-b", "업체 음식", nutrition, 200, true, "업체"));
        Food plain = repository.save(new Food(prefix + "-a", "일반 음식", nutrition, null, true));
        Food inactive = repository.save(new Food(prefix + "-c", "제공 중단", nutrition, 100, false));
        var result =
                service.findActiveFoodsBySourceIds(
                        List.of(
                                branded.getSourceId(),
                                plain.getSourceId(),
                                inactive.getSourceId(),
                                "missing"));
        assertThat(result)
                .extracting(LastMealFoodView::sourceId)
                .containsExactly(plain.getSourceId(), branded.getSourceId());
        assertThat(result.getFirst().id()).isEqualTo(plain.getId());
        assertThat(result.getFirst().servingGrams()).isNull();
        assertThat(result.getFirst().branded()).isFalse();
        assertThat(result.getLast().branded()).isTrue();
        assertThat(result.getLast().servingGrams()).isEqualTo(200);
        assertThat(result.getLast().kcal()).isEqualByComparingTo("120");
        assertThat(result.getLast().carbohydrateG()).isEqualByComparingTo("10");
        assertThat(result.getLast().proteinG()).isEqualByComparingTo("15");
        assertThat(result.getLast().fatG()).isEqualByComparingTo("2");
        assertThat(service.findActiveFoodsBySourceIds(List.of())).isEmpty();
    }

    @Test
    void findActiveFoods_skipsInactiveAndMissing() {
        Food active = save(100, 20, 10, 5, 150, true);
        Food inactive = save(100, 20, 10, 5, null, false);
        assertThat(
                        service.findActiveFoods(
                                List.of(active.getId(), inactive.getId(), Long.MAX_VALUE)))
                .containsExactly(
                        new FoodNutritionView(
                                active.getId(),
                                active.getName(),
                                new BigDecimal("100.00"),
                                new BigDecimal("20.00"),
                                new BigDecimal("10.00"),
                                new BigDecimal("5.00"),
                                150));
    }

    @Test
    void candidates_rankByFocusPerKcal() {
        Food low = save(200, 0, 10, 0, null, true);
        Food high = save(100, 0, 20, 0, null, true);
        Food tie = save(200, 0, 40, 0, null, true);
        assertThat(service.recommendationCandidates(Set.of(Macro.PROTEIN), 2, 50))
                .extracting(FoodNutritionView::id)
                .containsExactly(high.getId(), tie.getId());
    }

    @Test
    void candidates_multipleFocusSumsGrams() {
        Food protein = save(100, 90, 20, 0, null, true);
        Food combined = save(100, 0, 10, 20, null, true);
        assertThat(service.recommendationCandidates(Set.of(Macro.PROTEIN, Macro.FAT), 50, 50))
                .extracting(FoodNutritionView::id)
                .containsExactly(combined.getId(), protein.getId());
    }

    @Test
    void candidates_excludeInactiveAndLowKcal() {
        save(100, 10, 30, 0, 100, false);
        save(0, 10, 30, 0, 100, true);
        save(49, 0, 30, 0, null, true);
        Food boundary = save(50, 0, 1, 0, null, true);
        Food active = save(100, 0, 1, 0, 100, true);
        assertThat(service.recommendationCandidates(Set.of(Macro.PROTEIN), 50, 50))
                .extracting(FoodNutritionView::id)
                .containsExactly(boundary.getId(), active.getId());
    }

    @Test
    void candidates_emptyFocusRejected() {
        assertThatThrownBy(() -> service.recommendationCandidates(Set.of(), 50, 50))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void candidates_limitOutOfRange() {
        assertThatThrownBy(() -> service.recommendationCandidates(Set.of(Macro.PROTEIN), 0, 50))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recommendationCandidates(Set.of(Macro.PROTEIN), 51, 50))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void balancedCandidates_orderByDistanceFromTargetRatio() {
        // 목표 40/30/30. 열량 비율: balanced 40/30/30, carbOnly 100/0/0, protein 0/100/0
        Food balanced = save(300, 30, 23, 10, null, true);
        Food carbOnly = save(300, 75, 0, 0, null, true);
        Food protein = save(300, 0, 75, 0, null, true);
        save(49, 5, 4, 1, null, true);
        assertThat(
                        service.balancedCandidates(
                                new BigDecimal("40"),
                                new BigDecimal("30"),
                                new BigDecimal("30"),
                                50,
                                50))
                .extracting(FoodNutritionView::id)
                .containsExactly(balanced.getId(), carbOnly.getId(), protein.getId());
    }

    @Test
    void candidates_respectMinimumKcalBoundary() {
        Food below = save(114, 0, 30, 0, null, true);
        Food boundary = save(115, 0, 30, 0, null, true);
        assertThat(service.recommendationCandidates(Set.of(Macro.PROTEIN), 50, 115))
                .extracting(FoodNutritionView::id)
                .containsExactly(boundary.getId())
                .doesNotContain(below.getId());
    }

    private Food save(
            int kcal, int carbohydrate, int protein, int fat, Integer serving, boolean active) {
        return repository.save(
                new Food(
                        UUID.randomUUID().toString().substring(0, 30),
                        "음식",
                        new NutritionPer100g(
                                BigDecimal.valueOf(kcal),
                                BigDecimal.valueOf(carbohydrate),
                                BigDecimal.valueOf(protein),
                                BigDecimal.valueOf(fat)),
                        serving,
                        active));
    }
}
