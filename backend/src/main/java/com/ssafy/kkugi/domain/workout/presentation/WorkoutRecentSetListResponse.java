package com.ssafy.kkugi.domain.workout.presentation;

import static com.ssafy.kkugi.domain.workout.presentation.WorkoutRecordSummaryResponse.seoul;

import com.ssafy.kkugi.domain.workout.application.WorkoutRecentExercise;
import com.ssafy.kkugi.domain.workout.presentation.WorkoutRecordDetailResponse.WorkoutRecordExerciseResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** 종목별 최근 수행 기록(REQ-WORKOUT-13·D30, S15P31E101-384). 기록이 있는 종목만 요청 순서대로 담는다. */
public record WorkoutRecentSetListResponse(
        @Schema(
                        description = "기록이 있는 종목마다 한 줄. 요청 순서. 기록이 없는 종목은 빠지고, 모두 없으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<WorkoutRecentSetResponse> items) {

    public static WorkoutRecentSetListResponse from(List<WorkoutRecentExercise> recent) {
        return new WorkoutRecentSetListResponse(
                recent.stream().map(WorkoutRecentSetResponse::from).toList());
    }

    public record WorkoutRecentSetResponse(
            @Schema(
                            description = "고른 기록의 서버 세션 ID. 상세 경로의 sessionId",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long sessionId,
            @Schema(
                            description = "기기가 만든 세션 UUID. 폰의 기록 사본과 대응한다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    UUID clientUuid,
            @Schema(
                            description = "운동 시작 시각(+09:00). 최근의 기준이다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime startedAt,
            @Schema(description = "운동 종료 시각(+09:00)", requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime endedAt,
            @Schema(
                            description = "그 기록의 종료 당시 구성에서 고른 종목. 세트는 상태와 관계없이 모두 담는다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    WorkoutRecordExerciseResponse exercise) {

        static WorkoutRecentSetResponse from(WorkoutRecentExercise r) {
            return new WorkoutRecentSetResponse(
                    r.sessionId(),
                    UUID.fromString(r.clientUuid()),
                    seoul(r.startedAt()),
                    seoul(r.endedAt()),
                    WorkoutRecordExerciseResponse.from(r.exercise()));
        }
    }
}
