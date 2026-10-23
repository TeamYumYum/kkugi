package com.ssafy.kkugi.domain.growth.model;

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
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 주간 판정 기록(모델 문서 2.2, ERD 6장 {@code growth_weekly_judgment}). Coaching이 판정한 주간 운동 목표 결과를 받아 적은 것이다.
 * 회원·주당 하나이고 주 시작일은 받은 값을 그대로 쓴다(규칙 9).
 *
 * <p>달성 여부는 운영이 확인한 문의 복구에 한해 <b>미달성에서 달성으로만</b> 바뀐다(W15, 플랜 S15P31E101-225 설계 4·6, 2.2절 15번). 달성을
 * 취소하는 길은 두지 않는다. 이 방향 제한이 최고 기록 보존의 근거다. {@link Streak#count}는 저장된 이전 최고치를 들고 있지 않고 주어진 이력만으로 다시
 * 세므로, 달성이 미달성으로 되돌아갈 수 있으면 최고 기록이 줄어들 수 있다(Q-GROWTH-05, W11).
 *
 * <p>복구는 같은 주의 <b>행을 갱신한다. 행을 하나 더 쌓지 않는다</b>(2.2절 14번). 같은 주에 행이 둘이면 {@link Streak#count}가 {@code
 * IllegalArgumentException}을 던지고 회원·주 유일 제약도 깨진다.
 *
 * <p>{@code growth_daily_judgment}와 {@link DailyJudgment}는 그대로 불변이다. 식단은 같은 날짜의 최초 판정만 쓰고 재판정이 없다
 * (Q-GROWTH-13 식단 항목).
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

    /** 이 결과가 일반 판정인지 운영이 확인한 복구인지(설계 5). 기존 행은 마이그레이션에서 {@code INITIAL}로 채웠다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "result_kind", nullable = false, length = 30)
    private WeeklyResultKind resultKind;

    /** 처음 반영한 시각. 복구로 값이 바뀌어도 그대로 둔다. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 마지막으로 바뀐 시각. 복구가 없었으면 {@link #createdAt}과 같다. */
    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** Coaching이 보낸 일반 판정 결과를 적는다(규칙 8). */
    public static WeeklyJudgment record(Long memberId, LocalDate weekStartDate, boolean achieved) {
        WeeklyJudgment judgment = new WeeklyJudgment();
        judgment.memberId = requireMemberId(memberId);
        judgment.weekStartDate = requireWeekStartDate(weekStartDate);
        judgment.achieved = achieved;
        judgment.resultKind = WeeklyResultKind.INITIAL;
        return judgment;
    }

    /**
     * 그 주의 결과가 아직 없는데 복구를 받았을 때 달성으로 보관한다(설계 4). 성장 기록보다 결과가 먼저 도착할 수 있는 것과 같은 이유로, 복구도 일반 결과보다 먼저
     * 도착할 수 있다(W17).
     */
    public static WeeklyJudgment recovered(Long memberId, LocalDate weekStartDate) {
        WeeklyJudgment judgment = new WeeklyJudgment();
        judgment.memberId = requireMemberId(memberId);
        judgment.weekStartDate = requireWeekStartDate(weekStartDate);
        judgment.achieved = true;
        judgment.resultKind = WeeklyResultKind.RECOVERY;
        return judgment;
    }

    /**
     * 운영이 확인한 복구를 반영한다(W15). 이미 달성이면 아무것도 바꾸지 않는다. 그래서 같은 복구를 몇 번 보내도 값과 스트릭이 같다(W15의 재실행, T7).
     *
     * @return 값이 바뀌었으면 {@code true}. 호출자는 이 값이 {@code false}일 때 스트릭을 다시 셀 필요가 없다
     */
    public boolean recover() {
        if (achieved) {
            return false;
        }
        this.achieved = true;
        this.resultKind = WeeklyResultKind.RECOVERY;
        return true;
    }

    public StreakEntry toEntry() {
        return new StreakEntry(weekStartDate, achieved);
    }

    /**
     * 저장이나 그 밖의 부작용을 남기기 전에 계약을 확인한다(설계 3, 리뷰 R1 F4·R2 F4).
     *
     * <p>유스케이스가 회원별 잠금 행을 준비하기 전에 부른다. 계약을 어긴 입력이 잠금 행을 커밋해 두고 거부되면, 거부된 요청이 흔적을 남긴다.
     */
    public static void requireValid(Long memberId, LocalDate weekStartDate) {
        requireMemberId(memberId);
        requireWeekStartDate(weekStartDate);
    }

    /** 회원 식별자는 양수여야 한다. 계약 위반은 저장 전에 거부한다(설계 3). */
    private static Long requireMemberId(Long memberId) {
        if (memberId == null || memberId <= 0) {
            throw new IllegalArgumentException("회원 식별자가 양수가 아니다: " + memberId);
        }
        return memberId;
    }

    /** 주는 한국 시간 월요일로만 가리킨다. Growth는 받은 날짜를 다른 주로 바꾸지 않는다(규칙 9, Q-GROWTH-09). */
    private static LocalDate requireWeekStartDate(LocalDate weekStartDate) {
        if (weekStartDate == null || weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("주 시작일이 월요일이 아니다: " + weekStartDate);
        }
        return weekStartDate;
    }
}
