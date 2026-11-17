package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.error.*;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 배치 추천과 장 목록, 조회 시각의 가용 여부를 반환한다(S15P31E101-513 D9). */
@Service
@RequiredArgsConstructor
public class LastMealRecommendationQueryService {
    private final LastMealRecommendationRepository recommendations;
    private final LastMealRefreshPageRepository pages;
    private final DailyGoalRepository goals;
    private final MealQueryService meals;
    private final LastMealCalculator calculator;
    private final LastMealProperties properties;
    private final CoachingToday today;
    private final LastMealComboStore combos;

    /** 기존 필드는 배치 추천으로 유지한다(S15P31E101-513 D9). */
    @Transactional(readOnly = true)
    public LastMealView get(long memberId, LocalDate date) {
        var asOf = today.now();
        if (date.isAfter(asOf.toLocalDate())) throw new BusinessException(ErrorCode.INVALID_INPUT);
        boolean hidden = isHidden(memberId, date);
        var found = recommendations.findByMemberIdAndRecommendationDate(memberId, date);
        if (found.isEmpty())
            return new LastMealView(
                    LastMealView.Status.NOT_READY,
                    hidden,
                    null,
                    null,
                    asOf,
                    List.of(),
                    properties.maxRefreshes(),
                    false,
                    null,
                    null);
        var r = found.get();
        var resultPages = new ArrayList<LastMealView.Page>();
        var stored = combos.find(r.getId());
        var batchCombo = combo(stored.get(0), r.getItem(), r.getDetails());
        if (r.getItem() != null)
            resultPages.add(
                    new LastMealView.Page(r.getItem(), r.getBasis(), r.getCreatedAt(), batchCombo));
        pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(r.getId())
                .forEach(
                        p ->
                                resultPages.add(
                                        new LastMealView.Page(
                                                p.getItem(),
                                                p.getBasis(),
                                                p.getCreatedAt(),
                                                combo(
                                                        stored.get(p.getRefreshNo()),
                                                        p.getItem(),
                                                        p.getDetails()))));
        boolean refreshing = r.refreshing(asOf.toLocalDateTime(), properties.refreshTimeout());
        var result =
                r.getRefreshRequestedAt() != null && !refreshing
                        ? LastMealRefreshResult.AI_FAILED
                        : r.getLastRefreshResult();
        int remaining = Math.max(0, properties.maxRefreshes() - r.getRefreshCount());
        LastMealRefreshBlockedReason blocked = null;
        if (!date.equals(asOf.toLocalDate())) blocked = LastMealRefreshBlockedReason.NOT_TODAY;
        else if (remaining == 0) blocked = LastMealRefreshBlockedReason.NO_REMAINING;
        else {
            var goal = goals.findByMemberIdAndGoalDate(memberId, date);
            if (goal.isPresent()) {
                var intake = meals.dailyNutritionTotals(memberId, date, date).getFirst();
                blocked =
                        calculator.blockedReason(goal.get(), r.getBasis().getMacroRatio(), intake);
            }
        }
        return new LastMealView(
                switch (r.getStatus()) {
                    case RECOMMENDED -> LastMealView.Status.RECOMMENDED;
                    case GOAL_MET -> LastMealView.Status.GOAL_MET;
                    case RETRY_PENDING, UNAVAILABLE -> LastMealView.Status.UNAVAILABLE;
                },
                hidden,
                r.getItem(),
                r.getBasis(),
                asOf,
                List.copyOf(resultPages),
                remaining,
                refreshing,
                result,
                blocked,
                batchCombo);
    }

    /** 조회와 다시 추천 접수에서 같은 식사 숨김 조건을 사용한다. */
    boolean isHidden(long memberId, LocalDate date) {
        return meals.hasMealEatenAtOrAfter(memberId, date.atTime(properties.startTime()))
                || meals.hasLastMealCardMeal(memberId, date);
    }

    private static LastMealCombo combo(
            List<LastMealItem> stored, LastMealItem first, LastMealDetails details) {
        if (first == null) return null;
        return new LastMealCombo(
                stored == null || stored.isEmpty() ? List.of(first) : stored,
                details != null && details.isLightDinner(),
                details == null ? Map.of() : details.shortfalls(),
                details != null && details.isInsufficient());
    }
}
