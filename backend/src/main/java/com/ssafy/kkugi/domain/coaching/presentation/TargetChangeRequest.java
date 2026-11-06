package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * 목표 칼로리 직접 수정 본문(PUT /api/v1/coaching-plan/me/target, S15P31E101-499). 범위는 서버가 잠근 계획의 추천값으로 검사한다.
 *
 * @param targetKcal 회원이 정한 목표 칼로리(kcal)
 */
public record TargetChangeRequest(
        @Schema(
                        description =
                                "회원이 정한 목표 칼로리(kcal, 정수). 계획 조회의 manualRange 안이어야 한다. 새 값은 내일 하루 목표부터 적용된다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "1700")
                @NotNull
                Integer targetKcal) {}
