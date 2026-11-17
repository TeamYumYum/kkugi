package com.ssafy.kkugi.domain.admin.presentation.dto.response;

import com.ssafy.kkugi.domain.admin.application.ApprovedCorrectionPair;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** 승인한 쌍 하나(REQ-ADMIN-09, S15P31E101-744). 목록의 쌍에 승인 시각과 영역 상자를 더한다. 학습 데이터셋을 만드는 입력이다. */
public record ApprovedCorrectionPairResponse(
        @Schema(description = "쌍. 목록의 항목과 같다", requiredMode = Schema.RequiredMode.REQUIRED)
                CorrectionPairResponse pair,
        @Schema(
                        description = "승인한 시각(한국 시간, +09:00)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-23T14:00:00+09:00")
                OffsetDateTime approvedAt,
        @Schema(
                        description = "인식 영역과 그 상자. 영역 번호 차례이며 1개 이상이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<Region> regions) {

    @Schema(name = "CorrectionPairRegionResponse")
    public record Region(
            @Schema(
                            description = "인식 영역 번호(1부터). 후보의 regionNo와 같다",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "1")
                    int regionNo,
            @Schema(
                            description = "영역의 상자. 사진 전체를 한 영역으로 인식했으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Box box) {}

    @Schema(
            name = "CorrectionPairRegionBoxResponse",
            description = "EXIF 회전을 적용한 정방향 사진의 너비와 높이를 1로 본 0-1 좌표. 왼쪽 위가 원점이다")
    public record Box(
            @Schema(
                            description = "왼쪽 끝",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0.1")
                    BigDecimal x,
            @Schema(
                            description = "위쪽 끝",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0.2")
                    BigDecimal y,
            @Schema(
                            description = "너비",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0.3")
                    BigDecimal width,
            @Schema(
                            description = "높이",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "0.4")
                    BigDecimal height) {}

    public static ApprovedCorrectionPairResponse from(ApprovedCorrectionPair approved) {
        CorrectionPairView pair = approved.pair();
        return new ApprovedCorrectionPairResponse(
                CorrectionPairResponse.from(pair),
                CorrectionPairResponse.seoul(approved.approvedAt()),
                pair.regions().stream().map(ApprovedCorrectionPairResponse::region).toList());
    }

    private static Region region(CorrectionPairView.Region region) {
        CorrectionPairView.Box box = region.box();
        return new Region(
                region.regionNo(),
                box == null ? null : new Box(box.x(), box.y(), box.width(), box.height()));
    }
}
