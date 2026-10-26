package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** 업로드 성공 표시만 담는다. 기록 내용은 상세 조회가 제공한다. */
public record WorkoutSessionUploadResponse(
        @Schema(description = "서버 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long id,
        @Schema(description = "요청의 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                UUID clientUuid) {}
