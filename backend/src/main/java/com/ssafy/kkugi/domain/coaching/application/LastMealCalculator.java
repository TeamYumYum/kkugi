package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionQueryService;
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
    private final LastMealFoodRoles roles;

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
        return overLimit(basis.getTargetKcal(), basis.getIntakeKcal());
    }

    /** 목표를 채우지 못했는데 남은 열량이 상한을 넘어 추천하지 않는 경우다. 첫 생성과 대상 선정이 같은 기준을 쓴다. */
    boolean skipsForOverLimit(BigDecimal targetKcal, int intakeKcal) {
        return !LastMealBasis.isGoalMet(targetKcal, intakeKcal)
                && overLimit(targetKcal, intakeKcal);
    }

    private boolean overLimit(BigDecimal targetKcal, int intakeKcal) {
        return targetKcal
                        .subtract(BigDecimal.valueOf(intakeKcal))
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

    /** 후보와 양은 서버가 계산하고 통과한 조합만 AI에 보낸다(S15P31E101-583). */
    public Suggestion suggest(LastMealBasis basis, HealthGoal healthGoal, Set<Long> excluded) {
        var bySource =
                roles.entries().stream()
                        .collect(Collectors.toMap(LastMealFoodRoles.Entry::sourceId, r -> r));
        var candidates =
                foods.findActiveFoodsBySourceIds(bySource.keySet()).stream()
                        .map(f -> new LastMealComboPlanner.Candidate(bySource.get(f.sourceId()), f))
                        .toList();
        var plan =
                new LastMealComboPlanner()
                        .plan(
                                new LastMealComboPlanner.Input(
                                        basis, properties.lightDinnerKcal(), excluded, candidates));
        if (plan.options().isEmpty())
            return new Suggestion(LastMealRefreshResult.NO_CANDIDATE, null);
        var chosen = plan.options().getFirst();
        if (plan.sufficient()) {
            var options = new java.util.ArrayList<LastMealSuggester.Option>();
            for (int i = 0; i < plan.options().size(); i++) {
                var option = plan.options().get(i);
                options.add(
                        new LastMealSuggester.Option(
                                Integer.toString(i + 1),
                                option.kcal().setScale(0, RoundingMode.HALF_UP).intValueExact(),
                                option.foods().stream()
                                        .map(
                                                p ->
                                                        new LastMealSuggester.Food(
                                                                p.candidate().food().name(),
                                                                p.grams(),
                                                                p.count()))
                                        .toList()));
            }
            var result =
                    suggester.suggest(
                            new LastMealSuggester.Request(
                                    basis.recommendationFocus(),
                                    healthGoal,
                                    plan.lightDinner(),
                                    List.copyOf(options)));
            if (!(result instanceof LastMealSuggester.Suggested selected))
                return new Suggestion(LastMealRefreshResult.AI_FAILED, null);
            if (selected.optionId() != null) {
                int index = -1;
                for (int i = 0; i < options.size(); i++)
                    if (options.get(i).optionId().equals(selected.optionId())) index = i;
                if (index < 0) return new Suggestion(LastMealRefreshResult.AI_FAILED, null);
                chosen = plan.options().get(index);
            }
        }
        String reason =
                !plan.sufficient()
                        ? (plan.shortfalls().isEmpty() ? "열량" : names(plan.shortfalls().keySet()))
                                + "이 목표까지 모자라지만 가장 가까운 구성이에요"
                        : plan.lightDinner()
                                ? "칼로리가 얼마 남지 않아 가벼운 음식을 추천해요"
                                : "부족한 " + names(basis.recommendationFocus()) + "을 채우는 구성이에요";
        var items =
                chosen.foods().stream()
                        .map(
                                p -> {
                                    var f = p.candidate().food();
                                    return new LastMealItem(
                                                    f.id(),
                                                    f.name(),
                                                    p.grams(),
                                                    f.kcal(),
                                                    f.carbohydrateG(),
                                                    f.proteinG(),
                                                    f.fatG(),
                                                    reason)
                                            .withCount(p.count());
                                })
                        .toList();
        return new Suggestion(
                LastMealRefreshResult.SUGGESTED,
                new LastMealCombo(
                        items, plan.lightDinner(), plan.shortfalls(), !plan.sufficient()));
    }

    private static String names(Set<LastMealMacro> macros) {
        return macros.stream()
                .sorted()
                .map(
                        m ->
                                switch (m) {
                                    case CARBOHYDRATE -> "탄수화물";
                                    case PROTEIN -> "단백질";
                                    case FAT -> "지방";
                                })
                .collect(Collectors.joining(", "));
    }

    public record Suggestion(LastMealRefreshResult result, LastMealCombo combo) {
        public LastMealItem item() {
            return combo == null ? null : combo.first();
        }
    }
}
