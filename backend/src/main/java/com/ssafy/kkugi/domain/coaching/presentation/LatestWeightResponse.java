package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.LatestWeight;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 현재 몸무게. 가장 최근 체중 기록이고, 기록이 없으면 온보딩 때 입력한 시작 체중이다. */
public record LatestWeightResponse(
        @Schema(
                        description = "체중(kg). 소수 둘째 자리",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "64.50")
                BigDecimal weightKg,
        @Schema(
                        description = "기록 날짜. yyyy-MM-dd, 한국 시간 기준. 체중 기록이 없어 시작 체중으로 대신했으면 null",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        nullable = true,
                        example = "2026-10-22")
                LocalDate recordedOn) {

    public static LatestWeightResponse from(LatestWeight latest) {
        return new LatestWeightResponse(latest.weightKg(), latest.recordedOn());
    }
}
