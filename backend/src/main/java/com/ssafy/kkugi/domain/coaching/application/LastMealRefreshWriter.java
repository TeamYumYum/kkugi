package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.error.*;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 요청과 결과를 별도 저장 트랜잭션으로 처리한다(S15P31E101-513 D5). */
@Service
@RequiredArgsConstructor
public class LastMealRefreshWriter {
    private final DailyGoalRepository goals;
    private final LastMealRecommendationRepository recommendations;
    private final LastMealRefreshPageRepository pages;
    private final MealQueryService meals;
    private final LastMealProperties properties;
    private final CoachingToday today;
    private final LastMealRecommendationQueryService queries;
    private final LastMealCalculator calculator;
    private final LastMealComboStore combos;

    /** 하루 목표 다음 추천을 잠그고 요청을 접수한다(S15P31E101-513 D4-D6). */
    @Transactional
    public Accepted request(long memberId, LocalDate date) {
        LocalDateTime now =
                today.now().toLocalDateTime().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if (date.isAfter(now.toLocalDate())) throw new BusinessException(ErrorCode.INVALID_INPUT);
        if (!date.equals(now.toLocalDate())) unavailable();
        var goal = goals.findForUpdate(memberId, date);
        if (goal.isEmpty()) unavailable();
        var r =
                recommendations
                        .findForUpdate(memberId, date)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                ErrorCode.LAST_MEAL_REFRESH_UNAVAILABLE));
        if (meals.hasMealEatenAtOrAfter(memberId, date.atTime(properties.startTime())))
            unavailable();
        var intake = meals.dailyNutritionTotals(memberId, date, date).getFirst();
        if (calculator.blockedReason(goal.orElseThrow(), r.getBasis().getMacroRatio(), intake)
                != null) unavailable();
        r.requestRefresh(now, properties.maxRefreshes(), properties.refreshTimeout());
        return new Accepted(new Request(memberId, date, now), queries.get(memberId, date));
    }

    /** 같은 요청의 결과만 반영하고 성공한 장을 저장한다(S15P31E101-513 D5). */
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void finish(
            Request request, LastMealRefreshResult result, LastMealBasis basis, LastMealItem item) {
        finishCombo(
                request,
                result,
                basis,
                item == null
                        ? null
                        : new LastMealCombo(java.util.List.of(item), false, java.util.Map.of()));
    }

    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void finishCombo(
            Request request,
            LastMealRefreshResult result,
            LastMealBasis basis,
            LastMealCombo combo) {
        if (goals.findForUpdate(request.memberId(), request.date()).isEmpty()) return;
        var found = recommendations.findForUpdate(request.memberId(), request.date());
        if (found.isEmpty()) return;
        var r = found.get();
        if (!r.finishRefresh(
                request.requestedAt(),
                result,
                today.now().toLocalDateTime(),
                properties.refreshTimeout())) return;
        if (result == LastMealRefreshResult.SUGGESTED) {
            r.completeRetryAfterRefresh();
            pages.save(LastMealRefreshPage.ofCombo(r.getId(), r.getRefreshCount(), basis, combo));
            combos.save(r.getId(), r.getRefreshCount(), combo);
        }
    }

    private static void unavailable() {
        throw new BusinessException(ErrorCode.LAST_MEAL_REFRESH_UNAVAILABLE);
    }

    public record Request(long memberId, LocalDate date, LocalDateTime requestedAt) {}

    public record Accepted(Request request, LastMealView view) {}
}
