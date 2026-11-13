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
    private final LastMealComboStore combos;
    private final LastMealRecommendationItemRepository comboItems;
    private final LastMealRefreshPageRepository refreshPages;

    @Transactional
    public void create(LastMealRecommendation recommendation) {
        long memberId = recommendation.getMemberId();
        LocalDate date = recommendation.getRecommendationDate();
        if (!date.equals(today.get()) || goals.findForUpdate(memberId, date).isEmpty()) return;
        if (recommendations.findForUpdate(memberId, date).isPresent()) return;
        recommendations.saveAndFlush(recommendation);
        if (recommendation.getCombo() != null)
            combos.save(recommendation.getId(), 0, recommendation.getCombo());
        if (properties.maxAttempts() == 1
                && recommendation.getStatus() == LastMealRecommendationStatus.RETRY_PENDING) {
            recommendation.abandon(today.now().toLocalDateTime());
        }
        notifyIfEligible(recommendation);
    }

    /**
     * 관리자 수동 실행이 다시 만들기 전에 오늘 추천과 그 항목·다시 추천 장을 지운다(S15P31E101-671 D5). 잠금 순서는 하루 목표 다음 추천이다. 다시
     * 추천이 진행 중이면 지우지 않고 false를 돌려준다(D9). 추천이 없으면 지울 것이 없으므로 true다.
     */
    @Transactional
    public boolean deleteForRerun(long memberId, LocalDate date) {
        goals.findForUpdate(memberId, date);
        var found = recommendations.findForUpdate(memberId, date);
        if (found.isEmpty()) return true;
        LastMealRecommendation r = found.get();
        if (r.refreshing(today.now().toLocalDateTime(), properties.refreshTimeout())) return false;
        comboItems.deleteByRecommendation(r.getId());
        refreshPages.deleteByRecommendation(r.getId());
        recommendations.delete(r);
        recommendations.flush();
        return true;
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
        return Optional.of(new Retry(memberId, date, r.getBasis(), r.getAttemptCount(), now));
    }

    /** AI 호출 중 다른 실행이 처리했으면 응답을 버린다. */
    @Transactional
    public void finishRetry(Retry retry, LastMealItem item) {
        finishRetryCombo(
                retry,
                item == null
                        ? null
                        : new LastMealCombo(java.util.List.of(item), false, java.util.Map.of()));
    }

    @Transactional
    public void finishRetryCombo(Retry retry, LastMealCombo combo) {
        if (!retry.date().equals(today.get())
                || goals.findForUpdate(retry.memberId(), retry.date()).isEmpty()) return;
        var found = recommendations.findForUpdate(retry.memberId(), retry.date());
        LocalDateTime now = today.now().toLocalDateTime();
        if (found.isEmpty()
                || !due(found.get(), now)
                || found.get().getAttemptCount() != retry.attemptCount()) return;
        LastMealRecommendation r = found.get();
        if (hasEveningMeal(r)) r.abandon(now);
        else if (combo == null)
            r.failRetry(
                    now,
                    retry.startedAt().plus(properties.retryInterval()),
                    properties.maxAttempts());
        else {
            r.recommendComboOnRetry(combo, now);
            combos.save(r.getId(), 0, combo);
            notifyIfEligible(r);
        }
    }

    /** 지난 날짜나 열린 계획이 없는 재시도 대기를 확정한다(S15P31E101-476 A3). */
    @Transactional
    public void abandonRetry(long memberId, LocalDate date) {
        // 하루 목표가 이미 지워졌어도 남은 추천을 정리한다. 잠금 조회 순서는 유지한다.
        goals.findForUpdate(memberId, date);
        recommendations
                .findForUpdate(memberId, date)
                .ifPresent(
                        r -> {
                            if (r.getStatus() == LastMealRecommendationStatus.RETRY_PENDING) {
                                r.abandon(today.now().toLocalDateTime());
                            }
                        });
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
                    r.getMemberId(),
                    r.getRecommendationDate(),
                    r.getCombo() == null
                            ? r.getItem().getFoodName()
                            : r.getCombo().foods().stream()
                                    .map(LastMealItem::getFoodName)
                                    .collect(java.util.stream.Collectors.joining(", ")),
                    r.getDetails() != null && r.getDetails().isLightDinner());
        }
    }

    public record Retry(
            long memberId,
            LocalDate date,
            LastMealBasis basis,
            int attemptCount,
            LocalDateTime startedAt) {}
}
