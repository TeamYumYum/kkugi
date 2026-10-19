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
 * 하루 판정 기록(모델 문서 2.2, ERD 6장 {@code growth_daily_judgment}). Coaching이 판정한 하루 목표 결과를 받아 적은 것이다.
 * 회원·날짜당 하나이고, 만든 뒤 달성 여부가 바뀌지 않으며 지워지지 않는다(규칙 7). 성장 기록이 아직 없는 회원의 결과도 남긴다(규칙 13).
 */
@Entity
@Table(
        name = "growth_daily_judgment",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_growth_daily_judgment_member_id_goal_date",
                        columnNames = {"member_id", "goal_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DailyJudgment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 판정 대상 날짜. 한국 시간 기준 하루다(REQ-NF-06). */
    @Column(name = "goal_date", nullable = false)
    private LocalDate goalDate;

    @Column(name = "is_achieved", nullable = false)
    private boolean achieved;

    /** 반영한 시각. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static DailyJudgment record(Long memberId, LocalDate goalDate, boolean achieved) {
        DailyJudgment judgment = new DailyJudgment();
        judgment.memberId = memberId;
        judgment.goalDate = goalDate;
        judgment.achieved = achieved;
        return judgment;
    }

    public StreakEntry toEntry() {
        return new StreakEntry(goalDate, achieved);
    }
}
