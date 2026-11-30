package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService.Job;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/** AI 루틴 추천 작업의 상태(S15P31E101-807 플랜 결정 2). 성공이면 추천 결과를, 실패면 실패 코드를 함께 준다. */
@Schema(name = "AiRoutineRecommendationJobResponse")
public record AiRoutineRecommendationJobResponse(
        @Schema(description = "작업 ID. 작업 조회 경로에 쓴다", requiredMode = Schema.RequiredMode.REQUIRED)
                Long jobId,
        @Schema(
                        description =
                                "PENDING은 워커를 기다림, RUNNING은 실행 중, SUCCEEDED는 추천을 만듦, FAILED는 추천 없이 끝남(횟수를 세지 않는다)",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                AiRoutineRecommendationJobStatus status,
        @Schema(
                        description =
                                "FAILED일 때만 있는 오류 코드. 대개 WORKOUT_AI_RECOMMENDATION_UNAVAILABLE이고, 실행 중에 바뀐 조건이면 INVALID_INPUT·MEMBER_NOT_ONBOARDED·WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED일 수 있다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String failureCode,
        @Schema(
                        description = "SUCCEEDED일 때만 있는 추천 결과. 기존 추천 받기 응답과 같고 설명(comment)도 있다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                AiRoutineRecommendationResponse result) {

    public static AiRoutineRecommendationJobResponse from(Job job) {
        return new AiRoutineRecommendationJobResponse(
                job.jobId(),
                job.status(),
                job.failureCode(),
                job.result() == null ? null : AiRoutineRecommendationResponse.from(job.result()));
    }
}
