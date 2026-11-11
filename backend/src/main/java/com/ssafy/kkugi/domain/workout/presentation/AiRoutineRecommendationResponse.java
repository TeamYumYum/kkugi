package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationService.Result;
import com.ssafy.kkugi.domain.workout.presentation.RoutineRecommendationResponse.RecommendedRoutineResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 규칙 미리보기와 같은 루틴 모양에 추천 ID, 의료 안내 여부, 남은 횟수, 설명을 더한다(S15P31E101-573). */
public record AiRoutineRecommendationResponse(
        @Schema(
                        description = "추천 ID. 다시 보기와 저장 경로에 쓴다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long recommendationId,
        @Schema(
                        description = "참이면 결과 위에 의료진의 지시를 먼저 따르라는 고정 안내를 띄운다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean needsMedicalNotice,
        @Schema(
                        description = "AI 설명 한두 문장. 추천 받기 응답에만 있고 다시 보기에서는 null이다. 저장하지 않는다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String comment,
        @Schema(description = "이번 주에 남은 AI 추천 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
                int remainingCount,
        @Schema(
                        description =
                                "추천 루틴. 키는 AI_1, AI_2…이고 저장 요청에 그대로 보낸다. 꺼진 운동의 자리와 빈 루틴은 빠진다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<RecommendedRoutineResponse> routines) {

    public static AiRoutineRecommendationResponse from(Result result) {
        return new AiRoutineRecommendationResponse(
                result.recommendationId(),
                result.needsMedicalNotice(),
                result.comment(),
                result.remainingCount(),
                result.routines().stream().map(RecommendedRoutineResponse::from).toList());
    }
}
