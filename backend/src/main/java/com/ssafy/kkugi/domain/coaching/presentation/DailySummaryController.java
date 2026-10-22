package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.DailySummaryService;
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

/** 그날 칼로리 요약(REQ-COACH-04·05, REQ-HOME-03). 로그인한 회원 자신의 요약만 다룬다(REQ-NF-02). */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/daily-summaries")
@RequiredArgsConstructor
public class DailySummaryController {

    private final DailySummaryService dailySummaryService;

    @Operation(
            operationId = "getDailySummary",
            summary = "그날 칼로리 요약",
            description =
                    "그날 목표·섭취·남은 칼로리를 돌려준다. 저장하지 않으므로 식사를 저장하거나 지운 뒤 다시 조회하면 바로 반영된다. 날짜는 한국 시간 기준이다."
                            + " 목표가 아직 없으면 오류 대신 goalReady=false이고 목표·남은 칼로리는 null이다(섭취는 보인다)."
                            + " 오류: INVALID_INPUT(400) 오늘보다 뒤 날짜, 1000-01-01보다 이른 날짜, 날짜 형식이 틀림,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인 필요")
    @GetMapping("/{date}")
    public ResponseEntity<ApiResponse<DailySummaryResponse>> get(
            @Parameter(description = "요약 날짜. yyyy-MM-dd", example = "2026-10-21")
                    @PathVariable
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate date,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        DailySummaryResponse.from(
                                dailySummaryService.get(member.memberId(), date))));
    }
}
