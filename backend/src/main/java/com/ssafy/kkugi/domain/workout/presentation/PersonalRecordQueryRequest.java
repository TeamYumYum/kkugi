package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 종목별 현재 PR 조회 조건(GET /api/v1/personal-records의 쿼리, S15P31E101-563). 누락·0 이하·숫자가 아닌 값은 400
 * INVALID_INPUT이다. 회원은 인증 정보에서 읽으므로 받지 않는다.
 *
 * @param exerciseId 조회할 종목 ID
 */
public record PersonalRecordQueryRequest(
        @Schema(
                        description = "조회할 종목 ID",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        minimum = "1",
                        example = "12")
                @NotNull
                @Positive
                Long exerciseId) {}
