package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** AI 호출과 분리된 짧은 저장 트랜잭션. 잠금 순서는 하루 목표 다음 추천이다(S15P31E101-476 D5). */
@Service
@RequiredArgsConstructor
public class LastMealWriter {
    private final DailyGoalRepository goals;
    private final LastMealRecommendationRepository recommendations;
    private final MealQueryService meals;
    private final LastMealNotifier notifier;
    private final LastMealProperties properties;
    private final CoachingToday today;

    @Transactional
    public void create(LastMealRecommendation recommendation) {
        long memberId = recommendation.getMemberId();
        LocalDate date = recommendation.getRecommendationDate();
        if (!date.equals(today.get()) || goals.findForUpdate(memberId, date).isEmpty()) return;
        if (recommendations.findForUpdate(memberId, date).isPresent()) return;
        recommendations.saveAndFlush(recommendation);
        if (properties.maxAttempts() == 1
                && recommendation.getStatus() == LastMealRecommendationStatus.RETRY_PENDING) {
            recommendation.abandon(today.now().toLocalDateTime());
        }
        notifyIfEligible(recommendation);
    }

    /** 잠금 아래에서 재시도 가능 여부와 식사를 확인한다. 반환 뒤에는 잠금을 놓는다. */
    @Transactional
    public Optional<Retry> prepareRetry(long memberId, LocalDate date) {
        if (!date.equals(today.get()) || goals.findForUpdate(memberId, date).isEmpty())
            return Optional.empty();
        var found = recommendations.findForUpdate(memberId, date);
        LocalDateTime now = today.now().toLocalDateTime();
        if (found.isEmpty() || !due(found.get(), now)) return Optional.empty();
        LastMealRecommendation r = found.get();
        if (hasEveningMeal(r)) {
            r.abandon(now);
            return Optional.empty();
        }
        return Optional.of(new Retry(memberId, date, r.getBasis(), r.getAttemptCount()));
    }

    /** AI 호출 중 다른 실행이 처리했으면 응답을 버린다. */
    @Transactional
    public void finishRetry(Retry retry, LastMealItem item) {
        if (!retry.date().equals(today.get())
                || goals.findForUpdate(retry.memberId(), retry.date()).isEmpty()) return;
        var found = recommendations.findForUpdate(retry.memberId(), retry.date());
        LocalDateTime now = today.now().toLocalDateTime();
        if (found.isEmpty()
                || !due(found.get(), now)
                || found.get().getAttemptCount() != retry.attemptCount()) return;
        LastMealRecommendation r = found.get();
        if (hasEveningMeal(r)) r.abandon(now);
        else if (item == null)
            r.failRetry(now, now.plus(properties.retryInterval()), properties.maxAttempts());
        else {
            r.recommendOnRetry(item, now);
            notifyIfEligible(r);
        }
    }

    private boolean due(LastMealRecommendation r, LocalDateTime now) {
        return r.getStatus() == LastMealRecommendationStatus.RETRY_PENDING
                && r.getNextAttemptAt() != null
                && !r.getNextAttemptAt().isAfter(now);
    }

    private boolean hasEveningMeal(LastMealRecommendation r) {
        return meals.hasMealEatenAtOrAfter(
                r.getMemberId(), r.getRecommendationDate().atTime(properties.startTime()));
    }

    private void notifyIfEligible(LastMealRecommendation r) {
        if (r.getStatus() == LastMealRecommendationStatus.RECOMMENDED
                && !hasEveningMeal(r)
                && r.markNotified(today.now().toLocalDateTime())) {
            notifier.notifyRecommendation(
                    r.getMemberId(), r.getRecommendationDate(), r.getItem().getFoodName());
        }
    }

    public record Retry(long memberId, LocalDate date, LastMealBasis basis, int attemptCount) {}
}
