package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.CorrectionPairStats;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 검수 현황(REQ-ADMIN-08). 조건에 맞는 검수 대상 쌍 전체를 센 값이며, 대기·승인·반려를 더하면 쌍 수다. */
public record CorrectionPairStatsResponse(
        @Schema(description = "아직 검수하지 않은 쌍 수", requiredMode = Schema.RequiredMode.REQUIRED)
                long pendingCount,
        @Schema(description = "승인한 쌍 수", requiredMode = Schema.RequiredMode.REQUIRED)
                long approvedCount,
        @Schema(description = "반려한 쌍 수", requiredMode = Schema.RequiredMode.REQUIRED)
                long rejectedCount,
        @Schema(description = "조건에 맞는 쌍 전체 수", requiredMode = Schema.RequiredMode.REQUIRED)
                long pairCount,
        @Schema(
                        description = "회원이 인식 결과의 음식을 고친 쌍 수. 목록의 corrected와 같은 기준이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long correctedCount,
        @Schema(
                        description =
                                "수정률. correctedCount / pairCount를 소수 넷째 자리까지 반올림한 0-1 값. 쌍이 없으면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        minimum = "0",
                        maximum = "1",
                        example = "0.25")
                BigDecimal correctionRate) {

    public static CorrectionPairStatsResponse from(CorrectionPairStats stats) {
        return new CorrectionPairStatsResponse(
                stats.pendingCount(),
                stats.approvedCount(),
                stats.rejectedCount(),
                stats.pairCount(),
                stats.correctedCount(),
                stats.correctionRate());
    }
}
