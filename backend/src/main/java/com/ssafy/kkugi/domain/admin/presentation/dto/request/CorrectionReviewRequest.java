package com.ssafy.kkugi.domain.admin.presentation.dto.request;

import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * 쌍 검수 본문(POST /api/v1/admin/correction-pairs/{photoRecognitionId}/review). 판정과 사유의 조합은 모델이 확인한다.
 * 검수자와 검수 시각은 서버가 정하므로 받지 않는다.
 *
 * @param decision 검수 판정
 * @param rejectReason 반려 사유. 반려면 필수이고 승인이면 null이다
 */
public record CorrectionReviewRequest(
        @Schema(description = "검수 판정", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                ReviewDecision decision,
        @Schema(description = "반려 사유. 반려면 필수, 승인이면 null", nullable = true)
                RejectReason rejectReason) {}
