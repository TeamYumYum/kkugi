package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * 그날 체중 기록 본문(PUT /api/v1/weight-records/{recordedOn}). 범위는 모델이 확인한다.
 *
 * @param weightKg 체중(kg). 20 이상 300 이하, 소수 둘째 자리까지 저장한다
 */
public record WeightRecordPutRequest(
        @Schema(
                        description = "체중(kg). 20 이상 300 이하. 소수 셋째 자리 이하는 반올림해 저장한다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "65.5",
                        minimum = "20",
                        maximum = "300")
                @NotNull
                BigDecimal weightKg) {}
