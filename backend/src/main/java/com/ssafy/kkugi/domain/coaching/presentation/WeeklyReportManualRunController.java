package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportManualRunService;
import com.ssafy.kkugi.global.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 주간 리포트 관리자 수동 실행(S15P31E101-520). {@code kkugi.coaching.weekly-report.manual-run-enabled=true}일
 * 때만 빈이 등록되고, 꺼지면 경로가 없다(D2). backend 서버는 운영 겸용 한 대뿐이라 확인하는 동안만 켜고 바로 끈다(리뷰 X2, 배포 Runbook). ADMIN만
 * 부르고 대상 회원은 제한하지 않는다(D1). 회원 ID를 본문에 받는 것은 관리자 API라서다(API 규약 6장). 시험용이라 계약 파일에 넣지 않는다(D3).
 */
@Tag(name = "Admin")
@RestController
@RequestMapping(WeeklyReportManualRunController.PATH)
@PreAuthorize("hasRole('ADMIN')")
@ConditionalOnProperty(
        prefix = "kkugi.coaching.weekly-report",
        name = "manual-run-enabled",
        havingValue = "true")
@RequiredArgsConstructor
public class WeeklyReportManualRunController {
    static final String PATH = "/api/v1/admin/weekly-reports/run";

    private final WeeklyReportManualRunService service;

    @Operation(
            operationId = "runWeeklyReportManually",
            summary = "주간 리포트 수동 실행(확인할 때만 켬)",
            description =
                    "한 회원·한 주의 주간 리포트를 지우고 지금 기록으로 다시 만든 뒤 도착 알림을 보낸다. 하루 목표·주간 운동 판정은 다시 하지 않는다."
                            + " 응답 commentSource=FIXED는 기록이 없거나 AI가 실패한 경우이고, notified=true는 발송을 요청했다는 뜻이다."
                            + " 오류: INVALID_INPUT(400) 월요일이 아님, 지난주보다 늦음, 대상 회원이 아님, 형식 오류,"
                            + " CONFLICT(409) 다른 실행이 먼저 만듦, FORBIDDEN(403) ADMIN이 아님, UNAUTHORIZED(401)")
    @PostMapping
    public ResponseEntity<ApiResponse<WeeklyReportManualRunResponse>> run(
            @Valid @RequestBody WeeklyReportManualRunRequest request) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WeeklyReportManualRunResponse.from(
                                service.run(request.memberId(), request.weekStartDate()))));
    }
}
