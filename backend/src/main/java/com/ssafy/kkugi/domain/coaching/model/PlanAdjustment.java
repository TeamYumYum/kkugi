package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * 주간 재조정 기록(ERD 5장 {@code plan_adjustment}, 모델 문서 2.1 코칭 계획). 회원·주(월요일)당 하나다. 유일 키가 같은 주의 두 번째 재조정을
 * 막는다(REQ-COACH-14). 만든 뒤 바뀌지 않는다. 다시 계산은 이 기록을 남기지 않는다.
 */
@Entity
@Table(
        name = "plan_adjustment",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_plan_adjustment_member_id_week_start_date",
                        columnNames = {"member_id", "week_start_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlanAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 그 주 월요일(한국 시간, REQ-NF-06). */
    @Column(name = "week_start_date", nullable = false)
    private LocalDate weekStartDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 30)
    private PlanAdjustmentOutcome outcome;

    /** 사유 코드. 예: NOT_ENOUGH_RECORDS, STALE. 없으면 비어 있다. */
    @Column(name = "reason", length = 40)
    private String reason;

    /** 이 재조정으로 연 계획 버전. 열지 않았으면 비어 있다. */
    @Column(name = "program_id")
    private Long programId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static PlanAdjustment of(
            long memberId,
            LocalDate weekStartDate,
            PlanAdjustmentOutcome outcome,
            String reason,
            Long programId) {
        if (weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("주 시작일은 월요일이다: " + weekStartDate);
        }
        PlanAdjustment adjustment = new PlanAdjustment();
        adjustment.memberId = memberId;
        adjustment.weekStartDate = weekStartDate;
        adjustment.outcome = outcome;
        adjustment.reason = reason;
        adjustment.programId = programId;
        return adjustment;
    }
}
