package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.model.RegionBox;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

/** 인식 영역의 상자. 사진의 너비와 높이를 1로 본 0~1 좌표이고 왼쪽 위가 원점이다(S15P31E101-660). */
public record RegionBoxResponse(
        @Schema(
                        description = "왼쪽 끝 x. 0-1",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0.12")
                BigDecimal x,
        @Schema(
                        description = "위쪽 끝 y. 0-1",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0.3")
                BigDecimal y,
        @Schema(
                        description = "너비. 0-1",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0.4")
                BigDecimal width,
        @Schema(
                        description = "높이. 0-1",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "0.35")
                BigDecimal height) {

    /** 상자가 없으면 null이다. */
    static RegionBoxResponse from(RegionBox box) {
        if (box == null) {
            return null;
        }
        return new RegionBoxResponse(box.getX(), box.getY(), box.getWidth(), box.getHeight());
    }
}
