package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 코칭 계획의 버전 하나(ERD 5장 {@code program}, 모델 문서 2.2). 회원당 열린 버전({@code endedOn}이 빈 행)은 하나이고 DB 유일 제약도
 * 막는다. MVP1은 기본 공식으로 만들기만 하므로 버전을 닫는 명령이 없다. 재계산 대기와 새 버전은 REQ-COACH-17 작업에서 더한다.
 */
@Entity
@Table(name = "program")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CoachingPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "target_kcal", nullable = false, precision = 7, scale = 1)
    private BigDecimal targetKcal;

    @Column(name = "carb_ratio", nullable = false, precision = 4, scale = 1)
    private BigDecimal carbRatio;

    @Column(name = "protein_ratio", nullable = false, precision = 4, scale = 1)
    private BigDecimal proteinRatio;

    @Column(name = "fat_ratio", nullable = false, precision = 4, scale = 1)
    private BigDecimal fatRatio;

    /** 이 버전을 만든 근거의 시점 값. 조회 조건으로 쓰지 않으므로 JSON 하나로 둔다(스키마 규칙 2장). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "calc_input", nullable = false)
    private PlanInput calcInput;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 30)
    private PlanSource source;

    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;

    /** 버전이 닫힌 날. 비어 있으면 열린 버전이다. */
    @Column(name = "ended_on")
    private LocalDate endedOn;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /**
     * 기본 공식으로 계획을 만든다(Q-COACH-01). 오늘부터 열린다.
     *
     * @param today 한국 시간 기준 오늘(REQ-NF-06). 나이 계산과 시작일에 쓴다
     */
    public static CoachingPlan byFormula(
            Long memberId, PlanInput input, TargetCalculator calculator, LocalDate today) {
        NutritionTarget target = calculator.calculate(input, today);
        CoachingPlan plan = new CoachingPlan();
        plan.memberId = memberId;
        plan.targetKcal = target.targetKcal();
        plan.carbRatio = target.ratio().carbPercent();
        plan.proteinRatio = target.ratio().proteinPercent();
        plan.fatRatio = target.ratio().fatPercent();
        plan.calcInput = input;
        plan.source = PlanSource.FORMULA;
        plan.startedOn = today;
        return plan;
    }

    /** {@code date}에 이 버전이 열려 있었는가. 시작일은 포함하고 종료일은 포함하지 않는다(모델 문서 1.1). */
    public boolean isOpenOn(LocalDate date) {
        return !date.isBefore(startedOn) && (endedOn == null || date.isBefore(endedOn));
    }
}
