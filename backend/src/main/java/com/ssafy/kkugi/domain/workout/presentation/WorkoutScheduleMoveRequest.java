package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** 바꿀 수 있는 속성은 예정일 하나다. 완료 여부는 기존 일정 모델이 검증한다. */
public record WorkoutScheduleMoveRequest(
        @Schema(
                        description = "새 예정일. yyyy-MM-dd. 미완료 일정은 과거 날짜도 된다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-27")
                @NotNull
                LocalDate scheduledDate) {}
