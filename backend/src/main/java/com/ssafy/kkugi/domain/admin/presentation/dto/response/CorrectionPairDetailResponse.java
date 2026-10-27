package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.CorrectionPairDetail;
import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;

/** 검수 상세(REQ-ADMIN-04). 목록과 같은 쌍과 그 쌍의 검수 결과다. 회원이 지운 식사의 쌍도 볼 수 있다(REQ-NF-09). */
public record CorrectionPairDetailResponse(
        @Schema(description = "쌍. 목록의 항목과 같다", requiredMode = Schema.RequiredMode.REQUIRED)
                CorrectionPairResponse pair,
        @Schema(
                        description = "검수 결과. 아직 검수하지 않았으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Review review) {

    /** 검수 결과. 검수한 관리자는 싣지 않는다. */
    @Schema(name = "CorrectionReviewResponse")
    public record Review(
            @Schema(description = "검수 판정", requiredMode = Schema.RequiredMode.REQUIRED)
                    ReviewDecision decision,
            @Schema(
                            description = "반려 사유. 승인이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    RejectReason rejectReason,
            @Schema(
                            description = "검수 시각(한국 시간, +09:00)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-23T14:00:00+09:00")
                    OffsetDateTime reviewedAt) {

        /** 검수 결과의 응답. 결과가 없으면 null이다. 승인·반려 응답에도 쓴다. */
        public static Review from(CorrectionReview review) {
            if (review == null) {
                return null;
            }
            return new Review(
                    review.getDecision(),
                    review.getRejectReason(),
                    CorrectionPairResponse.seoul(review.getCreatedAt()));
        }
    }

    public static CorrectionPairDetailResponse from(CorrectionPairDetail detail) {
        return new CorrectionPairDetailResponse(
                CorrectionPairResponse.from(detail.pair()), Review.from(detail.review()));
    }
}
