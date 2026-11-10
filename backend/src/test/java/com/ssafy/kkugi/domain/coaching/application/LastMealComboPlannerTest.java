package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.domain.coaching.application.LastMealFoodRoles.*;
import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.LastMealFoodView;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

class LastMealComboPlannerTest {
    final LastMealComboPlanner planner = new LastMealComboPlanner();

    static BigDecimal n(String value) {
        return new BigDecimal(value);
    }

    static LastMealBasis basis(int intake, String protein) {
        return new LastMealBasis(
                n("2000"),
                new MacroRatio(n("40"), n("30"), n("30")),
                intake,
                n("200"),
                n(protein),
                n("100"));
    }

    static LastMealComboPlanner.Candidate candidate(
            long id,
            Role role,
            boolean pairable,
            Family family,
            Ingredient ingredient,
            Integer unit,
            boolean light,
            String kcal,
            String protein,
            Integer serving,
            boolean branded) {
        var entry =
                new Entry(
                        "food-" + id, "음식 " + id, role, pairable, family, ingredient, unit, light);
        var food =
                new LastMealFoodView(
                        id,
                        entry.sourceId(),
                        entry.name(),
                        n(kcal),
                        n("0"),
                        n(protein),
                        n("0"),
                        serving,
                        branded);
        return new LastMealComboPlanner.Candidate(entry, food);
    }

    static LastMealComboPlanner.Candidate meal(
            long id, String kcal, String protein, int serving, boolean branded) {
        return candidate(
                id,
                Role.MEAL,
                true,
                Family.GENERAL,
                Ingredient.NONE,
                null,
                false,
                kcal,
                protein,
                serving,
                branded);
    }

    LastMealComboPlanner.Plan plan(
            LastMealBasis basis, LastMealComboPlanner.Candidate... candidates) {
        return planner.plan(
                new LastMealComboPlanner.Input(basis, 300, Set.of(), List.of(candidates)));
    }

    @Test
    void T1_singleMenuPrecedesCombinations() {
        var result =
                plan(
                        basis(1600, "100"),
                        meal(1, "200", "35", 100, true),
                        candidate(
                                2,
                                Role.PROTEIN,
                                false,
                                Family.GENERAL,
                                Ingredient.BEEF,
                                null,
                                false,
                                "100",
                                "20",
                                100,
                                true));
        assertThat(result.sufficient()).isTrue();
        assertThat(result.options().getFirst().foods()).hasSize(1);
    }

    @Test
    void T2_includesCalorieAndNutrientBoundariesWithoutRounding() {
        assertThat(plan(basis(1600, "100"), meal(1, "200", "35", 100, true)).sufficient()).isTrue();
        assertThat(plan(basis(1600, "100"), meal(1, "600", "35", 100, true)).sufficient()).isTrue();
        assertThat(plan(basis(1600, "100"), meal(1, "199.99", "35", 100, true)).sufficient())
                .isFalse();
        assertThat(plan(basis(1600, "100"), meal(1, "600.01", "35", 100, true)).sufficient())
                .isFalse();
        assertThat(plan(basis(1600, "100"), meal(1, "200", "34.99", 100, true)).sufficient())
                .isFalse();
    }

    @Test
    void T3_servingRangeBrandAndMissingServing() {
        var ordinary = plan(basis(1600, "100"), meal(1, "200", "20", 200, false));
        int grams = ordinary.options().getFirst().foods().getFirst().grams();
        assertThat(grams).isBetween(150, 246);
        assertThat(grams).isEqualTo(200);
        var branded = plan(basis(1600, "100"), meal(1, "200", "20", 200, true));
        assertThat(branded.options().getFirst().foods().getFirst().grams()).isEqualTo(200);
        assertThat(branded.options().getFirst().foods().getFirst().count()).isEqualTo(1);
        var missing =
                candidate(
                        2,
                        Role.MEAL,
                        true,
                        Family.GENERAL,
                        Ingredient.NONE,
                        null,
                        false,
                        "200",
                        "40",
                        null,
                        false);
        assertThat(plan(basis(1600, "100"), missing).options()).isEmpty();
    }

    @Test
    void T3_eggsUseWholeCountsInsideServingRange() {
        var egg =
                candidate(
                        2,
                        Role.EGG,
                        false,
                        Family.GENERAL,
                        Ingredient.EGG,
                        50,
                        false,
                        "100",
                        "40",
                        100,
                        false);
        var result = plan(basis(1600, "100"), meal(1, "200", "0", 100, true), egg);
        assertThat(result.sufficient()).isTrue();
        var portion =
                result.options().getFirst().foods().stream()
                        .filter(p -> p.candidate().role().role() == Role.EGG)
                        .findFirst()
                        .orElseThrow();
        assertThat(portion.count()).isEqualTo(2);
        assertThat(portion.grams()).isEqualTo(100);
    }

    @Test
    void T4_seafoodExceptionAndSameMeatRestriction() {
        var sushi =
                candidate(
                        1,
                        Role.MEAL,
                        false,
                        Family.SEAFOOD,
                        Ingredient.SEAFOOD,
                        null,
                        false,
                        "200",
                        "0",
                        100,
                        true);
        var beef =
                candidate(
                        2,
                        Role.PROTEIN,
                        false,
                        Family.GENERAL,
                        Ingredient.BEEF,
                        null,
                        false,
                        "100",
                        "40",
                        100,
                        true);
        var fish =
                candidate(
                        3,
                        Role.PROTEIN,
                        false,
                        Family.SEAFOOD,
                        Ingredient.SEAFOOD,
                        null,
                        false,
                        "100",
                        "40",
                        100,
                        true);
        var result = plan(basis(1600, "100"), sushi, beef, fish);
        assertThat(result.sufficient()).isTrue();
        assertThat(result.options())
                .allSatisfy(
                        o ->
                                assertThat(o.foods())
                                        .extracting(p -> p.candidate().food().id())
                                        .containsExactly(1L, 3L));
        var beefMeal =
                candidate(
                        1,
                        Role.MEAL,
                        true,
                        Family.GENERAL,
                        Ingredient.BEEF,
                        null,
                        false,
                        "200",
                        "0",
                        100,
                        true);
        assertThat(plan(basis(1600, "100"), beefMeal, beef).sufficient()).isFalse();
        // 곁들임 가능한 해산물 메뉴(새우 볶음밥)에는 해산물 반찬을 붙일 수 있다(리뷰 U4)
        var shrimpRice =
                candidate(
                        4,
                        Role.MEAL,
                        true,
                        Family.GENERAL,
                        Ingredient.SEAFOOD,
                        null,
                        false,
                        "200",
                        "0",
                        100,
                        true);
        var seafoodPair = plan(basis(1600, "100"), shrimpRice, fish);
        assertThat(seafoodPair.sufficient()).isTrue();
        assertThat(seafoodPair.options().getFirst().foods())
                .extracting(p -> p.candidate().food().id())
                .containsExactly(4L, 3L);
    }

    @Test
    void T4_riceCannotStandAloneAndTwoProteinSidesAreForbidden() {
        var rice =
                candidate(
                        1,
                        Role.RICE,
                        true,
                        Family.GENERAL,
                        Ingredient.NONE,
                        null,
                        false,
                        "200",
                        "0",
                        100,
                        true);
        assertThat(plan(basis(1600, "100"), rice).options()).isEmpty();
        var beef =
                candidate(
                        2,
                        Role.PROTEIN,
                        false,
                        Family.GENERAL,
                        Ingredient.BEEF,
                        null,
                        false,
                        "100",
                        "20",
                        100,
                        true);
        var chicken =
                candidate(
                        3,
                        Role.PROTEIN,
                        false,
                        Family.GENERAL,
                        Ingredient.CHICKEN,
                        null,
                        false,
                        "100",
                        "20",
                        100,
                        true);
        var result = plan(basis(1600, "100"), rice, beef, chicken);
        assertThat(result.sufficient()).isFalse();
        assertThat(result.options().getFirst().foods()).hasSize(2);
    }

    @Test
    void T5_onlyLightFoodsAtThreshold() {
        var light =
                candidate(
                        2,
                        Role.SUPPLEMENT,
                        false,
                        Family.GENERAL,
                        Ingredient.NONE,
                        null,
                        true,
                        "250",
                        "40",
                        100,
                        true);
        var result = plan(basis(1750, "100"), meal(1, "250", "40", 100, true), light);
        assertThat(result.lightDinner()).isTrue();
        assertThat(result.sufficient()).isTrue();
        assertThat(result.options())
                .allSatisfy(o -> assertThat(o.foods()).allMatch(p -> p.candidate().role().light()));
        assertThat(plan(basis(1700, "100"), light).lightDinner()).isTrue();
        assertThat(plan(basis(1699, "100"), light).lightDinner()).isFalse();
    }

    @Test
    void T6_fallbackMaximizesLeastCoverageAndReportsMissingGrams() {
        var result =
                plan(
                        basis(1600, "100"),
                        meal(1, "200", "30", 100, true),
                        meal(2, "200", "20", 100, true));
        assertThat(result.sufficient()).isFalse();
        assertThat(result.options().getFirst().foods().getFirst().candidate().food().id())
                .isEqualTo(1);
        assertThat(result.shortfalls().get(LastMealMacro.PROTEIN)).isEqualByComparingTo("5");
    }

    @Test
    void T6_fallbackKeepsCalorieUpperBound() {
        // 1인분 200g(최대 246g, 738kcal)이지만 미달 추천도 열량 상한 600kcal을 넘지 않는다
        var result = plan(basis(1600, "100"), meal(1, "300", "14", 200, false));
        assertThat(result.sufficient()).isFalse();
        var option = result.options().getFirst();
        assertThat(option.kcal()).isLessThanOrEqualTo(n("600"));
        assertThat(option.foods().getFirst().grams()).isEqualTo(200);
        assertThat(result.shortfalls().get(LastMealMacro.PROTEIN)).isEqualByComparingTo("7");
    }

    @Test
    void T7_deterministicUniqueCompositionsAtMostTenAndExcludedFoods() {
        var candidates = new ArrayList<LastMealComboPlanner.Candidate>();
        for (int i = 1; i <= 15; i++) candidates.add(meal(i, "200", "20", 200, false));
        var input = new LastMealComboPlanner.Input(basis(1600, "100"), 300, Set.of(1L), candidates);
        var first = planner.plan(input);
        Collections.reverse(candidates);
        assertThat(planner.plan(input)).isEqualTo(first);
        assertThat(first.options()).hasSize(10);
        assertThat(first.options())
                .flatExtracting(LastMealComboPlanner.Option::foods)
                .noneMatch(p -> p.candidate().food().id() == 1L);
        assertThat(first.options())
                .extracting(o -> o.foods().getFirst().candidate().food().id())
                .doesNotHaveDuplicates();
    }
}
