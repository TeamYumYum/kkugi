package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

/** 관리자 수동 실행 요청(S15P31E101-520). 업무 규칙(월요일, 이번 주 이하, 대상 회원)은 서비스가 검사한다. */
public record WeeklyReportManualRunRequest(
        @Schema(description = "대상 회원 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Positive
                Long memberId,
        @Schema(
                        description = "리포트의 주 월요일. yyyy-MM-dd. 이번 주(한국 시간)까지",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-26")
                @NotNull
                LocalDate weekStartDate) {}
