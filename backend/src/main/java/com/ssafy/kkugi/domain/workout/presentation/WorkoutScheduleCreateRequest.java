package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** 구조만 검사한다. 오늘 이후·루틴 소유의 업무 규칙은 기존 일정 모델·서비스가 검증한다. */
public record WorkoutScheduleCreateRequest(
        @Schema(description = "예약할 본인 루틴 ID", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                Long routineId,
        @Schema(
                        description = "예정일. yyyy-MM-dd. 한국 날짜 오늘 이후",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-25")
                @NotNull
                LocalDate scheduledDate) {}
