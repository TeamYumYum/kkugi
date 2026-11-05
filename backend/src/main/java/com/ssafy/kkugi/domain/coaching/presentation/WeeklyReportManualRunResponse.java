package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportManualRunService;
import java.time.LocalDate;

/** 관리자 수동 실행 결과. 리포트 숫자와 코멘트 문장은 싣지 않는다(S15P31E101-520 D9). 내용은 대상 회원이 앱에서 본다. */
public record WeeklyReportManualRunResponse(
        long memberId, LocalDate weekStartDate, String commentSource, boolean notified) {

    static WeeklyReportManualRunResponse from(WeeklyReportManualRunService.Result result) {
        return new WeeklyReportManualRunResponse(
                result.memberId(),
                result.weekStartDate(),
                result.commentSource() == null ? null : result.commentSource().name(),
                result.notified());
    }
}
