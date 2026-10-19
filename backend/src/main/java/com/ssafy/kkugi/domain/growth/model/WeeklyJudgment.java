package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.Column;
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

/**
 * 주간 판정 기록(모델 문서 2.2, ERD 6장 {@code growth_weekly_judgment}). Coaching이 판정한 주간 운동 목표 결과를 받아 적은 것이다.
 * 회원·주당 하나이고, 만든 뒤 달성 여부가 바뀌지 않는다. 주 시작일은 받은 값을 그대로 쓴다(규칙 9).
 */
@Entity
@Table(
        name = "growth_weekly_judgment",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_growth_weekly_judgment_member_id_week_start_date",
                        columnNames = {"member_id", "week_start_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyJudgment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 한국 시간 월요일 0시에 시작하는 주를 그 월요일 날짜로 가리킨다(Q-GROWTH-09). */
    @Column(name = "week_start_date", nullable = false)
    private LocalDate weekStartDate;

    @Column(name = "is_achieved", nullable = false)
    private boolean achieved;

    /** 반영한 시각. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static WeeklyJudgment record(Long memberId, LocalDate weekStartDate, boolean achieved) {
        WeeklyJudgment judgment = new WeeklyJudgment();
        judgment.memberId = memberId;
        judgment.weekStartDate = weekStartDate;
        judgment.achieved = achieved;
        return judgment;
    }

    public StreakEntry toEntry() {
        return new StreakEntry(weekStartDate, achieved);
    }
}
