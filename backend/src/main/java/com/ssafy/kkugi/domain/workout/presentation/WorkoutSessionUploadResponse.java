package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** 업로드 성공 표시와 총 볼륨을 담는다. 기록 내용은 상세 조회가 제공한다. */
public record WorkoutSessionUploadResponse(
        @Schema(description = "서버 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long id,
        @Schema(description = "요청의 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                UUID clientUuid,
        @Schema(
                        description =
                                "총 볼륨(kg). 무게와 횟수로 기록한 종목의 완료 세트만 센 값이다. 실제 무게와 횟수의 곱을 합산한 뒤 소수 첫째 자리에서 반올림한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long totalVolumeKg) {}
