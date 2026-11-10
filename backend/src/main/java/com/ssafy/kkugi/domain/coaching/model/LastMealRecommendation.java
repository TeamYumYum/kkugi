package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 회원·날짜당 마지막 끼니 추천과 재시도 상태(REQ-COACH-08, S15P31E101-474). */
@Entity
@Table(
        name = "last_meal_recommendation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_last_meal_recommendation_member_id_recommendation_date",
                        columnNames = {"member_id", "recommendation_date"}),
        indexes =
                @Index(
                        name = "idx_last_meal_recommendation_status_next_attempt_at",
                        columnList = "status,next_attempt_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LastMealRecommendation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "recommendation_date", nullable = false)
    private LocalDate recommendationDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private LastMealRecommendationStatus status;

    @Embedded private LastMealBasis basis;
    @Embedded private LastMealItem item;
    @Embedded private LastMealDetails details = new LastMealDetails();
    @jakarta.persistence.Transient private LastMealCombo combo;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

    @Column(name = "refresh_count", nullable = false)
    private int refreshCount;

    @Column(name = "refresh_requested_at")
    private LocalDateTime refreshRequestedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_refresh_result", length = 30)
    private LastMealRefreshResult lastRefreshResult;

    /** 만료되지 않은 요청만 진행 중으로 본다(S15P31E101-513 D7). */
    public boolean refreshing(LocalDateTime now, java.time.Duration timeout) {
        return refreshRequestedAt != null && !refreshRequestedAt.plus(timeout).isBefore(now);
    }

    /** 횟수와 진행 상태를 확인하고 요청 시각을 기록한다(S15P31E101-513 D5). */
    public void requestRefresh(LocalDateTime now, int maximum, java.time.Duration timeout) {
        if (refreshCount >= maximum)
            throw new BusinessException(ErrorCode.LAST_MEAL_REFRESH_UNAVAILABLE);
        if (refreshing(now, timeout))
            throw new BusinessException(ErrorCode.LAST_MEAL_REFRESH_IN_PROGRESS);
        refreshRequestedAt = now;
    }

    /** 같은 요청의 만료되지 않은 결과만 반영한다. 만료는 횟수 없이 정리한다(S15P31E101-513 D5·D7). */
    public boolean finishRefresh(
            LocalDateTime requestedAt,
            LastMealRefreshResult result,
            LocalDateTime now,
            java.time.Duration timeout) {
        if (refreshRequestedAt == null || !refreshRequestedAt.equals(requestedAt)) return false;
        if (result == null) invalid();
        if (!refreshing(now, timeout)) {
            lastRefreshResult = LastMealRefreshResult.AI_FAILED;
            refreshRequestedAt = null;
            return false;
        }
        if (result != LastMealRefreshResult.AI_FAILED) refreshCount++;
        lastRefreshResult = result;
        refreshRequestedAt = null;
        return true;
    }

    /** 다시 추천 장을 받았으면 배치 항목 없이 재시도만 끝낸다(S15P31E101-513 D4). */
    public void completeRetryAfterRefresh() {
        if (status != LastMealRecommendationStatus.RETRY_PENDING) return;
        status = LastMealRecommendationStatus.UNAVAILABLE;
        nextAttemptAt = null;
    }

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private LastMealRecommendation(Long memberId, LocalDate date, LastMealBasis basis) {
        if (memberId == null || memberId <= 0 || date == null || basis == null) invalid();
        this.memberId = memberId;
        this.recommendationDate = date;
        this.basis = basis;
        this.attemptCount = 1;
    }

    /** 목표의 90% 이상을 섭취한 결과를 만든다(REQ-COACH-08, S15P31E101-474). */
    public static LastMealRecommendation goalMet(
            Long memberId, LocalDate date, LastMealBasis basis) {
        LastMealRecommendation result = new LastMealRecommendation(memberId, date, basis);
        if (!basis.isGoalMet()) invalid();
        result.status = LastMealRecommendationStatus.GOAL_MET;
        return result;
    }

    /** 목표 미달 근거와 범위 안 항목으로 추천을 만든다(REQ-COACH-08, S15P31E101-474). */
    public static LastMealRecommendation recommended(
            Long memberId, LocalDate date, LastMealBasis basis, LastMealItem item) {
        LastMealRecommendation result = new LastMealRecommendation(memberId, date, basis);
        result.checkItem(item);
        result.item = item;
        result.status = LastMealRecommendationStatus.RECOMMENDED;
        return result;
    }

    /** 조합 합계로 검사하고 기존 단일 열에는 첫 음식을 채운다(S15P31E101-583). */
    public static LastMealRecommendation recommendedCombo(
            Long memberId, LocalDate date, LastMealBasis basis, LastMealCombo combo) {
        var result = new LastMealRecommendation(memberId, date, basis);
        result.applyCombo(combo);
        result.status = LastMealRecommendationStatus.RECOMMENDED;
        return result;
    }

    private void applyCombo(LastMealCombo combo) {
        if (basis.isGoalMet() || combo == null) invalid();
        this.combo = combo;
        this.item = combo.first();
        this.details = new LastMealDetails(combo);
    }

    /** 재시도에서도 조합과 표시 값을 함께 확정한다(S15P31E101-583). */
    public void recommendComboOnRetry(LastMealCombo combo, LocalDateTime now) {
        requireRetry(now);
        applyCombo(combo);
        this.attemptCount++;
        this.status = LastMealRecommendationStatus.RECOMMENDED;
        this.nextAttemptAt = null;
    }

    /** 첫 실패를 기록하고 다음 시도를 예약한다(REQ-COACH-08, S15P31E101-474). */
    public static LastMealRecommendation firstAttemptFailed(
            Long memberId, LocalDate date, LastMealBasis basis, LocalDateTime nextAttemptAt) {
        LastMealRecommendation result = new LastMealRecommendation(memberId, date, basis);
        if (basis.isGoalMet() || nextAttemptAt == null) invalid();
        result.status = LastMealRecommendationStatus.RETRY_PENDING;
        result.nextAttemptAt = nextAttemptAt;
        return result;
    }

    /** 재시도에 성공한 항목을 확정한다(REQ-COACH-08, S15P31E101-474). */
    public void recommendOnRetry(LastMealItem item, LocalDateTime now) {
        requireRetry(now);
        checkItem(item);
        this.item = item;
        this.attemptCount++;
        this.status = LastMealRecommendationStatus.RECOMMENDED;
        this.nextAttemptAt = null;
    }

    /** 실패 횟수를 늘리고 최대 횟수에 닿으면 확정한다(REQ-COACH-08, S15P31E101-474). */
    public void failRetry(LocalDateTime now, LocalDateTime nextAttemptAt, int maxAttempts) {
        requireRetry(now);
        if (maxAttempts < 1
                || (attemptCount + 1 < maxAttempts
                        && (nextAttemptAt == null || !nextAttemptAt.isAfter(now)))) invalid();
        this.attemptCount++;
        if (attemptCount >= maxAttempts) {
            this.status = LastMealRecommendationStatus.UNAVAILABLE;
            this.nextAttemptAt = null;
        } else {
            this.nextAttemptAt = nextAttemptAt;
        }
    }

    /** 기준 시각 이후 식사가 생기면 재시도를 중단한다(REQ-COACH-08, S15P31E101-474). */
    public void abandon(LocalDateTime now) {
        requireRetry(now);
        this.status = LastMealRecommendationStatus.UNAVAILABLE;
        this.nextAttemptAt = null;
    }

    /** 음식 추천의 첫 알림 시각만 기록한다(REQ-COACH-08, S15P31E101-474). */
    public boolean markNotified(LocalDateTime now) {
        if (status != LastMealRecommendationStatus.RECOMMENDED || notifiedAt != null) return false;
        if (now == null) invalid();
        this.notifiedAt = now;
        return true;
    }

    private void checkItem(LastMealItem item) {
        if (basis.isGoalMet()
                || item == null
                || !basis.recommendableKcalRange().contains(item.exactKcal())) invalid();
    }

    private void requireRetry(LocalDateTime now) {
        if (status != LastMealRecommendationStatus.RETRY_PENDING || now == null) invalid();
    }

    private static void invalid() {
        throw new BusinessException(ErrorCode.INVALID_INPUT);
    }
}
