package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원의 주간 리포트 조회(REQ-COACH-09, S15P31E101-460 D9). 회원은 자기 리포트만 본다(REQ-NF-02). */
@Service
@RequiredArgsConstructor
public class WeeklyReportQueryService {

    private final WeeklyReportRepository reports;

    /** 가장 최근 주의 리포트. 없으면 404 NOT_FOUND다. */
    @Transactional(readOnly = true)
    public WeeklyReportView latest(long memberId) {
        return reports.findFirstByMemberIdOrderByWeekStartDateDesc(memberId)
                .map(WeeklyReportView::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /** 그 주의 리포트. 월요일이 아니면 400 INVALID_INPUT, 없으면 404 NOT_FOUND다. 다른 회원의 리포트도 404다. */
    @Transactional(readOnly = true)
    public WeeklyReportView ofWeek(long memberId, LocalDate weekStartDate) {
        if (weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "weekStartDate: 월요일이어야 한다");
        }
        return reports.findByMemberIdAndWeekStartDate(memberId, weekStartDate)
                .map(WeeklyReportView::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}
