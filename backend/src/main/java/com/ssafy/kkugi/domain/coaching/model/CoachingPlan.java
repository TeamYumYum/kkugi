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
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 코칭 계획의 버전 하나(ERD 5장 {@code program}, 모델 문서 2.2). 회원당 열린 버전({@code endedOn}이 빈 행)은 하나이고 DB 유일 제약도
 * 막는다. 프로필이 바뀌면 열린 버전에 재계산 대기를 켜고, 회원이 다시 계산을 고르면 이 버전을 닫고 새 버전을 연다(REQ-COACH-17).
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

    /**
     * 이 버전의 추정 상태(REQ-COACH-14). 이 열이 생기기 전(S15P31E101-497)에 만든 버전은 비어 있다. 그 회원의 첫 주간 재조정이 계획 계산
     * 입력으로 출발값을 만든다(구현 기준 2.3).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "estimate")
    private EstimateState estimate;

    /** 이 버전의 조정 근거(Q-COACH-09). 이 열이 생기기 전에 만든 버전은 비어 있다. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "basis")
    private AdjustmentBasis basis;

    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;

    /** 버전이 닫힌 날. 비어 있으면 열린 버전이다. */
    @Column(name = "ended_on")
    private LocalDate endedOn;

    /** 프로필이 바뀐 뒤 회원의 선택을 기다리는 시각. 비어 있으면 대기가 없다(REQ-COACH-17). */
    @Column(name = "recalc_requested_at")
    private LocalDateTime recalcRequestedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 버전 닫기와 재계산 대기 켜기·끄기로 바뀐다. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /**
     * 기본 공식으로 계획을 만든다(Q-COACH-01). 오늘부터 열린다. 첫 추정 상태와 근거(추천값 = 목표)를 함께 남긴다.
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
        plan.estimate = target.estimate();
        plan.basis =
                AdjustmentBasis.initial(
                        target.estimate().tdeeKcal(),
                        target.targetKcal(),
                        target.goalCheckNeeded());
        plan.startedOn = today;
        return plan;
    }

    /**
     * 주간 재조정으로 새 버전을 만든다(REQ-COACH-14, S15P31E101-498). 오늘부터 열린다. 이전 버전 닫기는 부르는 쪽이 같은 트랜잭션에서 먼저 한다.
     *
     * @param input 이번 계산에 쓴 현재 프로필과 최신 체중. 이 버전의 계산 입력으로 보관한다
     */
    public static CoachingPlan weekly(
            Long memberId,
            PlanInput input,
            BigDecimal targetKcal,
            MacroRatio ratio,
            EstimateState estimate,
            AdjustmentBasis basis,
            LocalDate today) {
        CoachingPlan plan = new CoachingPlan();
        plan.memberId = memberId;
        plan.targetKcal = targetKcal;
        plan.carbRatio = ratio.carbPercent();
        plan.proteinRatio = ratio.proteinPercent();
        plan.fatRatio = ratio.fatPercent();
        plan.calcInput = input;
        plan.source = PlanSource.WEEKLY;
        plan.estimate = estimate;
        plan.basis = basis;
        plan.startedOn = today;
        return plan;
    }

    /**
     * 회원이 직접 고친 목표로 새 버전을 만든다(REQ-COACH-14, S15P31E101-499 D5). 오늘부터 열린다. 계산 입력과 추정 상태는 이전 버전 값을
     * 잇고, 근거는 부르는 쪽이 이전 버전의 추천값을 담아 준다. 그래서 다음 주간 재조정은 회원 값이 아니라 지난 추천값에서 출발한다. 이전 버전 닫기는 부르는 쪽이 같은
     * 트랜잭션에서 먼저 한다.
     */
    public static CoachingPlan manual(
            CoachingPlan previous,
            BigDecimal targetKcal,
            MacroRatio ratio,
            AdjustmentBasis basis,
            LocalDate today) {
        CoachingPlan plan = new CoachingPlan();
        plan.memberId = previous.memberId;
        plan.targetKcal = targetKcal;
        plan.carbRatio = ratio.carbPercent();
        plan.proteinRatio = ratio.proteinPercent();
        plan.fatRatio = ratio.fatPercent();
        plan.calcInput = previous.calcInput;
        plan.source = PlanSource.MANUAL;
        plan.estimate = previous.estimate;
        plan.basis = basis;
        plan.startedOn = today;
        return plan;
    }

    /** 직접 수정 범위의 기준이 되는 추천값. 근거가 없는 옛 버전은 그 버전의 목표를 추천값으로 본다(D5). */
    public BigDecimal recommendedKcal() {
        return basis != null && basis.recommendedKcal() != null
                ? basis.recommendedKcal()
                : targetKcal;
    }

    /** 이 버전에서 회원이 목표를 직접 고칠 수 있는 범위. */
    public ManualRange manualRange() {
        return ManualRange.of(recommendedKcal(), calcInput.gender());
    }

    /** 목표는 두고 추정 상태와 근거만 바꾼다. 기록이 부족해 유지했거나, 회원이 직접 고친 계획이라 추천값만 남길 때 쓴다(구현 기준 4.2). 열린 버전에만 쓴다. */
    public void refreshEstimate(PlanInput input, EstimateState estimate, AdjustmentBasis basis) {
        if (endedOn != null) {
            throw new IllegalStateException("열린 버전만 추정을 바꾼다. id=" + id);
        }
        // 이번 계산에 쓴 입력을 남긴다. 남기지 않으면 신체 정보가 바뀐 회원은 매주 불확실성이 처음 값으로 되돌아간다(리뷰 U6)
        this.calcInput = input;
        this.estimate = estimate;
        this.basis = basis;
    }

    /** {@code date}에 이 버전이 열려 있었는가. 시작일은 포함하고 종료일은 포함하지 않는다(모델 문서 1.1). */
    public boolean isOpenOn(LocalDate date) {
        return !date.isBefore(startedOn) && (endedOn == null || date.isBefore(endedOn));
    }

    /** 재계산 대기를 켠다. 이미 켜져 있으면 시각만 새로 적는다(모델 문서 1.1). */
    public void requestRecalc(LocalDateTime requestedAt) {
        this.recalcRequestedAt = requestedAt;
    }

    /** 재계산 대기를 끈다. 이미 꺼져 있어도 그대로다. */
    public void clearRecalcRequest() {
        this.recalcRequestedAt = null;
    }

    public boolean isRecalcPending() {
        return recalcRequestedAt != null;
    }

    /**
     * 이 버전을 {@code date}로 닫는다. 그날부터는 새 버전이 열려 있어야 한다(모델 문서 1.1). 닫힌 버전에는 대기를 두지 않는다. 시작일과 같은 날 닫으면
     * 하루도 열려 있지 않은 버전이 된다(같은 날 두 번 다시 계산).
     */
    public void close(LocalDate date) {
        if (endedOn != null || date.isBefore(startedOn)) {
            throw new IllegalStateException("열린 버전만 시작일 이후로 닫는다. id=" + id);
        }
        this.endedOn = date;
        this.recalcRequestedAt = null;
    }
}
