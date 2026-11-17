package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.ApprovedCorrectionPair;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 승인한 쌍 전체(REQ-ADMIN-09). 페이지로 나누지 않는다. 데이터셋 하나가 승인한 쌍 전체이기 때문이다. */
public record ApprovedCorrectionPairListResponse(
        @Schema(
                        description = "승인한 쌍. 사진 인식 ID 오름차순이다. 승인한 쌍이 없으면 빈 배열이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<ApprovedCorrectionPairResponse> items) {

    public static ApprovedCorrectionPairListResponse from(List<ApprovedCorrectionPair> pairs) {
        return new ApprovedCorrectionPairListResponse(
                pairs.stream().map(ApprovedCorrectionPairResponse::from).toList());
    }
}
