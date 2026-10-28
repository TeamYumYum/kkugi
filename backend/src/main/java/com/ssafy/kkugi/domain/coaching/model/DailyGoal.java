package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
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

/**
 * 하루 목표(ERD 5장 {@code daily_goal}, 모델 문서 2.2). 회원·날짜당 하나이고, 만들 때 그날 열린 계획의 목표 칼로리를
 * 복사한다(Q-COACH-03). 지난 날짜는 바꾸지 않는다. 회원이 다시 계산을 고른 날의 판정 전 목표만 새 계획 값으로 바꾼다(REQ-COACH-17, {@link
 * #retarget}). 그날이 끝나면 한 번 판정하고 그 결과를 뒤집지 않는다(REQ-COACH-11, Q-COACH-11).
 */
@Entity
@Table(
        name = "daily_goal",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_daily_goal_member_id_goal_date",
                        columnNames = {"member_id", "goal_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DailyGoal {

    private static final BigDecimal LOWER_RATIO = new BigDecimal("0.9");
    private static final BigDecimal UPPER_RATIO = new BigDecimal("1.1");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "goal_date", nullable = false)
    private LocalDate goalDate;

    @Column(name = "target_kcal", nullable = false, precision = 7, scale = 1)
    private BigDecimal targetKcal;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 판정과 다시 계산으로 바뀐다(S15P31E101-321). */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 판정 결과. null이면 아직 판정 전이다. */
    @Column(name = "is_achieved")
    private Boolean achieved;

    /** 판정한 한국 시각. 미달성도 기록한다. */
    @Column(name = "judged_at")
    private LocalDateTime judgedAt;

    /** 판정할 때 읽은 그날 섭취 칼로리. 자정 뒤 늦게 들어온 식사로 합계가 바뀌어도 판정 근거가 남는다. */
    @Column(name = "intake_kcal")
    private Integer intakeKcal;

    /**
     * 하루 목표 날짜를 확인한다. 오늘보다 뒤면 {@link ErrorCode#INVALID_INPUT}. 미리 만들면 그 사이 계획이 바뀌어도 옛 값이 굳는다. 저장소를
     * 조회하기 전에 부를 수 있도록 따로 둔다.
     *
     * @param today 한국 시간 기준 오늘(REQ-NF-06). 시계는 호출자가 읽는다
     */
    public static void checkGoalDate(LocalDate goalDate, LocalDate today) {
        if (goalDate.isAfter(today)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }

    /**
     * 그날 열린 계획으로 하루 목표를 만든다. 날짜 조건은 {@link #checkGoalDate}를 따르고, 계획이 그날 열려 있지 않으면 {@link
     * ErrorCode#NOT_FOUND}(모델 문서 1.1).
     */
    public static DailyGoal of(CoachingPlan plan, LocalDate goalDate, LocalDate today) {
        checkGoalDate(goalDate, today);
        if (!plan.isOpenOn(goalDate)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        DailyGoal goal = new DailyGoal();
        goal.memberId = plan.getMemberId();
        goal.goalDate = goalDate;
        goal.targetKcal = plan.getTargetKcal();
        return goal;
    }

    /**
     * 그날 섭취로 달성 여부를 판정한다. 섭취가 목표의 90% 이상 110% 이하이면 달성이다(Q-COACH-10, 양 끝 포함). MVP1은 운동 소모를 더하지 않는다.
     * 이미 판정된 목표는 바꾸지 않는다(Q-COACH-11).
     *
     * @return 이번에 판정했으면 true, 이미 판정되어 있었으면 false
     */
    public boolean judge(int intakeKcal, LocalDateTime judgedAt) {
        if (isJudged()) {
            return false;
        }
        BigDecimal intake = BigDecimal.valueOf(intakeKcal);
        this.achieved =
                intake.compareTo(targetKcal.multiply(LOWER_RATIO)) >= 0
                        && intake.compareTo(targetKcal.multiply(UPPER_RATIO)) <= 0;
        this.intakeKcal = intakeKcal;
        this.judgedAt = judgedAt;
        return true;
    }

    /**
     * 다시 계산으로 그날 열린 새 계획의 목표 칼로리로 바꾼다(REQ-COACH-17, 플랜 S15P31E101-313 U1). 이미 판정된 목표는 바꾸지
     * 않는다(Q-COACH-11). 계획이 이 날짜에 열려 있지 않으면 {@link IllegalStateException}이다.
     *
     * @return 바꿨으면 true, 판정되어 있어 그대로면 false
     */
    public boolean retarget(CoachingPlan plan) {
        if (isJudged()) {
            return false;
        }
        if (!plan.getMemberId().equals(memberId) || !plan.isOpenOn(goalDate)) {
            throw new IllegalStateException("그날 열린 같은 회원의 계획으로만 바꾼다. goalId=" + id);
        }
        this.targetKcal = plan.getTargetKcal();
        return true;
    }

    public boolean isJudged() {
        return achieved != null;
    }
}
