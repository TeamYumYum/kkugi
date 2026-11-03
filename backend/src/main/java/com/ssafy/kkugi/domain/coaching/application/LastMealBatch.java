package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionQueryService;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionView;
import com.ssafy.kkugi.domain.meal.application.Macro;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** 매분 첫 생성과 재시도를 조율한다. AI 호출은 트랜잭션 밖에서 수행한다(S15P31E101-476 D2-D5). */
@Slf4j
@Service
@RequiredArgsConstructor
public class LastMealBatch {
    private final CoachingPlanRepository plans;
    private final DailyGoalService dailyGoals;
    private final LastMealRecommendationRepository recommendations;
    private final MealQueryService meals;
    private final FoodNutritionQueryService foods;
    private final LastMealSuggester suggester;
    private final LastMealWriter writer;
    private final LastMealProperties properties;
    private final CoachingToday today;

    public void run() {
        LocalDateTime now = today.now().toLocalDateTime();
        if (now.toLocalTime().isBefore(properties.startTime())) return;
        LocalDate date = now.toLocalDate();
        for (CoachingPlan plan : plans.findByEndedOnIsNull()) {
            if (plan.isOpenOn(date)) isolated(plan.getMemberId(), () -> first(plan, date));
        }
        for (LastMealRecommendation r : recommendations.findDueRetries(now)) {
            if (r.getRecommendationDate().equals(date)) {
                isolated(r.getMemberId(), () -> retry(r.getMemberId(), date));
            }
        }
    }

    private void first(CoachingPlan plan, LocalDate date) {
        if (!date.equals(today.get())) return;
        long memberId = plan.getMemberId();
        if (recommendations.existsByMemberIdAndRecommendationDate(memberId, date)) return;
        var goal = dailyGoals.find(memberId, date);
        if (goal.isEmpty()) return;
        var intake = meals.dailyNutritionTotals(memberId, date, date).getFirst();
        LastMealBasis basis =
                new LastMealBasis(
                        goal.get().getTargetKcal(),
                        new MacroRatio(
                                plan.getCarbRatio(), plan.getProteinRatio(), plan.getFatRatio()),
                        intake.kcal(),
                        intake.carbohydrateG(),
                        intake.proteinG(),
                        intake.fatG());
        LastMealRecommendation result;
        if (basis.isGoalMet()) result = LastMealRecommendation.goalMet(memberId, date, basis);
        else {
            LastMealItem item = suggest(basis, plan.getCalcInput().healthGoal());
            result =
                    item == null
                            ? LastMealRecommendation.firstAttemptFailed(
                                    memberId,
                                    date,
                                    basis,
                                    today.now().toLocalDateTime().plus(properties.retryInterval()))
                            : LastMealRecommendation.recommended(memberId, date, basis, item);
        }
        try {
            writer.create(result);
        } catch (DataIntegrityViolationException e) {
            if (recommendations.findByMemberIdAndRecommendationDate(memberId, date).isEmpty())
                throw e;
        }
    }

    private void retry(long memberId, LocalDate date) {
        var prepared = writer.prepareRetry(memberId, date);
        if (prepared.isEmpty()) return;
        var plan = plans.findByMemberIdAndEndedOnIsNull(memberId);
        if (plan.isEmpty()) return;
        LastMealWriter.Retry retry = prepared.get();
        writer.finishRetry(retry, suggest(retry.basis(), plan.get().getCalcInput().healthGoal()));
    }

    private LastMealItem suggest(LastMealBasis basis, HealthGoal healthGoal) {
        Set<Macro> focus =
                basis.recommendationFocus().stream()
                        .map(m -> Macro.valueOf(m.name()))
                        .collect(Collectors.toSet());
        List<FoodNutritionView> candidates =
                foods.recommendationCandidates(focus, properties.candidateLimit());
        if (candidates.isEmpty()) return null;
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
                || candidates.stream().noneMatch(c -> c.id() == selected.foodId())) return null;
        var active = foods.findActiveFoods(List.of(selected.foodId()));
        if (active.isEmpty()) return null;
        var food = active.getFirst();
        var grams = basis.adjustGrams(food.kcal(), selected.grams());
        if (grams.isEmpty()) return null;
        try {
            return new LastMealItem(
                    food.id(),
                    food.name(),
                    grams.getAsInt(),
                    food.kcal(),
                    food.carbohydrateG(),
                    food.proteinG(),
                    food.fatG(),
                    selected.reason());
        } catch (com.ssafy.kkugi.global.error.BusinessException e) {
            return null;
        }
    }

    private void isolated(long memberId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error(
                    "Last meal operation failed. memberId={}, cause={}",
                    memberId,
                    e.getClass().getSimpleName());
        }
    }
}
