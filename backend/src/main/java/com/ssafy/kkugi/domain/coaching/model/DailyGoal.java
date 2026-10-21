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

/**
 * 하루 목표(ERD 5장 {@code daily_goal}, 모델 문서 2.2). 회원·날짜당 하나이고, 만들 때 그날 열린 계획의 목표 칼로리를 복사해 이후 바꾸지 않는다
 * (Q-COACH-03). 달성 판정은 S15P31E101-167에서 더한다.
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
}
