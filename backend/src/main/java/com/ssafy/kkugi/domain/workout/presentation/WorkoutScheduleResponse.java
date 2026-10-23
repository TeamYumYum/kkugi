package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.WorkoutSchedule;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** 운동 일정 하나. 루틴 이름·구성은 넣지 않고 폰이 routineId로 루틴 사본과 결합한다(D07). */
public record WorkoutScheduleResponse(
        @Schema(description = "일정 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long id,
        @Schema(
                        description = "루틴 ID. 루틴이 삭제된 완료 일정은 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long routineId,
        @Schema(
                        description = "예정일. yyyy-MM-dd. 수행 기록의 귀속일이 아니다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-25")
                LocalDate scheduledDate,
        @Schema(
                        description = "연결된 완료 세션 ID. null이면 미완료(지난 미수행 포함)",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long completedSessionId) {

    public static WorkoutScheduleResponse from(WorkoutSchedule schedule) {
        return new WorkoutScheduleResponse(
                schedule.getId(),
                schedule.getRoutineId(),
                schedule.getScheduledDate(),
                schedule.getCompletedSessionId());
    }
}
