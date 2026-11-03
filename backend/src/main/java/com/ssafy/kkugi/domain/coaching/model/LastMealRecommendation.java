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
import java.math.BigDecimal;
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

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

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
                || !basis.recommendableKcalRange().contains(BigDecimal.valueOf(item.kcal())))
            invalid();
    }

    private void requireRetry(LocalDateTime now) {
        if (status != LastMealRecommendationStatus.RETRY_PENDING || now == null) invalid();
    }

    private static void invalid() {
        throw new BusinessException(ErrorCode.INVALID_INPUT);
    }
}
