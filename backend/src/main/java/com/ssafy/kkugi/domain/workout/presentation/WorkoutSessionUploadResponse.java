package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionStoreResult;
import com.ssafy.kkugi.global.response.NewBadgeResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** 업로드 결과와 총 볼륨, 이번 저장에서 세운 PR과 이 기록으로 받은 첫 기록 뱃지를 담는다. 기록 내용은 상세 조회가 제공한다. */
public record WorkoutSessionUploadResponse(
        @Schema(description = "서버 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long id,
        @Schema(description = "요청의 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                UUID clientUuid,
        @Schema(
                        description =
                                "총 볼륨(kg). 무게와 횟수로 기록한 종목의 완료 세트만 센 값이다. 실제 무게와 횟수의 곱을 합산한 뒤 소수 첫째 자리에서 반올림한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long totalVolumeKg,
        @Schema(
                        description = "이번 저장에서 세운 PR. 기준선과 재전송은 빈 목록",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<NewRecordResponse> newRecords,
        @Schema(
                        description =
                                "이 기록으로 받은 첫 기록 뱃지. PR인 newRecords와 다른 칸이다. 새 저장과 재전송 모두 같은 목록이고, 받은 것이 없으면 빈 목록. 누적 뱃지는 담지 않는다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<NewBadgeResponse> newBadges) {
    public static WorkoutSessionUploadResponse from(
            WorkoutSessionStoreResult result,
            UUID clientUuid,
            long totalVolumeKg,
            List<GrowthBadge> newBadges) {
        return new WorkoutSessionUploadResponse(
                result.sessionId(),
                clientUuid,
                totalVolumeKg,
                result.newRecords().stream()
                        .map(
                                record ->
                                        new NewRecordResponse(
                                                record.exerciseId(),
                                                record.exerciseName(),
                                                record.reps(),
                                                record.weightKg()))
                        .toList(),
                newBadges.stream().map(NewBadgeResponse::from).toList());
    }

    public record NewRecordResponse(
            @Schema(description = "종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    long exerciseId,
            @Schema(description = "수행 당시 종목 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String exerciseName,
            @Schema(description = "실제 반복 횟수", requiredMode = Schema.RequiredMode.REQUIRED) int reps,
            @Schema(description = "입력한 실제 무게(kg)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal weightKg) {}
}
