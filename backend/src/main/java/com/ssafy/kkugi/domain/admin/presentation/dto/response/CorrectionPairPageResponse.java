package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.CorrectionPairPage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** API 규약 4장의 목록 형식. */
public record CorrectionPairPageResponse(
        @Schema(
                        description = "이 페이지의 쌍. 식사한 시각의 최신순, 같은 시각은 사진 인식 ID의 역순",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<CorrectionPairResponse> items,
        @Schema(description = "페이지 번호. 0부터", requiredMode = Schema.RequiredMode.REQUIRED) int page,
        @Schema(description = "페이지 크기", requiredMode = Schema.RequiredMode.REQUIRED) int size,
        @Schema(
                        description = "조건에 맞는 아직 검수하지 않은 쌍 전체 수",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long totalElements) {

    public static CorrectionPairPageResponse from(CorrectionPairPage page) {
        return new CorrectionPairPageResponse(
                page.items().stream().map(CorrectionPairResponse::from).toList(),
                page.page(),
                page.size(),
                page.totalElements());
    }
}
