package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportQueryService;
import com.ssafy.kkugi.global.response.ApiResponse;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 주간 리포트(REQ-COACH-09). 로그인한 회원 자신의 리포트만 다룬다(REQ-NF-02). 리포트는 서버가 월요일에 만들고 폰은 읽기만 한다. */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/weekly-reports")
@RequiredArgsConstructor
public class WeeklyReportController {

    private final WeeklyReportQueryService queries;

    @Operation(
            operationId = "getLatestWeeklyReport",
            summary = "가장 최근 주간 리포트",
            description =
                    "가장 최근 주의 리포트를 돌려준다. 성장 탭 카드가 쓴다. 폰은 마지막으로 연 리포트의 주와 비교해 카드를 보인다."
                            + " 오류: NOT_FOUND(404) 아직 리포트가 없음, MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원,"
                            + " UNAUTHORIZED(401) 로그인 필요")
    @GetMapping("/me/latest")
    public ResponseEntity<ApiResponse<WeeklyReportResponse>> latest(
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(WeeklyReportResponse.from(queries.latest(member.memberId()))));
    }

    @Operation(
            operationId = "getWeeklyReport",
            summary = "그 주의 주간 리포트",
            description =
                    "그 주의 리포트를 돌려준다. 도착 알림을 누르면 알림의 weekStartDate로 부른다."
                            + " 오류: INVALID_INPUT(400) 월요일이 아니거나 날짜 형식이 틀림, NOT_FOUND(404) 그 주 리포트가 없음,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인 필요")
    @GetMapping("/me/{weekStartDate}")
    public ResponseEntity<ApiResponse<WeeklyReportResponse>> ofWeek(
            @Parameter(description = "리포트의 주 월요일. yyyy-MM-dd", example = "2026-11-09")
                    @PathVariable
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate weekStartDate,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        WeeklyReportResponse.from(
                                queries.ofWeek(member.memberId(), weekStartDate))));
    }
}
