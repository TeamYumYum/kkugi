package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.CorrectionBulkApproveService;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 일괄 승인 결과(REQ-ADMIN-06). 두 수의 합은 요청한 ID 수다.
 *
 * @param approvedCount 이번에 승인한 쌍의 수
 * @param skippedCount 이미 검수했거나 검수 대상이 아니어서 건너뛴 쌍의 수. 요청 안에서 겹친 ID도 여기에 센다
 */
public record CorrectionBulkApproveResponse(
        @Schema(description = "이번에 승인한 쌍의 수", requiredMode = Schema.RequiredMode.REQUIRED)
                int approvedCount,
        @Schema(
                        description = "이미 검수했거나 검수 대상이 아니어서 건너뛴 쌍의 수. 요청 안에서 겹친 ID도 센다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                int skippedCount) {

    public static CorrectionBulkApproveResponse from(CorrectionBulkApproveService.Result result) {
        return new CorrectionBulkApproveResponse(result.approvedCount(), result.skippedCount());
    }
}
