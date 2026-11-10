package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;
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
    private final LastMealCalculator calculator;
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
                calculator.basis(
                        goal.get(),
                        new MacroRatio(
                                plan.getCarbRatio(), plan.getProteinRatio(), plan.getFatRatio()),
                        intake);
        if (!basis.isGoalMet() && calculator.overLimit(basis)) return;
        LastMealRecommendation result;
        if (basis.isGoalMet()) result = LastMealRecommendation.goalMet(memberId, date, basis);
        else {
            LastMealCombo combo =
                    calculator.suggest(basis, plan.getCalcInput().healthGoal(), Set.of()).combo();
            result =
                    combo == null
                            ? LastMealRecommendation.firstAttemptFailed(
                                    memberId,
                                    date,
                                    basis,
                                    startedAt.plus(properties.retryInterval()))
                            : LastMealRecommendation.recommendedCombo(memberId, date, basis, combo);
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
        writer.finishRetryCombo(
                retry,
                calculator
                        .suggest(retry.basis(), plan.get().getCalcInput().healthGoal(), Set.of())
                        .combo());
    }

    private void isolated(long memberId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("마지막 끼니 처리에 실패했다. memberId={}", memberId, e);
        }
    }
}
