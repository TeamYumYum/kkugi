package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.WorkoutSchedule;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record WorkoutScheduleListResponse(
        @Schema(
                        description = "기간 안의 본인 일정 전체. 예정일·일정 ID 오름차순. 비어 있으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<WorkoutScheduleResponse> items) {

    public static WorkoutScheduleListResponse from(List<WorkoutSchedule> schedules) {
        return new WorkoutScheduleListResponse(
                schedules.stream().map(WorkoutScheduleResponse::from).toList());
    }
}
