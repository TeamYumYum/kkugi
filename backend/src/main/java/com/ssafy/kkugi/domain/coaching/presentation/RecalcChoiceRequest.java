package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * 목표 칼로리 다시 계산 선택 본문(POST /api/v1/coaching-plan/me/recalc-choice). 값이 없으면 "그대로 두기"로 읽지 않고 거절한다. 공통
 * Jackson 설정상 {@code 1}, {@code "true"}도 true로 읽는다.
 *
 * @param recalculate true면 다시 계산, false면 그대로 두기
 */
public record RecalcChoiceRequest(
        @Schema(
                        description = "true면 지금 프로필로 목표 칼로리를 다시 계산하고, false면 목표를 그대로 두고 안내만 닫는다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "true")
                @NotNull
                Boolean recalculate) {}
