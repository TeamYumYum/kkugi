package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 관리자 수동 실행 요청(S15P31E101-671). 날짜는 받지 않고 오늘(한국 시간)만 만든다(D1). */
public record LastMealManualRunRequest(
        @Schema(description = "대상 회원 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Positive
                Long memberId) {}
