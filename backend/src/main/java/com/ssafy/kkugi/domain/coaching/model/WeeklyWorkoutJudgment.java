package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * 한 회원·한 주의 주간 운동 목표 판정(ERD 5장 {@code weekly_workout_judgment}, S15P31E101-259 D4). 회원·주마다 한 번만 만들고
 * 바꾸지 않는다. 진행 중인 주는 달성했을 때만 만들고, 미달성은 주가 끝난 뒤 마감 판정에서만 만든다. 그래서 달성이 취소되지 않고, 미달성을 달성으로 바로잡는 것은 문의
 * 복구의 몫이다(범위 밖).
 */
@Entity
@Table(
        name = "weekly_workout_judgment",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_weekly_workout_judgment_member_id_week_start_date",
                        columnNames = {"member_id", "week_start_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyWorkoutJudgment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 판정한 주의 월요일(한국 시간). */
    @Column(name = "week_start_date", nullable = false)
    private LocalDate weekStartDate;

    @Column(name = "is_achieved", nullable = false)
    private boolean achieved;

    /** 판정 때 센 인정 운동 횟수. */
    @Column(name = "counted_count", nullable = false)
    private int countedCount;

    /** 그 주에 적용된 목표 횟수. */
    @Column(name = "target_count", nullable = false)
    private int targetCount;

    /** 판정한 시각(한국 시간). */
    @Column(name = "judged_at", nullable = false)
    private LocalDateTime judgedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private WeeklyWorkoutJudgment(
            Long memberId,
            LocalDate weekStartDate,
            int countedCount,
            int targetCount,
            LocalDateTime judgedAt) {
        if (memberId == null
                || weekStartDate == null
                || weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY
                || countedCount < 0
                || targetCount < 1
                || judgedAt == null) {
            throw new IllegalArgumentException("주간 운동 판정 값이 올바르지 않다");
        }
        this.memberId = memberId;
        this.weekStartDate = weekStartDate;
        this.countedCount = countedCount;
        this.targetCount = targetCount;
        this.achieved = achieves(countedCount, targetCount);
        this.judgedAt = judgedAt;
    }

    /** 인정 횟수가 목표 이상이면 달성이다(정책 1장 7). */
    public static boolean achieves(int countedCount, int targetCount) {
        return countedCount >= targetCount;
    }

    /** 판정을 만든다. 달성 여부는 {@link #achieves}로 정한다. */
    public static WeeklyWorkoutJudgment of(
            Long memberId,
            LocalDate weekStartDate,
            int countedCount,
            int targetCount,
            LocalDateTime judgedAt) {
        return new WeeklyWorkoutJudgment(
                memberId, weekStartDate, countedCount, targetCount, judgedAt);
    }
}
