package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * 주간 운동 목표 본문(PUT /api/v1/weekly-workout-goal/me). 범위는 모델이 확인한다. 소수는 요청을 읽을 때 거절된다(운영 Jackson 설정).
 *
 * @param targetCount 한 주에 할 운동 횟수. 정수 1 이상 7 이하
 */
public record WeeklyWorkoutGoalPutRequest(
        @Schema(
                        description = "한 주에 할 운동 횟수. 정수 1 이상 7 이하",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "3",
                        minimum = "1",
                        maximum = "7")
                @NotNull
                Integer targetCount) {}
