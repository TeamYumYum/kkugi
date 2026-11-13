package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.LastMealManualRunService;
import java.time.LocalDate;

/** 관리자 수동 실행 결과. 음식 이름은 싣지 않는다(S15P31E101-671 D6). 내용은 대상 회원이 앱에서 본다. */
public record LastMealManualRunResponse(
        long memberId, LocalDate date, String status, boolean notified) {

    static LastMealManualRunResponse from(LastMealManualRunService.Result result) {
        return new LastMealManualRunResponse(
                result.memberId(), result.date(), result.status().name(), result.notified());
    }
}
