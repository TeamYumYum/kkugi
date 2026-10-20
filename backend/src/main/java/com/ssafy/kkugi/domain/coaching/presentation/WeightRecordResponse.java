package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.model.WeightRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 체중 기록 하나. */
public record WeightRecordResponse(
        @Schema(
                        description = "기록 날짜. yyyy-MM-dd, 한국 시간 기준",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-19")
                LocalDate recordedOn,
        @Schema(
                        description = "체중(kg). 소수 둘째 자리",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "65.50")
                BigDecimal weightKg) {

    public static WeightRecordResponse from(WeightRecord record) {
        return new WeightRecordResponse(record.getRecordedOn(), record.getWeight().getValue());
    }
}
