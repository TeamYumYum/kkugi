package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionQueryService;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionView;
import com.ssafy.kkugi.domain.meal.application.Macro;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 배치와 다시 추천의 계산을 공유한다(S15P31E101-513 D3). */
@Service
@RequiredArgsConstructor
public class LastMealCalculator {
    private final FoodNutritionQueryService foods;
    private final LastMealSuggester suggester;
    private final LastMealProperties properties;

    /** 현재 하루 목표와 섭취로 판단 근거를 만든다(S15P31E101-513 D3). */
    public LastMealBasis basis(
            DailyGoal goal,
            MacroRatio ratio,
            com.ssafy.kkugi.domain.meal.application.DailyNutritionView intake) {
        return new LastMealBasis(
                goal.getTargetKcal(),
                ratio,
                intake.kcal(),
                intake.carbohydrateG(),
                intake.proteinG(),
                intake.fatG());
    }

    /** 남은 열량의 상한 초과를 확인한다(S15P31E101-513 D3). */
    public boolean overLimit(LastMealBasis basis) {
        return basis.getTargetKcal()
                        .subtract(BigDecimal.valueOf(basis.getIntakeKcal()))
                        .compareTo(BigDecimal.valueOf(properties.maxRemainingKcal()))
                > 0;
    }

    /** 조회와 접수에서 현재 섭취로 막힌 이유를 같은 기준으로 계산한다(S15P31E101-513 D4). */
    public LastMealRefreshBlockedReason blockedReason(
            DailyGoal goal,
            MacroRatio ratio,
            com.ssafy.kkugi.domain.meal.application.DailyNutritionView intake) {
        var current = basis(goal, ratio, intake);
        if (current.isGoalMet()) return LastMealRefreshBlockedReason.GOAL_MET;
        if (overLimit(current)) return LastMealRefreshBlockedReason.OVER_LIMIT;
        return null;
    }

    /** 본 음식을 제외한 후보에서 선택하고 양을 검증한다(S15P31E101-513 D3). */
    public Suggestion suggest(LastMealBasis basis, HealthGoal healthGoal, Set<Long> excluded) {
        Set<Macro> focus =
                basis.recommendationFocus().stream()
                        .map(m -> Macro.valueOf(m.name()))
                        .collect(Collectors.toSet());
        int minKcal =
                basis.recommendableKcalRange()
                        .lower()
                        .multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(2000), 0, RoundingMode.CEILING)
                        .max(BigDecimal.valueOf(50))
                        .intValueExact();
        // 세 영양소가 모두 부족하면 목표 비율에 가까운 한 끼 음식을, 아니면 부족한 영양소가 많은 음식을 고른다
        MacroRatio ratio = basis.getMacroRatio();
        List<FoodNutritionView> candidates =
                focus.size() == Macro.values().length
                        ? foods.balancedCandidates(
                                ratio.carbPercent(),
                                ratio.proteinPercent(),
                                ratio.fatPercent(),
                                properties.candidateLimit(),
                                minKcal)
                        : foods.recommendationCandidates(
                                focus, properties.candidateLimit(), minKcal);
        candidates = candidates.stream().filter(c -> !excluded.contains(c.id())).toList();
        if (candidates.isEmpty()) return new Suggestion(LastMealRefreshResult.NO_CANDIDATE, null);
        LastMealSuggester.Result result =
                suggester.suggest(
                        new LastMealSuggester.Request(
                                basis.recommendationFocus(),
                                basis.recommendableKcalRange(),
                                healthGoal,
                                candidates.stream()
                                        .map(
                                                c ->
                                                        new LastMealSuggester.Candidate(
                                                                c.id(),
                                                                c.name(),
                                                                c.kcal(),
                                                                c.carbohydrateG(),
                                                                c.proteinG(),
                                                                c.fatG(),
                                                                c.servingGrams()))
                                        .toList()));
        if (!(result instanceof LastMealSuggester.Suggested selected)
                || candidates.stream().noneMatch(c -> c.id() == selected.foodId()))
            return new Suggestion(LastMealRefreshResult.AI_FAILED, null);
        var active = foods.findActiveFoods(List.of(selected.foodId()));
        if (active.isEmpty()) return new Suggestion(LastMealRefreshResult.AI_FAILED, null);
        var food = active.getFirst();
        var grams = basis.adjustGrams(food.kcal(), selected.grams());
        if (grams.isEmpty()) return new Suggestion(LastMealRefreshResult.AI_FAILED, null);
        try {
            return new Suggestion(
                    LastMealRefreshResult.SUGGESTED,
                    new LastMealItem(
                            food.id(),
                            food.name(),
                            grams.getAsInt(),
                            food.kcal(),
                            food.carbohydrateG(),
                            food.proteinG(),
                            food.fatG(),
                            selected.reason()));
        } catch (com.ssafy.kkugi.global.error.BusinessException e) {
            return new Suggestion(LastMealRefreshResult.AI_FAILED, null);
        }
    }

    public record Suggestion(LastMealRefreshResult result, LastMealItem item) {}
}
