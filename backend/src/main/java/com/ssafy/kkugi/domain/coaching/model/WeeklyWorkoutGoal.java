package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 주간 운동 목표의 한 행: "이 주부터 이 목표"(ERD 5장 {@code weekly_workout_goal}, S15P31E101-258). 목표를 바꿀 때만 행이
 * 생기고, 어떤 주의 목표는 그 주 이하의 가장 늦은 행이다. 그래서 지난 주의 목표는 나중 변경으로 바뀌지 않는다. 코칭 계획 버전과 따로 둔다(모델 문서 7장).
 *
 * <p>처음 설정하면 이번 주 행(목표 1, 첫 주)과 다음 주 행(선택한 횟수)이 함께 생긴다. 그 뒤 변경은 다음 주 행만 만들거나 고친다(정책 1장 2·3).
 */
@Entity
@Table(
        name = "weekly_workout_goal",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_weekly_workout_goal_member_id_effective_week_start_date",
                        columnNames = {"member_id", "effective_week_start_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyWorkoutGoal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 이 목표가 적용되기 시작하는 주의 월요일(한국 시간, REQ-NF-06). */
    @Column(name = "effective_week_start_date", nullable = false)
    private LocalDate effectiveWeekStartDate;

    @Embedded private WeeklyWorkoutGoalCount targetCount;

    /** 처음 목표를 정한 주의 행이다. 회원마다 하나뿐이다. */
    @Column(name = "is_first_week", nullable = false)
    private boolean firstWeek;

    /** 이 행을 만든 시각. 259 판정과 문의 복구에서 "언제 정했는가"의 근거다. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 다음 주가 오기 전에 다시 바꾸면 바뀐다. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private WeeklyWorkoutGoal(
            Long memberId,
            LocalDate effectiveWeekStartDate,
            WeeklyWorkoutGoalCount targetCount,
            boolean firstWeek) {
        this.memberId = memberId;
        this.effectiveWeekStartDate = effectiveWeekStartDate;
        this.targetCount = targetCount;
        this.firstWeek = firstWeek;
    }

    /** 처음 목표를 정한 주의 행. 목표는 1회다. */
    public static WeeklyWorkoutGoal firstWeek(Long memberId, LocalDate weekStart) {
        return new WeeklyWorkoutGoal(memberId, weekStart, WeeklyWorkoutGoalCount.FIRST_WEEK, true);
    }

    /** 그 주부터 적용할 목표의 행. */
    public static WeeklyWorkoutGoal from(
            Long memberId, LocalDate weekStart, WeeklyWorkoutGoalCount targetCount) {
        return new WeeklyWorkoutGoal(memberId, weekStart, targetCount, false);
    }

    /**
     * 아직 시작하지 않은 주의 목표를 마지막 선택으로 바꾼다. 이미 시작한 주의 행과 첫 주 행에는 부르지 않는다({@code WeeklyWorkoutGoalWriter}가
     * 지킨다).
     */
    public void changeTarget(WeeklyWorkoutGoalCount targetCount) {
        this.targetCount = targetCount;
    }
}
