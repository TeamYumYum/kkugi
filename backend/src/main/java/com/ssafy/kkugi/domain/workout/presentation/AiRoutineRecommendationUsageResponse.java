package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationService.Usage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.List;

/** 이번 주 AI 추천 사용 현황(S15P31E101-573). */
public record AiRoutineRecommendationUsageResponse(
        @Schema(description = "이번 주에 받은 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
                int usedCount,
        @Schema(
                        description = "지금 더 받을 수 있는 횟수. 이번 주에 남은 무료 횟수와 이용권을 더한 값이다. 0이면 버튼을 막는다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int remainingCount,
        @Schema(
                        description = "남은 이용권 수. 주가 바뀌어도 사라지지 않는다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int passCount,
        @Schema(
                        description = "횟수가 다시 채워지는 시각. 다음 월요일 0시(+09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime resetsAt,
        @Schema(
                        description = "이번 주에 받은 추천. 받은 순서다. 응답을 못 받은 추천은 마지막 항목을 다시 보기로 연다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<UsedRecommendation> recommendations) {

    public static AiRoutineRecommendationUsageResponse from(Usage usage) {
        return new AiRoutineRecommendationUsageResponse(
                usage.usedCount(),
                usage.remainingCount(),
                usage.passCount(),
                usage.resetsAt(),
                usage.recommendations().stream()
                        .map(r -> new UsedRecommendation(r.recommendationId(), r.createdAt()))
                        .toList());
    }

    @Schema(name = "AiRoutineRecommendationUsedItem")
    public record UsedRecommendation(
            @Schema(description = "추천 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    Long recommendationId,
            @Schema(description = "받은 시각(+09:00)", requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime createdAt) {}
}
