package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import java.util.HashSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** AI 호출은 트랜잭션 밖에서 수행하며 알림은 보내지 않는다(S15P31E101-513 D3·D10). */
@Slf4j
@Service
@RequiredArgsConstructor
public class LastMealRefreshWorker {
    private final DailyGoalRepository goals;
    private final CoachingPlanRepository plans;
    private final LastMealRecommendationRepository recommendations;
    private final LastMealRefreshPageRepository pages;
    private final LastMealComboStore combos;
    private final MealQueryService meals;
    private final LastMealCalculator calculator;
    private final LastMealRefreshWriter writer;
    private final CoachingToday today;
    private final com.ssafy.kkugi.global.properties.LastMealProperties properties;

    /** 처리 시각의 섭취로 계산하고 결과를 별도 트랜잭션에 넘긴다(S15P31E101-513 D3·D5). */
    public void run(LastMealRefreshWriter.Request request) {
        if (request.requestedAt()
                .plus(properties.refreshTimeout())
                .isBefore(today.now().toLocalDateTime())) {
            finish(request, LastMealRefreshResult.AI_FAILED, null, null);
            return;
        }
        LastMealCalculator.Suggestion suggestion;
        LastMealBasis basis;
        try {
            var r =
                    recommendations
                            .findByMemberIdAndRecommendationDate(request.memberId(), request.date())
                            .orElseThrow();
            var goal =
                    goals.findByMemberIdAndGoalDate(request.memberId(), request.date())
                            .orElseThrow();
            var plan = plans.findByMemberIdAndEndedOnIsNull(request.memberId()).orElseThrow();
            var intake =
                    meals.dailyNutritionTotals(request.memberId(), request.date(), request.date())
                            .getFirst();
            basis =
                    calculator.basis(
                            goal,
                            new MacroRatio(
                                    plan.getCarbRatio(),
                                    plan.getProteinRatio(),
                                    plan.getFatRatio()),
                            intake);
            if (basis.isGoalMet())
                suggestion =
                        new LastMealCalculator.Suggestion(LastMealRefreshResult.GOAL_MET, null);
            else if (calculator.overLimit(basis))
                suggestion =
                        new LastMealCalculator.Suggestion(LastMealRefreshResult.OVER_LIMIT, null);
            else {
                var excluded = new HashSet<Long>();
                combos.find(r.getId()).values().stream()
                        .flatMap(java.util.Collection::stream)
                        .forEach(i -> excluded.add(i.getFoodId()));
                if (r.getItem() != null) excluded.add(r.getItem().getFoodId());
                pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(r.getId())
                        .forEach(p -> excluded.add(p.getItem().getFoodId()));
                suggestion = calculator.suggest(basis, plan.getCalcInput().healthGoal(), excluded);
            }
        } catch (RuntimeException e) {
            log.warn("마지막 끼니 다시 추천 계산에 실패했다.", e);
            finish(request, LastMealRefreshResult.AI_FAILED, null, null);
            return;
        }
        finish(request, suggestion.result(), basis, suggestion.combo());
    }

    private void finish(
            LastMealRefreshWriter.Request request,
            LastMealRefreshResult result,
            LastMealBasis basis,
            LastMealCombo combo) {
        try {
            writer.finishCombo(request, result, basis, combo);
        } catch (RuntimeException e) {
            log.warn(
                    "마지막 끼니 다시 추천 저장 실패. memberId={}, date={}",
                    request.memberId(),
                    request.date(),
                    e);
            try {
                writer.finishCombo(request, LastMealRefreshResult.AI_FAILED, null, null);
            } catch (RuntimeException cleanup) {
                log.warn(
                        "마지막 끼니 다시 추천 실패 정리 실패. memberId={}, date={}",
                        request.memberId(),
                        request.date(),
                        cleanup);
            }
        }
    }
}
