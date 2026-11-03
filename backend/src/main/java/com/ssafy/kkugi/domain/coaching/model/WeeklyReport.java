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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 한 회원·한 주의 주간 리포트(REQ-COACH-09, ERD 5장 {@code weekly_report}, S15P31E101-460 D2). 회원·주마다 하나다. 내용은
 * 만든 뒤 바꾸지 않는다. 도착 알림을 보낸 시각만 한 번 적는다.
 */
@Entity
@Table(
        name = "weekly_report",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_weekly_report_member_id_week_start_date",
                        columnNames = {"member_id", "week_start_date"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 리포트의 주 월요일(한국 시간). */
    @Column(name = "week_start_date", nullable = false)
    private LocalDate weekStartDate;

    /** 기간 시작일. 온보딩한 주는 온보딩일이고 그 밖은 주 월요일이다. 기간 끝은 늘 그 주 일요일이다. */
    @Column(name = "period_start_date", nullable = false)
    private LocalDate periodStartDate;

    /** 조회 조건으로 쓰지 않는 시점 값이라 JSON 하나로 둔다(스키마 규칙 2장). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content", nullable = false)
    private WeeklyReportContent content;

    /** 도착 알림을 보낸 시각. 보내기 전은 null이다. */
    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    private WeeklyReport(
            Long memberId,
            LocalDate weekStartDate,
            LocalDate periodStartDate,
            WeeklyReportContent content) {
        if (memberId == null
                || weekStartDate == null
                || weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY
                || periodStartDate == null
                || periodStartDate.isBefore(weekStartDate)
                || periodStartDate.isAfter(weekStartDate.plusDays(6))
                || content == null) {
            throw new IllegalArgumentException("주간 리포트 값이 올바르지 않다");
        }
        this.memberId = memberId;
        this.weekStartDate = weekStartDate;
        this.periodStartDate = periodStartDate;
        this.content = content;
    }

    public static WeeklyReport of(
            Long memberId,
            LocalDate weekStartDate,
            LocalDate periodStartDate,
            WeeklyReportContent content) {
        return new WeeklyReport(memberId, weekStartDate, periodStartDate, content);
    }

    /** 기간 끝(그 주 일요일). */
    public LocalDate periodEndDate() {
        return weekStartDate.plusDays(6);
    }

    public boolean isNotified() {
        return notifiedAt != null;
    }

    /** 도착 알림을 보냈다고 적는다. 이미 적혀 있으면 바꾸지 않고 거짓을 돌려준다. */
    public boolean markNotified(LocalDateTime at) {
        if (notifiedAt != null) {
            return false;
        }
        this.notifiedAt = at;
        return true;
    }
}
