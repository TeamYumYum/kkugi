package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.WorkoutRecordListItem;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record WorkoutRecordListResponse(
        @Schema(
                        description = "기간 안의 본인 완료 기록 전체. 종료 시각·세션 ID 오름차순. 비어 있으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<WorkoutRecordSummaryResponse> items) {

    public static WorkoutRecordListResponse from(List<WorkoutRecordListItem> items) {
        return new WorkoutRecordListResponse(
                items.stream().map(WorkoutRecordSummaryResponse::from).toList());
    }
}
