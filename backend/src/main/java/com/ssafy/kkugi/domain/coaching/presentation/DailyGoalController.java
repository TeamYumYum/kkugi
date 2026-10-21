package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.DailyGoalService;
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

/** 날짜별 하루 목표(REQ-COACH-03). 로그인한 회원 자신의 목표만 다룬다(REQ-NF-02). */
@Tag(name = "Coaching")
@RestController
@RequestMapping("/api/v1/daily-goals")
@RequiredArgsConstructor
public class DailyGoalController {

    private final DailyGoalService dailyGoalService;

    @Operation(
            operationId = "getDailyGoal",
            summary = "그날 하루 목표",
            description =
                    "그날의 목표 칼로리를 돌려준다. 처음 조회할 때 그날 열린 코칭 계획 값으로 만들고 이후 바뀌지 않는다. 날짜는 한국 시간 기준이다."
                            + " 오류: NOT_FOUND(404) 코칭 계획이 아직 없거나 계획 시작일보다 이른 날짜(폰은 목표 준비 중으로 보인다),"
                            + " INVALID_INPUT(400) 오늘보다 뒤 날짜이거나 날짜 형식이 틀림,"
                            + " MEMBER_NOT_ONBOARDED(403) 온보딩 전 회원, UNAUTHORIZED(401) 로그인 필요")
    @GetMapping("/{goalDate}")
    public ResponseEntity<ApiResponse<DailyGoalResponse>> get(
            @Parameter(description = "목표 날짜. yyyy-MM-dd", example = "2026-10-20")
                    @PathVariable
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate goalDate,
            @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedMember member) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        DailyGoalResponse.from(dailyGoalService.get(member.memberId(), goalDate))));
    }
}
