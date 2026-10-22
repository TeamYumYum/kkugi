package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.DailySummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record DailySummaryResponse(
        @Schema(
                        description = "요약 날짜",
                        example = "2026-10-21",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate date,
        @Schema(
                        description = "그날 목표가 준비되었는가. false면 폰은 목표 준비 중으로 보이고 목표·남은 칼로리는 null이다",
                        example = "true",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean goalReady,
        @Schema(
                        description = "그날 목표 칼로리(kcal). 소수 첫째 자리까지",
                        example = "1500.0",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal targetKcal,
        @Schema(
                        description = "그날 섭취 칼로리(kcal). 기록이 없으면 0",
                        example = "650",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int intakeKcal,
        @Schema(
                        description = "남은 칼로리(kcal) = 목표 − 섭취. 더 먹으면 음수",
                        example = "850.0",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal remainingKcal,
        @Schema(
                        description = "서버가 읽은 한국 시각. 오프라인일 때 언제 기준인지 보인다",
                        example = "2026-10-21T12:30:00+09:00",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime asOf) {

    public static DailySummaryResponse from(DailySummary summary) {
        return new DailySummaryResponse(
                summary.date(),
                summary.goalReady(),
                summary.targetKcal(),
                summary.intakeKcal(),
                summary.remainingKcal(),
                summary.asOf());
    }
}
