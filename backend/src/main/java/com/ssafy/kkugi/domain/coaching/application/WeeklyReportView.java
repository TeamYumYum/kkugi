package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import java.time.LocalDate;

/** 조회용 주간 리포트. 기간은 시작일부터 그 주 일요일까지다. */
public record WeeklyReportView(
        LocalDate weekStartDate,
        LocalDate periodStartDate,
        LocalDate periodEndDate,
        WeeklyReportContent content) {

    static WeeklyReportView from(WeeklyReport report) {
        return new WeeklyReportView(
                report.getWeekStartDate(),
                report.getPeriodStartDate(),
                report.periodEndDate(),
                report.getContent());
    }
}
