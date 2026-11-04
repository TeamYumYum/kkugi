package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionQueryService;
import com.ssafy.kkugi.domain.meal.application.FoodNutritionView;
import com.ssafy.kkugi.domain.meal.application.Macro;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
        LocalDate date = now.toLocalDate();
        var dueRetries = recommendations.findDueRetries(now);
        for (LastMealRecommendation r : dueRetries) {
            if (r.getRecommendationDate().isBefore(date)) {
                isolated(
                        r.getMemberId(),
                        () -> writer.abandonRetry(r.getMemberId(), r.getRecommendationDate()));
            }
        }
        if (now.toLocalTime().isBefore(properties.startTime())) return;
        for (CoachingPlan plan : plans.findByEndedOnIsNull()) {
            if (plan.isOpenOn(date)) isolated(plan.getMemberId(), () -> first(plan, date));
        }
        for (LastMealRecommendation r : dueRetries) {
            if (r.getRecommendationDate().equals(date)) {
                isolated(r.getMemberId(), () -> retry(r.getMemberId(), date));
            }
        }
    }

    private void first(CoachingPlan plan, LocalDate date) {
        if (!date.equals(today.get())) return;
        LocalDateTime startedAt = today.now().toLocalDateTime();
        long memberId = plan.getMemberId();
        if (recommendations.existsByMemberIdAndRecommendationDate(memberId, date)) return;
        var goal = dailyGoals.find(memberId, date);
        if (goal.isEmpty()) return;
        var intake = meals.dailyNutritionTotals(memberId, date, date).getFirst();
        if (intake.mealCount() == 0) return;
        // 저녁을 이미 먹었으면 카드가 바로 숨겨지므로 AI를 부르지 않는다(S15P31E101-510 리뷰)
        if (meals.hasMealEatenAtOrAfter(memberId, date.atTime(properties.startTime()))) return;
        LastMealBasis basis =
                new LastMealBasis(
                        goal.get().getTargetKcal(),
                        new MacroRatio(
                                plan.getCarbRatio(), plan.getProteinRatio(), plan.getFatRatio()),
                        intake.kcal(),
                        intake.carbohydrateG(),
                        intake.proteinG(),
                        intake.fatG());
        // 한 끼로 채우기 어려울 만큼 많이 남으면 추천하지 않고 다음 분에 다시 본다(S15P31E101-510)
        if (!basis.isGoalMet()
                && goal.get()
                                .getTargetKcal()
                                .subtract(BigDecimal.valueOf(intake.kcal()))
                                .compareTo(BigDecimal.valueOf(properties.maxRemainingKcal()))
                        > 0) return;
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
                                    startedAt.plus(properties.retryInterval()))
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
        var plan = plans.findByMemberIdAndEndedOnIsNull(memberId);
        if (plan.isEmpty()) {
            writer.abandonRetry(memberId, date);
            return;
        }
        var prepared = writer.prepareRetry(memberId, date);
        if (prepared.isEmpty()) return;
        LastMealWriter.Retry retry = prepared.get();
        writer.finishRetry(retry, suggest(retry.basis(), plan.get().getCalcInput().healthGoal()));
    }

    private LastMealItem suggest(LastMealBasis basis, HealthGoal healthGoal) {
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
            log.error("마지막 끼니 처리에 실패했다. memberId={}", memberId, e);
        }
    }
}
