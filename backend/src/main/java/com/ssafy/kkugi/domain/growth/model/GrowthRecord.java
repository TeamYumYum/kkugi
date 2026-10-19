package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 성장 기록(모델 문서 2.2, ERD 6장 {@code growth_record}). 회원당 하나이고 식단 스트릭(일)과 운동 스트릭(주)을 함께 담는다. 두 스트릭은 언제나
 * 그 회원의 판정 기록 전체로 센 값이며 서로에게 영향을 주지 않는다(규칙 10). 꾸기 캐릭터는 이 기록이 있다는 것으로 나타나고 따로 상태를 두지 않는다.
 *
 * <p>버전은 동시 갱신 감지에만 쓴다. 판정 결과를 받아들일 때마다 값이 바뀌지 않아도 버전을 올리는 일은 저장소의 잠금 조회가 맡는다(플랜 설계 결정 8).
 */
@Entity
@Table(
        name = "growth_record",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_growth_record_member_id",
                        columnNames = {"member_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GrowthRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;

    @Embedded
    @AttributeOverride(
            name = "current",
            column = @Column(name = "diet_streak_days", nullable = false))
    @AttributeOverride(
            name = "longest",
            column = @Column(name = "diet_longest_days", nullable = false))
    @AttributeOverride(name = "lastJudgedOn", column = @Column(name = "diet_last_judged_on"))
    private Streak dietStreak;

    @Embedded
    @AttributeOverride(
            name = "current",
            column = @Column(name = "workout_streak_weeks", nullable = false))
    @AttributeOverride(
            name = "longest",
            column = @Column(name = "workout_longest_weeks", nullable = false))
    @AttributeOverride(
            name = "lastJudgedOn",
            column = @Column(name = "workout_last_week_start_date"))
    private Streak workoutStreak;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /**
     * 성장을 시작한다(규칙 1, 13). 보관된 판정 기록이 없으면 식단 0일·운동 0주로 열리고, 성장 기록보다 먼저 도착해 보관된 판정 기록이 있으면 그 기록으로 센다.
     *
     * @param dailyHistory 그 회원의 하루 판정 기록 전체
     * @param weeklyHistory 그 회원의 주간 판정 기록 전체
     */
    public static GrowthRecord start(
            Long memberId,
            LocalDate startedOn,
            List<StreakEntry> dailyHistory,
            List<StreakEntry> weeklyHistory) {
        GrowthRecord record = new GrowthRecord();
        record.memberId = memberId;
        record.startedOn = startedOn;
        record.dietStreak = Streak.count(StreakUnit.DAY, dailyHistory);
        record.workoutStreak = Streak.count(StreakUnit.WEEK, weeklyHistory);
        return record;
    }

    /** 하루 판정 기록 전체로 식단 스트릭을 다시 센다. 운동 스트릭은 그대로다(규칙 10). */
    public void recountDiet(List<StreakEntry> dailyHistory) {
        this.dietStreak = Streak.count(StreakUnit.DAY, dailyHistory);
    }

    /** 주간 판정 기록 전체로 운동 스트릭을 다시 센다. 식단 스트릭은 그대로다(규칙 10). */
    public void recountWorkout(List<StreakEntry> weeklyHistory) {
        this.workoutStreak = Streak.count(StreakUnit.WEEK, weeklyHistory);
    }
}
